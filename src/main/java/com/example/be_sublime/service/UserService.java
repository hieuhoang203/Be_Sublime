package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.config.email.ResendMailService;
import com.example.be_sublime.config.redis.RedisService;
import com.example.be_sublime.config.security.JwtService;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.UserRepository;
import com.example.be_sublime.request.LoginRequest;
import com.example.be_sublime.request.RegisterRequest;
import com.example.be_sublime.response.AuthResponse;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RedisService redisService;
    private final ResendMailService resendMailService;
    private final NotificationService notificationService;

    private static final String EMAIL_REGEX = "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$";
    private static final String PASSWORD_REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,}$";

    private AuthResponse.UserProfile toProfile(User user) {
        return AuthResponse.UserProfile.builder()
                .id(user.getId())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .stageName(user.getStageName())
                .avatar(user.getAvatar())
                .email(user.getEmail())
                .role(user.getRole())
                .status(user.getStatus())
                .build();
    }

    private AuthResponse buildAuthResponse(User user) {
        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getRole());
        String refreshToken = jwtService.generateRefreshToken(user.getId(), user.getEmail(), user.getRole());
        redisService.setRefreshToken(user.getId(), refreshToken);
        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .token(accessToken)
                .expiresIn(jwtService.getAccessExpirationSeconds())
                .user(toProfile(user))
                .build();
    }

    public Map<Object, Object> registerUser(RegisterRequest request) {
        Map<Object, Object> map = new HashMap<>();

        String email = request.getEmail() != null ? request.getEmail().trim().toLowerCase() : "";
        if (request.getFirstName() == null || request.getFirstName().trim().isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.FIRSTNAME_CANNOT_BE_BLANK.getCode(), Message.FIRSTNAME_CANNOT_BE_BLANK.getMessage()));
            return map;
        }
        if (request.getLastName() == null || request.getLastName().trim().isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.LASTNAME_CANNOT_BE_BLANK.getCode(), Message.LASTNAME_CANNOT_BE_BLANK.getMessage()));
            return map;
        }
        if (!email.matches(EMAIL_REGEX)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_EMAIL_FORMAT.getCode(), Message.INVALID_EMAIL_FORMAT.getMessage()));
            return map;
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.EMAIL_USER_EXIST.getCode(), "Email already exists!"));
            return map;
        }
        if (request.getPassword() == null || !request.getPassword().matches(PASSWORD_REGEX)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PASSWORD_FORMAT.getCode(), "Password must be at least 8 characters and include uppercase, lowercase, and a number."));
            return map;
        }
        if (!request.getPassword().equals(request.getConfirmPassword())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.PASSWORDS_DO_NOT_MATCH.getCode(), Message.PASSWORDS_DO_NOT_MATCH.getMessage()));
            return map;
        }

        // Security: Never allow self-registration as ADMIN; only USER or ARTIST
        String normalizedRole = "artist".equalsIgnoreCase(request.getRole())
                ? Constant.Role.ARTIST.name()
                : Constant.Role.USER.name();

        String stageName = null;
        if (Constant.Role.ARTIST.name().equals(normalizedRole)) {
            if (request.getStageName() == null || request.getStageName().trim().isEmpty()) {
                map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.STAGE_NAME_CANNOT_BE_BLANK.getCode(), Message.STAGE_NAME_CANNOT_BE_BLANK.getMessage()));
                return map;
            }
            stageName = request.getStageName().trim();
        }

        try {
            Byte status = Constant.Role.USER.name().equals(normalizedRole)
                    ? Constant.StatusUser.ACTIVE
                    : Constant.StatusUser.PENDING;

            User user = User.builder()
                    .firstName(request.getFirstName().trim())
                    .lastName(request.getLastName().trim())
                    .stageName(stageName)
                    .email(email)
                    .password(passwordEncoder.encode(request.getPassword()))
                    .role(normalizedRole)
                    .status(status)
                    .createdDate(new Timestamp(System.currentTimeMillis()))
                    .build();

            User saved = userRepository.save(user);
            saved.setCreatedBy(saved.getId());
            userRepository.save(saved);

            String displayName = stageName != null ? stageName : (saved.getFirstName() + " " + saved.getLastName()).trim();
            resendMailService.sendWelcome(saved.getEmail(), displayName, Constant.Role.ARTIST.name().equals(normalizedRole));

            if (Constant.Role.ARTIST.name().equals(normalizedRole)) {
                notificationService.notifyAdmins(
                        saved,
                        "ARTIST_REGISTERED",
                        "New Artist Application",
                        displayName + " applied for an Artist account and is waiting for approval.",
                        "/admin/artists",
                        saved.getAvatar()
                );
            }

            AuthResponse authResponse = Objects.equals(status, Constant.StatusUser.ACTIVE)
                    ? buildAuthResponse(saved)
                    : AuthResponse.builder()
                            .token(null)
                            .accessToken(null)
                            .refreshToken(null)
                            .user(toProfile(saved))
                            .build();

            map.put(Constant.RESPONSE_KEY.DATA, authResponse);
            map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        } catch (Exception e) {
            log.error("Error while registering user: {}", e.getMessage(), e);
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.CANNOT_ADD_NEW_USER.getCode(), Message.CANNOT_ADD_NEW_USER.getMessage()));
        }
        return map;
    }

    public Map<Object, Object> loginUser(LoginRequest request, boolean adminPortal) {
        Map<Object, Object> map = new HashMap<>();

        String email = request.getEmail() != null ? request.getEmail().trim().toLowerCase() : "";
        if (redisService.isRateLimited("login", email, 15, 300)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR429", "Too many login attempts. Please wait a few minutes and try again."));
            return map;
        }
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(email);

        if (userOpt.isEmpty() || !passwordEncoder.matches(request.getPassword(), userOpt.get().getPassword())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PASSWORD.getCode(), "Invalid email or password."));
            return map;
        }

        User user = userOpt.get();
        boolean isAdmin = Constant.Role.ADMIN.name().equalsIgnoreCase(user.getRole());

        // Enforce portal separation without leaking role details
        if (adminPortal && !isAdmin) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PASSWORD.getCode(), "Invalid email or password."));
            return map;
        }
        if (!adminPortal && isAdmin) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PASSWORD.getCode(), "Invalid email or password."));
            return map;
        }

        if (Objects.equals(user.getStatus(), Constant.StatusUser.PENDING)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.CANNOT_LOG_IN.getCode(), "Your artist account is pending admin approval."));
            return map;
        }
        if (Objects.equals(user.getStatus(), Constant.StatusUser.INACTIVE)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.CANNOT_LOG_IN.getCode(), "Your account has been suspended."));
            return map;
        }

        AuthResponse authResponse = buildAuthResponse(user);

        map.put(Constant.RESPONSE_KEY.DATA, authResponse);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> refreshAccessToken(String refreshToken) {
        Map<Object, Object> map = new HashMap<>();
        if (refreshToken == null || refreshToken.isBlank() || !jwtService.isRefreshTokenValid(refreshToken)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR401", "Invalid or expired refresh token."));
            return map;
        }

        try {
            Claims claims = jwtService.parseClaims(refreshToken);
            String email = claims.getSubject();
            String userId = claims.get("userId", String.class);

            if (userId != null) {
                String stored = redisService.getRefreshToken(userId);
                if (stored != null && !stored.equals(refreshToken)) {
                    map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR401", "Refresh token has been revoked."));
                    return map;
                }
            }

            Optional<User> userOpt = userRepository.findByEmailIgnoreCase(email);
            if (userOpt.isEmpty()) {
                map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
                return map;
            }

            User user = userOpt.get();
            if (!Objects.equals(user.getStatus(), Constant.StatusUser.ACTIVE)) {
                map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.CANNOT_LOG_IN.getCode(), "Account is not active."));
                return map;
            }

            // Rotate refresh token and issue a fresh 12h access token + 7d refresh token
            AuthResponse authResponse = buildAuthResponse(user);
            map.put(Constant.RESPONSE_KEY.DATA, authResponse);
            map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        } catch (Exception e) {
            log.warn("Failed to refresh token: {}", e.getMessage());
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR401", "Invalid or expired refresh token."));
        }
        return map;
    }

    public Map<Object, Object> logoutUser(String email) {
        Map<Object, Object> map = new HashMap<>();
        if (email != null && !email.isBlank()) {
            userRepository.findByEmailIgnoreCase(email)
                    .ifPresent(user -> redisService.clearRefreshToken(user.getId()));
        }
        map.put(Constant.RESPONSE_KEY.DATA, Map.of("loggedOut", true));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> getCurrentUser(String email) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(email);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        map.put(Constant.RESPONSE_KEY.DATA, toProfile(userOpt.get()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> sendForgotPasswordOtp(String email) {
        Map<Object, Object> map = new HashMap<>();
        String normalized = email != null ? email.trim().toLowerCase() : "";
        if (redisService.isRateLimited("otp", normalized, 5, 600)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR429", "Too many OTP requests. Please wait a few minutes before requesting another code."));
            return map;
        }
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(normalized);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        String otp = String.format("%06d", new java.security.SecureRandom().nextInt(1_000_000));
        redisService.setOTP(normalized, otp);
        User user = userOpt.get();
        String name = (user.getFirstName() + " " + user.getLastName()).trim();
        resendMailService.sendOtp(normalized, name.isEmpty() ? "there" : name, otp);

        map.put(Constant.RESPONSE_KEY.DATA, Map.of("email", normalized, "sent", true));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> resetPasswordWithOtp(String email, String otp, String newPassword) {
        Map<Object, Object> map = new HashMap<>();
        String normalized = email != null ? email.trim().toLowerCase() : "";
        String storedOtp = redisService.getOTP(normalized);
        if (storedOtp == null || !storedOtp.equals(otp != null ? otp.trim() : "")) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR400", "Invalid or expired OTP code."));
            return map;
        }
        if (newPassword == null || !newPassword.matches(PASSWORD_REGEX)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PASSWORD_FORMAT.getCode(), "Password must be at least 8 characters with uppercase, lowercase, and a number."));
            return map;
        }

        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(normalized);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        User user = userOpt.get();
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setUpdatedDate(new Timestamp(System.currentTimeMillis()));
        userRepository.save(user);
        redisService.clearOTP(normalized);

        map.put(Constant.RESPONSE_KEY.DATA, Map.of("reset", true));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
