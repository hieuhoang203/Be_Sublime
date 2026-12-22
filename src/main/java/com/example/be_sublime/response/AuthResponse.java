package com.example.be_sublime.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {

    /** Access token (12h) */
    private String accessToken;

    /** Refresh token (7d) */
    private String refreshToken;

    /** Backward-compatible alias for accessToken */
    private String token;

    /** Access token lifetime in seconds (43200 = 12h) */
    private Long expiresIn;

    private UserProfile user;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserProfile {
        private String id;
        private String firstName;
        private String lastName;
        private String stageName;
        private String avatar;
        private String email;
        private String role;
        private Byte status;
    }

}
