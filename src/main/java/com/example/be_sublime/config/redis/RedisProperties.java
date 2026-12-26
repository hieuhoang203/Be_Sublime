package com.example.be_sublime.config.redis;

import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.net.URI;

@Data
@Configuration
public class RedisProperties {

    @Value("${redis.url:}")
    private String url;

    @Value("${redis.redisson.host:}")
    private String legacyHost;

    @Value("${redis.redisson.password:}")
    private String legacyPassword;

    @Value("${redis.connect-timeout-ms:10000}")
    private long connectTimeoutMs;

    @Value("${redis.command-timeout-ms:6000}")
    private long commandTimeoutMs;

    public record ParsedEndpoint(
            String host,
            int port,
            String username,
            String password,
            boolean ssl
    ) {}

    /**
     * Resolves connection parameters from REDIS_URL (e.g. rediss://default:pass@host:6379)
     * with seamless fallback to legacy REDIS_HOST + REDIS_PASSWORD env vars.
     */
    public ParsedEndpoint resolveEndpoint() {
        String raw = (url != null && !url.isBlank()) ? url.trim()
                : (legacyHost != null && !legacyHost.isBlank() ? legacyHost.trim() : "redis://127.0.0.1:6379");

        if (!raw.contains("://")) {
            raw = "redis://" + raw;
        }

        URI uri = URI.create(raw);
        boolean ssl = "rediss".equalsIgnoreCase(uri.getScheme());
        String host = uri.getHost() != null ? uri.getHost() : "127.0.0.1";
        int port = uri.getPort() > 0 ? uri.getPort() : 6379;

        String username = null;
        String password = null;

        String userInfo = uri.getUserInfo();
        if (userInfo != null && !userInfo.isBlank()) {
            int colonIdx = userInfo.indexOf(':');
            if (colonIdx >= 0) {
                String u = userInfo.substring(0, colonIdx);
                String p = userInfo.substring(colonIdx + 1);
                if (!u.isBlank()) username = u;
                if (!p.isBlank()) password = p;
            } else {
                password = userInfo;
            }
        }

        if ((password == null || password.isBlank()) && legacyPassword != null && !legacyPassword.isBlank()) {
            password = legacyPassword.trim();
        }

        return new ParsedEndpoint(host, port, username, password, ssl);
    }

}
