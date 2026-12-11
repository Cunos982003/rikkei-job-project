package com.example.apigateway.security;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Blocks non-ADMIN traffic with 503 Service Unavailable when maintenance mode is enabled in Redis.
 */
final class MaintenanceModeFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(MaintenanceModeFilter.class);
    static final String MAINTENANCE_KEY = "system:settings:system.maintenance_mode";

    private final StringRedisTemplate redis;

    MaintenanceModeFilter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (redis == null || isAlwaysAllowedPath(request.getRequestURI()) || isAdminAuthenticated()) {
            chain.doFilter(request, response);
            return;
        }
        try {
            String value = redis.opsForValue().get(MAINTENANCE_KEY);
            if ("true".equalsIgnoreCase(value != null ? value.trim() : "")) {
                GatewayError.write(
                        response,
                        HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                        "Hệ thống đang bảo trì, vui lòng quay lại sau.");
                return;
            }
        } catch (Exception ex) {
            log.warn("Maintenance mode Redis check skipped: {}", ex.getMessage());
        }
        chain.doFilter(request, response);
    }

    private boolean isAlwaysAllowedPath(String path) {
        if (path == null) return false;
        return path.startsWith("/actuator")
                || path.startsWith("/error")
                || path.startsWith("/api/v1/auth/")
                || path.startsWith("/auth/")
                || path.startsWith("/api/services/auth/")
                || path.startsWith("/api/v1/admin/");
    }

    private boolean isAdminAuthenticated() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
