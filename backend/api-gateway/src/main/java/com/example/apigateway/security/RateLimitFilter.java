package com.example.apigateway.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

abstract class RateLimitFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);
    private static final DefaultRedisScript<Long> SCRIPT = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            if count > tonumber(ARGV[1]) then return 0 end
            return 1
            """, Long.class);

    private static final long FAIL_OPEN_RETRY_COOLDOWN_MS = 30_000L;
    private static final long LOCAL_WINDOW_MS = 60_000L;
    private static final int LOCAL_MAX_ENTRIES = 10_000;
    private static final Pattern SENSITIVE_AUTH_PATH = Pattern.compile(
            "^((/api/services/(auth|job))?(/api/v1)?/auth/(login|hr/login|refresh|sso|forgot-password|reset-password|change-password|first-time-password)/?|"
                    + "(/api/services/recruitment)?(/api/v1)?/evaluate/.+|"
                    + "(/api/services/recruitment)?(/api/v1)?/interviews/confirmation/?)$");

    private final StringRedisTemplate redis;
    private final int limit;
    private final int authRateLimit;
    private final boolean failOpen;
    private final int authFallbackLimit;
    private final int localMaxEntries;
    private final Clock clock;
    private final MeterRegistry meterRegistry;
    private final GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor;
    private final Map<String, WindowCounter> localAuthCounters = new ConcurrentHashMap<>();

    RateLimitFilter(StringRedisTemplate redis, int limit) {
        this(redis, limit, false, Math.min(limit, 10), Clock.systemUTC(), null);
    }

    RateLimitFilter(StringRedisTemplate redis, int limit, boolean failOpen) {
        this(redis, limit, failOpen, Math.min(limit, 10), Clock.systemUTC(), null);
    }

    RateLimitFilter(StringRedisTemplate redis, int limit, boolean failOpen, int authFallbackLimit) {
        this(redis, limit, failOpen, authFallbackLimit, Clock.systemUTC(), null);
    }

    RateLimitFilter(
            StringRedisTemplate redis,
            int limit,
            boolean failOpen,
            int authFallbackLimit,
            Clock clock) {
        this(redis, limit, failOpen, authFallbackLimit, clock, null);
    }

    RateLimitFilter(
            StringRedisTemplate redis,
            int limit,
            boolean failOpen,
            int authFallbackLimit,
            Clock clock,
            MeterRegistry meterRegistry) {
        this(redis, limit, failOpen, authFallbackLimit, clock, meterRegistry, null);
    }

    RateLimitFilter(
            StringRedisTemplate redis,
            int limit,
            boolean failOpen,
            int authFallbackLimit,
            Clock clock,
            MeterRegistry meterRegistry,
            GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor) {
        this(redis, limit, limit, failOpen, authFallbackLimit, LOCAL_MAX_ENTRIES, clock, meterRegistry,
                failOpenMonitor);
    }

    RateLimitFilter(
            StringRedisTemplate redis,
            int limit,
            int authRateLimit,
            boolean failOpen,
            int authFallbackLimit,
            int localMaxEntries,
            Clock clock,
            MeterRegistry meterRegistry,
            GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor) {
        if (limit < 1) {
            throw new IllegalArgumentException("Rate limit must be at least one request per minute");
        }
        if (authRateLimit < 1) {
            throw new IllegalArgumentException("Auth rate limit must be at least one request per minute");
        }
        if (authFallbackLimit < 1) {
            throw new IllegalArgumentException("Auth fallback rate limit must be at least one request per minute");
        }
        if (localMaxEntries < 1) {
            throw new IllegalArgumentException("Local max entries must be at least 1");
        }
        this.redis = redis;
        this.limit = limit;
        this.authRateLimit = Math.min(limit, authRateLimit);
        this.failOpen = failOpen;
        this.authFallbackLimit = authFallbackLimit;
        this.localMaxEntries = localMaxEntries;
        this.clock = clock;
        this.meterRegistry = meterRegistry;
        this.failOpenMonitor = failOpenMonitor != null
                ? failOpenMonitor
                : new GatewayMetricsConfig.RateLimitFailOpenMonitor(meterRegistry, clock);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return "/api/v1/monitoring/auth-proxy".equals(uri);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if ("OPTIONS".equals(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        String identity = identity(request);
        if (identity == null) {
            chain.doFilter(request, response);
            return;
        }

        long now = clock.millis();
        if (failOpen && failOpenMonitor.isCooldownActive()) {
            if (isSensitiveAuthRequest(request) && !allowLocalAuthFallback(identity, now)) {
                GatewayMetricsConfig.recordRateLimited(meterRegistry, limiterType());
                GatewayError.write(response, 429, "Bạn đã gửi quá nhiều yêu cầu đăng nhập, vui lòng thử lại sau");
                return;
            }
            chain.doFilter(request, response);
            return;
        }

        try {
            boolean sensitiveAuth = isSensitiveAuthRequest(request);
            boolean useAuthBucket = sensitiveAuth && authRateLimit < limit;
            String redisKey = useAuthBucket ? "gateway:rate:auth:" + identity : "gateway:rate:" + identity;
            int effectiveLimit = useAuthBucket ? authRateLimit : limit;

            Long allowed = redis.execute(SCRIPT, List.of(redisKey), Integer.toString(effectiveLimit));
            if (allowed == null) {
                if (handleRedisUnavailable(request, response, identity, now,
                        "Redis returned no result for gateway rate limit")) {
                    chain.doFilter(request, response);
                }
                return;
            }
            failOpenMonitor.markFailOpen(false);
            if (allowed != 1L) {
                GatewayMetricsConfig.recordRateLimited(meterRegistry, limiterType());
                GatewayError.write(response, 429,
                        useAuthBucket
                                ? "Bạn đã gửi quá nhiều yêu cầu xác thực, vui lòng thử lại sau"
                                : "Bạn đã gửi quá nhiều yêu cầu, vui lòng thử lại sau");
                return;
            }
        } catch (DataAccessException ex) {
            if (handleRedisUnavailable(request, response, identity, now,
                    "Gateway rate limiting Redis unavailable: " + ex.getMessage())) {
                chain.doFilter(request, response);
            }
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean handleRedisUnavailable(
            HttpServletRequest request,
            HttpServletResponse response,
            String identity,
            long now,
            String reason) throws IOException {
        if (!failOpen) {
            log.error("{}", reason);
            GatewayError.write(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "Dịch vụ giới hạn tần suất không khả dụng");
            return false;
        }

        failOpenMonitor.activateFailOpen(FAIL_OPEN_RETRY_COOLDOWN_MS);
        if (isSensitiveAuthRequest(request)) {
            if (!allowLocalAuthFallback(identity, now)) {
                if (failOpenMonitor.shouldLogWarn()) {
                    log.warn("{}; local auth fallback limit ({}/min) exceeded for {}",
                            reason, authFallbackLimit, identity);
                }
                GatewayMetricsConfig.recordRateLimited(meterRegistry, limiterType());
                GatewayError.write(response, 429, "Bạn đã gửi quá nhiều yêu cầu đăng nhập, vui lòng thử lại sau");
                return false;
            }
            if (failOpenMonitor.shouldLogWarn()) {
                log.warn("{}; enforcing local auth fallback rate limit ({}/min) for {}s",
                        reason, authFallbackLimit, FAIL_OPEN_RETRY_COOLDOWN_MS / 1000);
            }
            return true;
        }

        if (failOpenMonitor.shouldLogWarn()) {
            log.warn("{}; allowing non-auth requests for {}s because fail-open is enabled",
                    reason, FAIL_OPEN_RETRY_COOLDOWN_MS / 1000);
        }
        return true;
    }

    static boolean isSensitiveAuthRequest(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null || uri.isBlank()) {
            return false;
        }
        String normalized = uri.replaceAll("/+", "/");
        if (normalized.startsWith("/api/services/auth/")) {
            return true;
        }
        return SENSITIVE_AUTH_PATH.matcher(normalized).matches();
    }

    private boolean allowLocalAuthFallback(String identity, long now) {
        if (localAuthCounters.size() >= localMaxEntries) {
            localAuthCounters.entrySet().removeIf(e -> now - e.getValue().windowStartMs >= LOCAL_WINDOW_MS);
            if (!localAuthCounters.containsKey(identity) && localAuthCounters.size() >= localMaxEntries) {
                // Fail-closed for brand-new identities when map is full of active windows;
                // never clear() active throttled counters.
                return false;
            }
        }
        WindowCounter updated = localAuthCounters.compute(identity, (k, existing) -> {
            if (existing == null || now - existing.windowStartMs >= LOCAL_WINDOW_MS) {
                return new WindowCounter(now, 1);
            }
            return new WindowCounter(existing.windowStartMs, existing.count + 1);
        });
        return updated.count <= authFallbackLimit;
    }

    private record WindowCounter(long windowStartMs, int count) {
    }

    protected abstract String identity(HttpServletRequest request);

    protected abstract String limiterType();

    protected static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    static final class IpRateLimitFilter extends RateLimitFilter {
        IpRateLimitFilter(StringRedisTemplate redis, int limit) {
            super(redis, limit, false);
        }

        IpRateLimitFilter(StringRedisTemplate redis, int limit, boolean failOpen) {
            super(redis, limit, failOpen);
        }

        IpRateLimitFilter(StringRedisTemplate redis, int limit, boolean failOpen, int authFallbackLimit) {
            super(redis, limit, failOpen, authFallbackLimit);
        }

        IpRateLimitFilter(
                StringRedisTemplate redis,
                int limit,
                boolean failOpen,
                int authFallbackLimit,
                Clock clock) {
            super(redis, limit, failOpen, authFallbackLimit, clock);
        }

        IpRateLimitFilter(
                StringRedisTemplate redis,
                int limit,
                boolean failOpen,
                int authFallbackLimit,
                MeterRegistry meterRegistry) {
            super(redis, limit, failOpen, authFallbackLimit, Clock.systemUTC(), meterRegistry);
        }

        IpRateLimitFilter(
                StringRedisTemplate redis,
                int limit,
                boolean failOpen,
                int authFallbackLimit,
                MeterRegistry meterRegistry,
                GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor) {
            super(redis, limit, failOpen, authFallbackLimit, Clock.systemUTC(), meterRegistry, failOpenMonitor);
        }

        IpRateLimitFilter(
                StringRedisTemplate redis,
                int limit,
                int authRateLimit,
                boolean failOpen,
                int authFallbackLimit,
                MeterRegistry meterRegistry,
                GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor) {
            super(redis, limit, authRateLimit, failOpen, authFallbackLimit, LOCAL_MAX_ENTRIES,
                    Clock.systemUTC(), meterRegistry, failOpenMonitor);
        }

        IpRateLimitFilter(
                StringRedisTemplate redis,
                int limit,
                int authRateLimit,
                boolean failOpen,
                int authFallbackLimit,
                int localMaxEntries,
                Clock clock,
                MeterRegistry meterRegistry,
                GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor) {
            super(redis, limit, authRateLimit, failOpen, authFallbackLimit, localMaxEntries,
                    clock, meterRegistry, failOpenMonitor);
        }

        IpRateLimitFilter(
                StringRedisTemplate redis,
                int limit,
                boolean failOpen,
                int authFallbackLimit,
                Clock clock,
                MeterRegistry meterRegistry,
                GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor) {
            super(redis, limit, failOpen, authFallbackLimit, clock, meterRegistry, failOpenMonitor);
        }

        @Override
        protected String identity(HttpServletRequest request) {
            return "ip:" + digest(request.getRemoteAddr());
        }

        @Override
        protected String limiterType() {
            return "ip";
        }
    }

    static final class UserRateLimitFilter extends RateLimitFilter {
        UserRateLimitFilter(StringRedisTemplate redis, int limit) {
            super(redis, limit, false);
        }

        UserRateLimitFilter(StringRedisTemplate redis, int limit, boolean failOpen) {
            super(redis, limit, failOpen);
        }

        UserRateLimitFilter(StringRedisTemplate redis, int limit, boolean failOpen, int authFallbackLimit) {
            super(redis, limit, failOpen, authFallbackLimit);
        }

        UserRateLimitFilter(
                StringRedisTemplate redis,
                int limit,
                boolean failOpen,
                int authFallbackLimit,
                MeterRegistry meterRegistry) {
            super(redis, limit, failOpen, authFallbackLimit, Clock.systemUTC(), meterRegistry);
        }

        UserRateLimitFilter(
                StringRedisTemplate redis,
                int limit,
                int authRateLimit,
                boolean failOpen,
                int authFallbackLimit,
                MeterRegistry meterRegistry,
                GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor) {
            super(redis, limit, authRateLimit, failOpen, authFallbackLimit, LOCAL_MAX_ENTRIES,
                    Clock.systemUTC(), meterRegistry, failOpenMonitor);
        }

        UserRateLimitFilter(
                StringRedisTemplate redis,
                int limit,
                boolean failOpen,
                int authFallbackLimit,
                MeterRegistry meterRegistry,
                GatewayMetricsConfig.RateLimitFailOpenMonitor failOpenMonitor) {
            super(redis, limit, failOpen, authFallbackLimit, Clock.systemUTC(), meterRegistry, failOpenMonitor);
        }

        @Override
        protected String identity(HttpServletRequest request) {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            return authentication != null && authentication.isAuthenticated()
                    ? "user:" + digest(authentication.getName())
                    : null;
        }

        @Override
        protected String limiterType() {
            return "user";
        }
    }
}
