package com.example.authservice.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.stereotype.Service;

/**
 * Shared Redis-backed JWT revocation service used across auth-service flows
 * (password change/reset, role change, user lock/unlock, and JWT filter validation).
 * Fail-safe when Redis is absent or temporarily unreachable (30s cooldown on read errors).
 */
@Service
public class TokenRevocationService {

    private static final Logger log = LoggerFactory.getLogger(TokenRevocationService.class);
    public static final String REVOKED_USER_KEY_PREFIX = "auth:revoked-user:";
    public static final String REVOKED_BEFORE_KEY_PREFIX = "auth:revoked-before:";
    public static final String REVOKED_REFRESH_KEY_PREFIX = "auth:revoked-refresh:";
    public static final String REVOKED_SESSION_KEY_PREFIX = "auth:revoked-session:";
    private static final long REDIS_FAILURE_COOLDOWN_MS = 30_000L;

    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final long jwtExpirationSeconds;
    private final long refreshExpirationSeconds;
    private final long revocationKeyTtlSeconds;
    private volatile long redisReadSkipUntilMs = 0L;

    public TokenRevocationService(
            ObjectProvider<StringRedisTemplate> redisProvider,
            long jwtExpirationSeconds) {
        this(redisProvider, jwtExpirationSeconds, 604_800L);
    }

    @Autowired
    public TokenRevocationService(
            ObjectProvider<StringRedisTemplate> redisProvider,
            @Value("${app.jwt.expiration-seconds:28800}") long jwtExpirationSeconds,
            @Value("${app.jwt.refresh-expiration-seconds:604800}") long refreshExpirationSeconds) {
        this.redisProvider = redisProvider;
        this.jwtExpirationSeconds = Math.max(60L, jwtExpirationSeconds);
        this.refreshExpirationSeconds = Math.max(60L, refreshExpirationSeconds);
        this.revocationKeyTtlSeconds = Math.max(this.jwtExpirationSeconds, this.refreshExpirationSeconds);
    }

    public long markRevokedBeforeNow(UUID userId) {
        long nowSec = Instant.now().getEpochSecond();
        markRevokedBeforeEpoch(userId, nowSec);
        return nowSec;
    }

    public void markRevokedBeforeEpoch(UUID userId, long epochSeconds) {
        if (userId == null) {
            return;
        }
        StringRedisTemplate redis = getRedis();
        if (redis == null) {
            return;
        }
        try {
            ValueOperations<String, String> ops = redis.opsForValue();
            if (ops != null) {
                ops.set(
                        REVOKED_BEFORE_KEY_PREFIX + userId,
                        String.valueOf(epochSeconds),
                        Duration.ofSeconds(revocationKeyTtlSeconds));
            }
        } catch (Exception ex) {
            log.warn("Could not write auth:revoked-before key to Redis for userId={}: {}", userId, ex.getMessage());
        }
    }

    public void markUserRevoked(UUID userId) {
        if (userId == null) {
            return;
        }
        StringRedisTemplate redis = getRedis();
        if (redis == null) {
            return;
        }
        try {
            ValueOperations<String, String> ops = redis.opsForValue();
            if (ops != null) {
                ops.set(
                        REVOKED_USER_KEY_PREFIX + userId,
                        "1",
                        Duration.ofSeconds(revocationKeyTtlSeconds));
            }
        } catch (Exception ex) {
            log.warn("Could not write auth:revoked-user key to Redis for userId={}: {}", userId, ex.getMessage());
        }
    }

    public void clearUserRevoked(UUID userId) {
        if (userId == null) {
            return;
        }
        StringRedisTemplate redis = getRedis();
        if (redis == null) {
            return;
        }
        try {
            redis.delete(REVOKED_USER_KEY_PREFIX + userId);
        } catch (Exception ex) {
            log.warn("Could not delete auth:revoked-user key from Redis for userId={}: {}", userId, ex.getMessage());
        }
    }

    /**
     * Computes a safe JWT iat timestamp that avoids same-second self-revocation
     * when a user logs in right after a password reset or role change.
     */
    public Instant nextValidIssuedAt(UUID userId) {
        long nowSec = Instant.now().getEpochSecond();
        if (userId == null) {
            return Instant.ofEpochSecond(nowSec);
        }
        StringRedisTemplate redis = getRedis();
        if (redis == null || System.currentTimeMillis() < redisReadSkipUntilMs) {
            return Instant.ofEpochSecond(nowSec);
        }
        try {
            ValueOperations<String, String> ops = redis.opsForValue();
            if (ops == null) {
                return Instant.ofEpochSecond(nowSec);
            }
            String raw = ops.get(REVOKED_BEFORE_KEY_PREFIX + userId);
            if (raw != null && !raw.isBlank()) {
                try {
                    long revokedBeforeSec = Long.parseLong(raw.trim());
                    if (revokedBeforeSec >= nowSec) {
                        return Instant.ofEpochSecond(revokedBeforeSec + 1L);
                    }
                } catch (NumberFormatException ex) {
                    log.warn("Malformed auth:revoked-before value for userId={}: '{}'", userId, raw);
                }
            }
        } catch (Exception ex) {
            redisReadSkipUntilMs = System.currentTimeMillis() + REDIS_FAILURE_COOLDOWN_MS;
            log.warn("Redis read failed while computing nextValidIssuedAt for userId={}: {}", userId, ex.getMessage());
        }
        return Instant.ofEpochSecond(nowSec);
    }

