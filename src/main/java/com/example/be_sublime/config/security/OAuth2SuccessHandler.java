package com.example.be_sublime.config.security;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.config.email.ResendMailService;
import com.example.be_sublime.config.redis.RedisService;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class OAuth2SuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final RedisService redisService;
    private final PasswordEncoder passwordEncoder;
    private final ResendMailService resendMailService;

    @Value("${resend.frontend-url:http://localhost:3000}")
    private String frontendUrl;

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication
    ) throws IOException {
        OAuth2User oAuth2User = (OAuth2User) authentication.getPrincipal();
        Map<String, Object> attrs = oAuth2User.getAttributes();

        String email = attrs.get("email") != null ? String.valueOf(attrs.get("email")).trim().toLowerCase() : null;
        if (email == null || email.isBlank()) {
            redirectError(response, "Could not retrieve email from OAuth provider.");
            return;
        }

        String fullName = attrs.get("name") != null ? String.valueOf(attrs.get("name")).trim() : "Sublime User";
        String firstName = attrs.get("given_name") != null
                ? String.valueOf(attrs.get("given_name")).trim()
                : fullName.split("\\s+")[0];
        String lastName = attrs.get("family_name") != null
                ? String.valueOf(attrs.get("family_name")).trim()
                : (fullName.contains(" ") ? fullName.substring(fullName.indexOf(" ") + 1).trim() : "");

        String avatar = null;
        if (attrs.get("picture") instanceof String pic) {
            avatar = pic;
        } else if (attrs.get("picture") instanceof Map<?, ?> picMap
                && picMap.get("data") instanceof Map<?, ?> dataMap
                && dataMap.get("url") instanceof String fbUrl) {
            avatar = fbUrl;
        }

        Optional<User> existingOpt = userRepository.findByEmailIgnoreCase(email);
        User user;

        if (existingOpt.isPresent()) {
            user = existingOpt.get();
            // Never allow ADMIN login through public OAuth2 flow
            if (Constant.Role.ADMIN.name().equalsIgnoreCase(user.getRole())) {
                redirectError(response, "Admin accounts must sign in via the Admin Console.");
                return;
            }
            if (Objects.equals(user.getStatus(), Constant.StatusUser.PENDING)) {
                redirectError(response, "Your artist account is pending admin approval.");
                return;
            }
            if (Objects.equals(user.getStatus(), Constant.StatusUser.INACTIVE)) {
                redirectError(response, "Your account has been suspended.");
                return;
            }
            if ((user.getAvatar() == null || user.getAvatar().isBlank()) && avatar != null) {
                user.setAvatar(avatar);
                userRepository.save(user);
            }
        } else {
            User newUser = User.builder()
                    .firstName(firstName)
                    .lastName(lastName.isBlank() ? "Listener" : lastName)
                    .email(email)
                    .avatar(avatar)
                    .password(passwordEncoder.encode(UUID.randomUUID().toString()))
                    .role(Constant.Role.USER.name())
                    .status(Constant.StatusUser.ACTIVE)
                    .createdDate(new Timestamp(System.currentTimeMillis()))
                    .build();
            user = userRepository.save(newUser);
            user.setCreatedBy(user.getId());
            userRepository.save(user);

            resendMailService.sendWelcome(user.getEmail(), firstName, false);
        }

        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getRole());
        String refreshToken = jwtService.generateRefreshToken(user.getId(), user.getEmail(), user.getRole());
        redisService.setRefreshToken(user.getId(), refreshToken);

        String base = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        String targetUrl = base + "/oauth2/callback?accessToken=" + URLEncoder.encode(accessToken, StandardCharsets.UTF_8)
                + "&refreshToken=" + URLEncoder.encode(refreshToken, StandardCharsets.UTF_8)
                + "&token=" + URLEncoder.encode(accessToken, StandardCharsets.UTF_8);

        log.info("OAuth2 login succeeded for {} (role: {})", user.getEmail(), user.getRole());
        getRedirectStrategy().sendRedirect(request, response, targetUrl);
    }

    private void redirectError(HttpServletResponse response, String message) throws IOException {
        String base = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
        String targetUrl = base + "/login?error=" + URLEncoder.encode(message, StandardCharsets.UTF_8);
        response.sendRedirect(targetUrl);
    }

}
