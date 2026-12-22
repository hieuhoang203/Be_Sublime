package com.example.be_sublime.config.email;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ResendMailService {

    private static final String RESEND_API_URL = "https://api.resend.com/emails";

    private final EmailTemplateBuilder templateBuilder;
    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${resend.api-key:}")
    private String apiKey;

    @Value("${resend.from:Sublime <onboarding@resend.dev>}")
    private String fromAddress;

    @Value("${resend.frontend-url:http://localhost:3000}")
    private String frontendUrl;

    @SuppressWarnings("unchecked")
    public Map<String, Object> sendHtmlEmail(String to, String subject, String htmlContent) {
        if (apiKey == null || apiKey.isBlank()) {
            log.warn("RESEND_API_KEY is not configured. Skipping email to {}", to);
            return Map.of("sent", false, "error", "RESEND_API_KEY is not configured.");
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(apiKey.trim());

            Map<String, Object> payload = new HashMap<>();
            payload.put("from", fromAddress);
            payload.put("to", List.of(to.trim()));
            payload.put("subject", subject);
            payload.put("html", htmlContent);

            HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);
            ResponseEntity<Map> response = restTemplate.postForEntity(RESEND_API_URL, request, Map.class);

            Map<String, Object> body = response.getBody();
            log.info("Resend email sent to {} (subject: {}, id: {})", to, subject, body != null ? body.get("id") : "ok");
            return Map.of(
                    "sent", true,
                    "id", body != null && body.get("id") != null ? body.get("id") : "sent",
                    "to", to
            );
        } catch (Exception e) {
            log.error("Failed to send email via Resend to {}: {}", to, e.getMessage());
            return Map.of("sent", false, "error", e.getMessage() != null ? e.getMessage() : "Resend API error");
        }
    }

    public void sendOtp(String to, String name, String otp) {
        String html = templateBuilder.buildOtpEmail(name, otp);
        sendHtmlEmail(to, "Sublime - Your Password Reset OTP", html);
    }

    public void sendWelcome(String to, String name, boolean isArtist) {
        String subject = isArtist ? "Sublime for Artists - Application Received" : "Welcome to Sublime!";
        String html = templateBuilder.buildWelcomeEmail(name, isArtist, frontendUrl);
        sendHtmlEmail(to, subject, html);
    }

    public void sendArtistStatus(String to, String artistName, boolean approved) {
        String subject = approved ? "Congratulations! Your Sublime Artist account is approved" : "Sublime Account Status Update";
        String html = templateBuilder.buildArtistStatusEmail(artistName, approved, frontendUrl);
        sendHtmlEmail(to, subject, html);
    }

    public void sendSongModeration(String to, String artistName, String songTitle, String coverUrl, boolean approved) {
        String subject = approved ? "Your track \"" + songTitle + "\" is now live on Sublime!" : "Track moderation update: " + songTitle;
        String html = templateBuilder.buildSongModerationEmail(artistName, songTitle, coverUrl, approved, frontendUrl);
        sendHtmlEmail(to, subject, html);
    }

    public Map<String, Object> sendCustomCampaign(String to, String subject, String badge, String headline, String message, String ctaLabel, String ctaUrl) {
        String html = templateBuilder.buildCustomEmail(badge, headline, message, ctaLabel, ctaUrl);
        return sendHtmlEmail(to, subject, html);
    }

}