    /**
     * Thu hồi riêng một phiên đăng nhập (sid) khi người dùng bấm Đăng xuất, tránh làm văng các thiết bị khác.
     */
    public void revokeSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        StringRedisTemplate redis = getRedis();
        if (redis == null) {
            return;
        }
        try {
            ValueOperations<String, String> ops = redis.opsForValue();
            if (ops != null) {
                ops.set(
                        REVOKED_SESSION_KEY_PREFIX + sessionId.trim(),
                        "1",
                        Duration.ofSeconds(revocationKeyTtlSeconds));
            }
        } catch (Exception ex) {
            log.warn("Could not write auth:revoked-session key to Redis for sid={}: {}", sessionId, ex.getMessage());
        }
    }

    /**
     * Returns a Vietnamese revocation reason if the token is revoked, or null if valid.
     */
    public String checkTokenRevocation(UUID userId, Date issuedAt) {
        return checkTokenRevocation(userId, issuedAt, null);
    }

    public String checkTokenRevocation(UUID userId, Date issuedAt, String sessionId) {
        if (userId == null) {
            return null;
        }
        StringRedisTemplate redis = getRedis();
        if (redis == null) {
            return null;
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs < redisReadSkipUntilMs) {
            return null;
        }
        try {
            ValueOperations<String, String> ops = redis.opsForValue();
            if (ops == null) {
                return null;
            }
            String userKey = REVOKED_USER_KEY_PREFIX + userId;
            String beforeKey = REVOKED_BEFORE_KEY_PREFIX + userId;
            String sessionKey = (sessionId != null && !sessionId.isBlank())
                    ? REVOKED_SESSION_KEY_PREFIX + sessionId.trim()
                    : null;
            List<String> keys = sessionKey != null
                    ? List.of(userKey, beforeKey, sessionKey)
                    : List.of(userKey, beforeKey);
            List<String> values = ops.multiGet(keys);
            String locked = (values != null && !values.isEmpty()) ? values.get(0) : null;
            String revokedBeforeRaw = (values != null && values.size() > 1) ? values.get(1) : null;
            String sessionRevoked = (sessionKey != null && values != null && values.size() > 2) ? values.get(2) : null;
            if (values == null) {
                locked = ops.get(userKey);
                revokedBeforeRaw = ops.get(beforeKey);
                sessionRevoked = sessionKey != null ? ops.get(sessionKey) : null;
            }
            if (locked != null && !locked.isBlank()) {
                return "Tài khoản đã bị khóa";
            }
            if (sessionRevoked != null && !sessionRevoked.isBlank()) {
                return "Phiên đăng nhập đã hết hiệu lực, vui lòng đăng nhập lại";
            }
            if (revokedBeforeRaw != null && !revokedBeforeRaw.isBlank()) {
                try {
                    long revokedBeforeSec = Long.parseLong(revokedBeforeRaw.trim());
                    long iatSec = issuedAt != null ? issuedAt.toInstant().getEpochSecond() : 0L;
                    if (iatSec <= revokedBeforeSec) {
                        return "Phiên đăng nhập đã hết hiệu lực, vui lòng đăng nhập lại";
                    }
                } catch (NumberFormatException ex) {
                    log.warn("Malformed auth:revoked-before value for userId={}: '{}'", userId, revokedBeforeRaw);
                }
            }
        } catch (Exception ex) {
            redisReadSkipUntilMs = nowMs + REDIS_FAILURE_COOLDOWN_MS;
            log.warn("Redis revocation check skipped for userId={} (cooldown 30s): {}", userId, ex.getMessage());
        }
        return null;
    }

    public boolean tryRevokeRefreshToken(String jti, Date expiresAt) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        StringRedisTemplate redis = getRedis();
        if (redis == null) {
            return true;
        }
        long ttlSeconds = expiresAt != null
                ? Math.max(60L, Duration.between(Instant.now(), expiresAt.toInstant()).getSeconds())
                : refreshExpirationSeconds;
        try {
            ValueOperations<String, String> ops = redis.opsForValue();
            if (ops == null) {
                return true;
            }
            Boolean inserted = ops.setIfAbsent(
                    REVOKED_REFRESH_KEY_PREFIX + jti.trim(),
                    "1",
                    Duration.ofSeconds(ttlSeconds));
            return !Boolean.FALSE.equals(inserted);
        } catch (Exception ex) {
            log.warn("Could not atomically revoke refresh token for jti={} (fail-closed): {}", jti, ex.getMessage());
            return false;
        }
    }

    public void revokeRefreshToken(String jti, Date expiresAt) {
        if (jti == null || jti.isBlank()) {
            return;
        }
        StringRedisTemplate redis = getRedis();
        if (redis == null) {
            return;
        }
        long ttlSeconds = expiresAt != null
                ? Math.max(60L, Duration.between(Instant.now(), expiresAt.toInstant()).getSeconds())
                : refreshExpirationSeconds;
        try {
            ValueOperations<String, String> ops = redis.opsForValue();
            if (ops != null) {
                ops.set(REVOKED_REFRESH_KEY_PREFIX + jti.trim(), "1", Duration.ofSeconds(ttlSeconds));
            }
        } catch (Exception ex) {
            log.warn("Could not write auth:revoked-refresh key to Redis for jti={}: {}", jti, ex.getMessage());
        }
    }

    public boolean isRefreshTokenRevoked(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        StringRedisTemplate redis = getRedis();
        if (redis == null || System.currentTimeMillis() < redisReadSkipUntilMs) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(redis.hasKey(REVOKED_REFRESH_KEY_PREFIX + jti.trim()));
        } catch (Exception ex) {
            redisReadSkipUntilMs = System.currentTimeMillis() + REDIS_FAILURE_COOLDOWN_MS;
            log.warn("Redis refresh revocation check skipped for jti={}: {}", jti, ex.getMessage());
            return false;
        }
    }

    private StringRedisTemplate getRedis() {
        return redisProvider != null ? redisProvider.getIfAvailable() : null;
    }
}
