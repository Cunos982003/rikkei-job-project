package com.example.apigateway.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

final class JwtAuthenticationFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    static final String REVOKED_USER_KEY_PREFIX = "auth:revoked-user:";
    static final String REVOKED_BEFORE_KEY_PREFIX = "auth:revoked-before:";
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
        if (header != null) {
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
                if (MonitoringAuthController.GRAFANA_SSO_TOKEN_TYPE.equals(tokenType)
                        && !isMonitoringEndpoint(request)) {
                    throw new IllegalArgumentException("Grafana SSO token cannot be used outside monitoring endpoints");
                }
                String userId = claims.get("userId", String.class);
                if (userId == null || userId.isBlank()) {
                    userId = claims.getSubject();
                }
                if (userId == null || userId.isBlank()) {
                    throw new IllegalArgumentException("JWT user ID is missing");
                }

                String revocationError = checkRedisRevocation(userId, claims.getIssuedAt());
                if (revocationError != null) {
                    SecurityContextHolder.clearContext();
                    GatewayMetricsConfig.recordAuthFailure(meterRegistry, "401");
                    GatewayError.write(response, HttpServletResponse.SC_UNAUTHORIZED, revocationError);
                    return;
                }

                String role = claims.get("role", String.class);
                if (role == null || role.isBlank()) {
                    role = claims.get("roles", String.class);
                }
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
            } catch (JwtException | IllegalArgumentException ex) {
                SecurityContextHolder.clearContext();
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

    private String checkRedisRevocation(String userId, Date issuedAt) {
        if (redis == null) {
            return null;
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs < redisSkipUntilMs) {
            return null;
        }
        try {
            String locked = redis.opsForValue().get(REVOKED_USER_KEY_PREFIX + userId);
            if (locked != null && !locked.isBlank()) {
                return "Tài khoản đã bị khóa";
            }
            String revokedBeforeRaw = redis.opsForValue().get(REVOKED_BEFORE_KEY_PREFIX + userId);
            if (revokedBeforeRaw != null && !revokedBeforeRaw.isBlank()) {
                long revokedBeforeEpochSec = Long.parseLong(revokedBeforeRaw.trim());
                long iatEpochSec = issuedAt != null ? issuedAt.toInstant().getEpochSecond() : 0L;
                if (iatEpochSec <= revokedBeforeEpochSec) {
                    return "Phiên đăng nhập đã hết hiệu lực, vui lòng đăng nhập lại";
                }
            }
        } catch (Exception ex) {
            redisSkipUntilMs = nowMs + REDIS_FAILURE_COOLDOWN_MS;
            log.warn("Redis revocation check skipped for userId={} (cooldown 30s): {}", userId, ex.getMessage());
        }
        return null;
    }
}
