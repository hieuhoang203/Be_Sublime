package com.example.be_sublime.config.firebase;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Slf4j
@Configuration
public class FirebaseConfig {

    private static final String FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    private final ResourceLoader resourceLoader;

    @Getter
    @Value("${firebase.project-id:sublime-b8032}")
    private String projectId;

    @Value("${firebase.credentials-json:}")
    private String credentialsJson;

    @Value("${firebase.credentials-path:classpath:firebase-service-account.json}")
    private String credentialsPath;

    private GoogleCredentials scopedCredentials;

    public FirebaseConfig(ResourceLoader resourceLoader) {
        this.resourceLoader = resourceLoader;
    }

    @PostConstruct
    public void initFirebase() {
        try {
            GoogleCredentials base = resolveCredentials();
            if (base == null) {
                log.warn("Firebase Service Account credentials not configured (set FIREBASE_CREDENTIALS_JSON or add src/main/resources/firebase-service-account.json). In-app DB + WebSocket notifications are active; FCM HTTP v1 push will activate automatically once credentials are provided.");
                return;
            }
            this.scopedCredentials = base.createScoped(List.of(FCM_SCOPE));
            log.info("Firebase FCM HTTP v1 credentials initialized for project: {}", projectId);
        } catch (Exception e) {
            log.error("Failed to initialize Firebase credentials: {}", e.getMessage());
        }
    }

    private GoogleCredentials resolveCredentials() throws Exception {
        if (credentialsJson != null && !credentialsJson.isBlank()) {
            try (InputStream is = new ByteArrayInputStream(credentialsJson.trim().getBytes(StandardCharsets.UTF_8))) {
                return GoogleCredentials.fromStream(is);
            }
        }
        if (credentialsPath != null && !credentialsPath.isBlank()) {
            Resource resource = resourceLoader.getResource(credentialsPath.trim());
            if (resource.exists()) {
                try (InputStream is = resource.getInputStream()) {
                    return GoogleCredentials.fromStream(is);
                }
            }
        }
        return null;
    }

    public boolean isFirebaseReady() {
        return scopedCredentials != null;
    }

    public synchronized String getAccessToken() throws Exception {
        if (scopedCredentials == null) {
            return null;
        }
        scopedCredentials.refreshIfExpired();
        AccessToken token = scopedCredentials.getAccessToken();
        if (token == null) {
            token = scopedCredentials.refreshAccessToken();
        }
        return token != null ? token.getTokenValue() : null;
    }

    public String getFcmSendUrl() {
        return "https://fcm.googleapis.com/v1/projects/" + projectId + "/messages:send";
    }

}
