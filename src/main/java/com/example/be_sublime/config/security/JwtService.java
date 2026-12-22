package com.example.be_sublime.config.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Service
public class JwtService {

    public static final String TOKEN_TYPE_ACCESS = "ACCESS";
    public static final String TOKEN_TYPE_REFRESH = "REFRESH";

    @Value("${jwt.secret}")
    private String secret;

    // 12 hours default (12 * 60 * 60 * 1000)
    @Value("${jwt.access-expiration-ms:43200000}")
    private long accessExpirationMs;

    // 7 days default (7 * 24 * 60 * 60 * 1000)
    @Value("${jwt.refresh-expiration-ms:604800000}")
    private long refreshExpirationMs;

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateAccessToken(String userId, String email, String role) {
        return buildToken(userId, email, role, TOKEN_TYPE_ACCESS, accessExpirationMs);
    }

    public String generateRefreshToken(String userId, String email, String role) {
        return buildToken(userId, email, role, TOKEN_TYPE_REFRESH, refreshExpirationMs);
    }

    /** Backward-compatible alias */
    public String generateToken(String userId, String email, String role) {
        return generateAccessToken(userId, email, role);
    }

    public long getAccessExpirationSeconds() {
        return accessExpirationMs / 1000L;
    }

    private String buildToken(String userId, String email, String role, String tokenType, long ttlMs) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + ttlMs);
        return Jwts.builder()
                .subject(email)
                .claim("userId", userId)
                .claim("role", role.toUpperCase())
                .claim("type", tokenType)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(getSigningKey())
                .compact();
    }

    public Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean isAccessTokenValid(String token) {
        try {
            Claims claims = parseClaims(token);
            String type = claims.get("type", String.class);
            return claims.getExpiration().after(new Date())
                    && (TOKEN_TYPE_ACCESS.equals(type) || type == null);
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isRefreshTokenValid(String token) {
        try {
            Claims claims = parseClaims(token);
            String type = claims.get("type", String.class);
            return claims.getExpiration().after(new Date())
                    && TOKEN_TYPE_REFRESH.equals(type);
        } catch (Exception e) {
            return false;
        }
    }

}
