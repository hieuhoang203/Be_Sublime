package com.example.be_sublime.config.redis;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class RedisService {

    private static final String PREFIX_CHECKSUM = "sublime:auth:checksum:";
    private static final String PREFIX_OTP = "sublime:auth:otp:";
    private static final String PREFIX_REFRESH = "sublime:auth:refresh:";
    private static final String PREFIX_CACHE = "sublime:cache:";
    private static final String PREFIX_RATE = "sublime:rate:";
    private static final String PREFIX_DEDUP = "sublime:dedup:";

    private static final long MAX_TRANSACTION_TIMEOUT_MINUTES = 30;
    private static final long MAX_OTP_EXPIRY_MINUTES = 15;
    private static final long REFRESH_TOKEN_DAYS = 7;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    private final AtomicLong cacheHits = new AtomicLong(0);
    private final AtomicLong cacheMisses = new AtomicLong(0);
    private final AtomicLong cacheErrors = new AtomicLong(0);
    private final AtomicLong cacheEvictions = new AtomicLong(0);

    // ==================== AUTH & SECURITY KEYS ====================

    public void setCheckSumData(String key, String value) {
        try {
            redisTemplate.opsForValue().set(PREFIX_CHECKSUM + key, value, MAX_TRANSACTION_TIMEOUT_MINUTES, TimeUnit.MINUTES);
        } catch (Exception e) {
            log.warn("Redis setCheckSumData failed: {}", e.getMessage());
        }
    }

    public void clearCheckSum(String key) {
        try {
            redisTemplate.delete(PREFIX_CHECKSUM + key);
        } catch (Exception e) {
            log.warn("Redis clearCheckSum failed: {}", e.getMessage());
        }
    }

    public String getCheckSum(String key) {
        try {
            return redisTemplate.opsForValue().get(PREFIX_CHECKSUM + key);
        } catch (Exception e) {
            log.warn("Redis getCheckSum failed: {}", e.getMessage());
            return null;
        }
    }

    public void setOTP(String key, String value) {
        try {
            redisTemplate.opsForValue().set(PREFIX_OTP + key, value, MAX_OTP_EXPIRY_MINUTES, TimeUnit.MINUTES);
        } catch (Exception e) {
            log.warn("Redis setOTP failed: {}", e.getMessage());
        }
    }

    public void clearOTP(String key) {
        try {
            redisTemplate.delete(PREFIX_OTP + key);
        } catch (Exception e) {
            log.warn("Redis clearOTP failed: {}", e.getMessage());
        }
    }

    public String getOTP(String key) {
        try {
            return redisTemplate.opsForValue().get(PREFIX_OTP + key);
        } catch (Exception e) {
            log.warn("Redis getOTP failed: {}", e.getMessage());
            return null;
        }
    }

    public void setRefreshToken(String userId, String refreshToken) {
        try {
            redisTemplate.opsForValue().set(PREFIX_REFRESH + userId, refreshToken, REFRESH_TOKEN_DAYS, TimeUnit.DAYS);
        } catch (Exception e) {
            log.warn("Redis setRefreshToken failed: {}", e.getMessage());
        }
    }

    public String getRefreshToken(String userId) {
        try {
            return redisTemplate.opsForValue().get(PREFIX_REFRESH + userId);
        } catch (Exception e) {
            log.warn("Redis getRefreshToken failed: {}", e.getMessage());
            return null;
        }
    }

    public void clearRefreshToken(String userId) {
        try {
            redisTemplate.delete(PREFIX_REFRESH + userId);
        } catch (Exception e) {
            log.warn("Redis clearRefreshToken failed: {}", e.getMessage());
        }
    }

    // ==================== RATE LIMITING & DEDUPLICATION ====================

    /**
     * Fixed-window atomic rate limiter. Fail-open if Redis is unavailable.
     */
    public boolean isRateLimited(String bucket, String identifier, int maxRequests, long windowSeconds) {
        if (identifier == null || identifier.isBlank()) return false;
        String key = PREFIX_RATE + bucket + ":" + identifier.toLowerCase().trim();
        try {
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, windowSeconds, TimeUnit.SECONDS);
            }
            return count != null && count > maxRequests;
        } catch (Exception e) {
            cacheErrors.incrementAndGet();
            return false;
        }
    }

    /**
     * Atomic deduplication lock (SETNX with TTL).
     * Returns true if this is the first occurrence within ttlSeconds, false if duplicate.
     */
    public boolean acquireDedup(String bucket, String identifier, long ttlSeconds) {
        String key = PREFIX_DEDUP + bucket + ":" + identifier;
        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(key, "1", Duration.ofSeconds(ttlSeconds));
            return !Boolean.FALSE.equals(acquired);
        } catch (Exception e) {
            cacheErrors.incrementAndGet();
            return true; // fail-open
        }
    }

    // ==================== HIGH-PERFORMANCE JSON CACHE ====================

    public <T> T getOrLoad(String cacheKey, Duration ttl, TypeReference<T> typeRef, Supplier<T> loader) {
        String fullKey = PREFIX_CACHE + cacheKey;
        try {
            String cachedJson = redisTemplate.opsForValue().get(fullKey);
            if (cachedJson != null) {
                cacheHits.incrementAndGet();
                return objectMapper.readValue(cachedJson, typeRef);
            }
        } catch (Exception e) {
            cacheErrors.incrementAndGet();
            log.debug("Redis cache read miss/error for {}: {}", cacheKey, e.getMessage());
        }

        cacheMisses.incrementAndGet();
        T fresh = loader.get();
        if (fresh != null) {
            putCache(cacheKey, fresh, ttl);
        }
        return fresh;
    }

    public void putCache(String cacheKey, Object value, Duration ttl) {
        if (value == null) return;
        String fullKey = PREFIX_CACHE + cacheKey;
        try {
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(fullKey, json, ttl);
        } catch (Exception e) {
            cacheErrors.incrementAndGet();
            log.debug("Redis cache write error for {}: {}", cacheKey, e.getMessage());
        }
    }

    public void evict(String... cacheKeys) {
        if (cacheKeys == null || cacheKeys.length == 0) return;
        List<String> fullKeys = new ArrayList<>(cacheKeys.length);
        for (String k : cacheKeys) {
            if (k != null && !k.isBlank()) {
                fullKeys.add(PREFIX_CACHE + k);
            }
        }
        if (fullKeys.isEmpty()) return;
        try {
            Long removed = redisTemplate.delete(fullKeys);
            if (removed != null && removed > 0) {
                cacheEvictions.addAndGet(removed);
            }
        } catch (Exception e) {
            cacheErrors.incrementAndGet();
            log.debug("Redis evict error: {}", e.getMessage());
        }
    }

    /**
     * Non-blocking SCAN-based prefix eviction (production-safe, never blocks Redis like KEYS *).
     */
    public long evictByPrefix(String keyPrefix) {
        String pattern = PREFIX_CACHE + keyPrefix + "*";
        List<String> keysToDelete = new ArrayList<>();
        try {
            redisTemplate.execute((RedisConnection connection) -> {
                ScanOptions options = ScanOptions.scanOptions().match(pattern).count(200).build();
                try (Cursor<byte[]> cursor = connection.keyCommands().scan(options)) {
                    while (cursor.hasNext()) {
                        keysToDelete.add(new String(cursor.next(), StandardCharsets.UTF_8));
                    }
                }
                return null;
            });
            if (!keysToDelete.isEmpty()) {
                Long removed = redisTemplate.delete(keysToDelete);
                long count = removed != null ? removed : 0;
                cacheEvictions.addAndGet(count);
                return count;
            }
        } catch (Exception e) {
            cacheErrors.incrementAndGet();
            log.debug("Redis evictByPrefix({}) error: {}", keyPrefix, e.getMessage());
        }
        return 0;
    }

    public long clearAllCaches() {
        return evictByPrefix("");
    }

    // ==================== HEALTH & TELEMETRY ====================

    public Map<String, Object> getHealthAndStats() {
        Map<String, Object> info = new HashMap<>();
        long start = System.nanoTime();
        boolean connected = false;
        String pong = null;
        String errorMessage = null;
        try {
            pong = redisTemplate.execute((RedisConnection conn) -> conn.ping());
            connected = "PONG".equalsIgnoreCase(pong);
        } catch (Exception e) {
            errorMessage = e.getMessage();
        }
        long latencyMs = Math.round((System.nanoTime() - start) / 1_000_000.0);

        long hits = cacheHits.get();
        long misses = cacheMisses.get();
        long total = hits + misses;
        double hitRate = total > 0 ? Math.round((hits * 10000.0) / total) / 100.0 : 0.0;

        info.put("connected", connected);
        info.put("ping", pong != null ? pong : "UNREACHABLE");
        info.put("latencyMs", latencyMs);
        info.put("cacheHits", hits);
        info.put("cacheMisses", misses);
        info.put("hitRatePercent", hitRate);
        info.put("cacheEvictions", cacheEvictions.get());
        info.put("cacheErrors", cacheErrors.get());
        if (errorMessage != null) {
            info.put("error", errorMessage);
        }
        return info;
    }

}
