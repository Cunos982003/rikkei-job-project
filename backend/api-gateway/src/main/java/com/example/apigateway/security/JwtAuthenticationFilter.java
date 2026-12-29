package com.example.apigateway.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import javax.crypto.SecretKey;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

final class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    static final String REVOKED_USER_KEY_PREFIX = "auth:revoked-user:";
    static final String REVOKED_BEFORE_KEY_PREFIX = "auth:revoked-before:";
    static final String REVOKED_SESSION_KEY_PREFIX = "auth:revoked-session:";
    private static final long REDIS_FAILURE_COOLDOWN_MS = 30_000L;

    private final SecretKey key;
    private final StringRedisTemplate redis;
    private final MeterRegistry meterRegistry;
    private volatile long redisSkipUntilMs = 0L;

    JwtAuthenticationFilter(String secret) {
        this(secret, null, null);
    }

    JwtAuthenticationFilter(String secret, StringRedisTemplate redis) {
        this(secret, redis, null);
    }

    JwtAuthenticationFilter(String secret, StringRedisTemplate redis, MeterRegistry meterRegistry) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.redis = redis;
        this.meterRegistry = meterRegistry;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        String token = null;
        if (header != null && !isPublicRefreshOrLogout(request)) {
            if (!header.startsWith("Bearer ")) {
                GatewayMetricsConfig.recordAuthFailure(meterRegistry, "401");
                GatewayError.write(response, HttpServletResponse.SC_UNAUTHORIZED, "Yêu cầu xác thực");
                return;
            }
            token = header.substring(7).trim();
        } else if (isMonitoringEndpoint(request)) {
            token = extractCookieToken(request, "rikkei_grafana_token");
        }

        if (token != null && !token.isBlank()) {
            try {
                Claims claims = Jwts.parser().verifyWith(key).build()
                        .parseSignedClaims(token).getPayload();
                if (claims.getExpiration() == null) {
                    throw new IllegalArgumentException("JWT expiration is missing");
                }
                String tokenType = claims.get("type", String.class);
                if (tokenType != null && !tokenType.isBlank()) {
                    boolean allowedGrafanaSso = MonitoringAuthController.GRAFANA_SSO_TOKEN_TYPE.equals(tokenType)
                            && isMonitoringEndpoint(request);
                    if (!allowedGrafanaSso && !"access".equalsIgnoreCase(tokenType.trim())) {
                        throw new IllegalArgumentException("Scoped token type is not allowed for general API access");
                    }
                }
                String tokenUse = claims.get("tokenUse", String.class);
                if (tokenUse != null && !tokenUse.isBlank() && !"access".equalsIgnoreCase(tokenUse.trim())) {
                    throw new IllegalArgumentException("Non-access tokenUse cannot be used as Bearer access token");
                }
                String userId = claims.get("userId", String.class);
                if (userId == null || userId.isBlank()) {
                    userId = claims.getSubject();
                }
                if (userId == null || userId.isBlank()) {
                    throw new IllegalArgumentException("JWT user ID is missing");
                }

                String revocationError = checkRedisRevocation(
                        userId,
                        claims.getIssuedAt(),
                        claims.get("sid", String.class));
                if (revocationError != null) {
                    SecurityContextHolder.clearContext();
                    request.removeAttribute(TraceCorrelationFilter.VERIFIED_USER_ID_ATTR);
                    request.removeAttribute(TraceCorrelationFilter.VERIFIED_USER_ROLE_ATTR);
                    GatewayMetricsConfig.recordAuthFailure(meterRegistry, "401");
                    GatewayError.write(response, HttpServletResponse.SC_UNAUTHORIZED, revocationError);
                    return;
                }

                if (isMustChangePasswordClaim(claims) && !isAllowedDuringPasswordChange(request)) {
                    SecurityContextHolder.clearContext();
                    request.removeAttribute(TraceCorrelationFilter.VERIFIED_USER_ID_ATTR);
                    request.removeAttribute(TraceCorrelationFilter.VERIFIED_USER_ROLE_ATTR);
                    GatewayMetricsConfig.recordAuthFailure(meterRegistry, "403");
                    GatewayError.write(
                            response,
                            HttpServletResponse.SC_FORBIDDEN,
                            "Bắt buộc phải đổi mật khẩu lần đầu trước khi tiếp tục sử dụng hệ thống");
                    return;
                }

                String role = extractRole(claims);
                String companyId = claims.get("companyId", String.class);
                String email = claims.get("email", String.class);
                if (email != null) {
                    email = email.trim();
                    if (email.isEmpty()) {
                        email = null;
                    }
                }

                List<SimpleGrantedAuthority> authorities = (role != null && !role.isBlank())
                        ? List.of(new SimpleGrantedAuthority("ROLE_" + role.replace("ROLE_", "")))
                        : List.of();

                GatewayPrincipal principal = new GatewayPrincipal(userId, role, companyId, email);
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(principal, null, authorities));
                request.setAttribute(TraceCorrelationFilter.VERIFIED_USER_ID_ATTR, userId);
                if (role != null && !role.isBlank()) {
                    request.setAttribute(TraceCorrelationFilter.VERIFIED_USER_ROLE_ATTR, role);
                }
            } catch (JwtException | IllegalArgumentException ex) {
                SecurityContextHolder.clearContext();
                request.removeAttribute(TraceCorrelationFilter.VERIFIED_USER_ID_ATTR);
                request.removeAttribute(TraceCorrelationFilter.VERIFIED_USER_ROLE_ATTR);
                GatewayMetricsConfig.recordAuthFailure(meterRegistry, "401");
                GatewayError.write(response, HttpServletResponse.SC_UNAUTHORIZED, "Token không hợp lệ");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean isMonitoringEndpoint(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri != null && uri.startsWith("/api/v1/monitoring/");
    }

    private static boolean isMustChangePasswordClaim(Claims claims) {
        Object raw = claims.get("mustChangePassword");
        if (raw instanceof Boolean b) {
            return b;
        }
        if (raw instanceof String s) {
            return Boolean.parseBoolean(s.trim());
        }
        return false;
    }

    static boolean isAllowedDuringPasswordChange(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String uri = request.getRequestURI();
        if (uri == null || uri.isBlank()) {
            return false;
        }
        String normalized = uri.replaceAll("/+", "/");
        if (normalized.endsWith("/") && normalized.length() > 1) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        String method = request.getMethod();
        if ("DELETE".equalsIgnoreCase(method) && "/api/v1/monitoring/session".equals(normalized)) {
            return true;
        }
        if ("GET".equalsIgnoreCase(method) && (
                "/api/v1/auth/me".equals(normalized)
                        || "/auth/me".equals(normalized)
                        || "/api/services/auth/api/v1/auth/me".equals(normalized)
                        || "/api/services/auth/auth/me".equals(normalized))) {
            return true;
        }
        return "POST".equalsIgnoreCase(method) && (
                "/api/v1/auth/first-time-password".equals(normalized)
                        || "/auth/first-time-password".equals(normalized)
                        || "/api/v1/auth/change-password".equals(normalized)
                        || "/auth/change-password".equals(normalized)
                        || "/api/v1/auth/refresh".equals(normalized)
                        || "/auth/refresh".equals(normalized)
                        || "/api/v1/auth/logout".equals(normalized)
                        || "/auth/logout".equals(normalized)
                        || "/api/services/auth/api/v1/auth/first-time-password".equals(normalized)
                        || "/api/services/auth/auth/first-time-password".equals(normalized)
                        || "/api/services/auth/api/v1/auth/change-password".equals(normalized)
                        || "/api/services/auth/auth/change-password".equals(normalized)
                        || "/api/services/auth/api/v1/auth/refresh".equals(normalized)
                        || "/api/services/auth/auth/refresh".equals(normalized)
                        || "/api/services/auth/api/v1/auth/logout".equals(normalized)
                        || "/api/services/auth/auth/logout".equals(normalized));
    }

    private static boolean isPublicRefreshOrLogout(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null || uri.isBlank()) {
            return false;
        }
        String normalized = uri.replaceAll("/+", "/");
        if (normalized.endsWith("/") && normalized.length() > 1) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if ("DELETE".equalsIgnoreCase(request.getMethod())) {
            return "/api/v1/monitoring/session".equals(normalized)
                    || "/api/services/monitoring/api/v1/monitoring/session".equals(normalized);
        }
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        return "/api/v1/auth/refresh".equals(normalized)
                || "/auth/refresh".equals(normalized)
                || "/api/v1/auth/logout".equals(normalized)
                || "/auth/logout".equals(normalized)
                || "/api/services/auth/api/v1/auth/refresh".equals(normalized)
                || "/api/services/auth/auth/refresh".equals(normalized)
                || "/api/services/auth/api/v1/auth/logout".equals(normalized)
                || "/api/services/auth/auth/logout".equals(normalized);
    }

    private static String extractCookieToken(HttpServletRequest request, String cookieName) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue().trim();
            }
        }
        return null;
    }

    static String extractRole(Claims claims) {
        Object rawRole = claims.get("role");
        if (rawRole instanceof String roleStr && !roleStr.isBlank()) {
            return roleStr.trim();
        }
        Object rawRoles = claims.get("roles");
        if (rawRoles instanceof String rolesStr && !rolesStr.isBlank()) {
            String first = rolesStr.split(",")[0].trim();
            return first.isBlank() ? null : first;
        }
        if (rawRoles instanceof Collection<?> rolesCollection) {
            for (Object item : rolesCollection) {
                if (item != null) {
                    String candidate = item.toString().trim();
                    if (!candidate.isBlank()) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }

    private String checkRedisRevocation(String userId, Date issuedAt, String sessionId) {
        if (redis == null) {
            return null;
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs < redisSkipUntilMs) {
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
                    long revokedBeforeEpochSec = Long.parseLong(revokedBeforeRaw.trim());
                    long iatEpochSec = issuedAt != null ? issuedAt.toInstant().getEpochSecond() : 0L;
                    if (iatEpochSec <= revokedBeforeEpochSec) {
                        return "Phiên đăng nhập đã hết hiệu lực, vui lòng đăng nhập lại";
                    }
                } catch (NumberFormatException ex) {
                    log.warn("Malformed auth:revoked-before value for userId={}: '{}'", userId, revokedBeforeRaw);
                }
            }
        } catch (Exception ex) {
            redisSkipUntilMs = nowMs + REDIS_FAILURE_COOLDOWN_MS;
            log.warn("Redis revocation check skipped for userId={} (cooldown 30s): {}", userId, ex.getMessage());
        }
        return null;
    }
}
