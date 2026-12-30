package com.example.apigateway.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
/**
 * Endpoints phục vụ Grafana Auth Proxy + Nginx auth_request:
 * - {@code POST /api/v1/monitoring/session}: đổi Bearer JWT (ROLE_ADMIN) thành HttpOnly cookie chứa Grafana SSO JWT (8 giờ) cho path {@code /grafana}.
 * - {@code GET /api/v1/monitoring/auth-proxy}: Nginx {@code auth_request} gọi nội bộ để kiểm tra cookie JWT và lấy header {@code X-WEBAUTH-USER}.
 * - {@code DELETE /api/v1/monitoring/session}: xóa cookie khi đăng xuất.
 */
@RestController
@RequestMapping("/api/v1/monitoring")
public class MonitoringAuthController {

    static final String GRAFANA_COOKIE_NAME = "rikkei_grafana_token";
    static final String GRAFANA_SSO_TOKEN_TYPE = "grafana-sso";

    private final SecretKey signingKey;
    private final long sessionTtlSeconds;

    public MonitoringAuthController(
            @Value("${app.jwt.secret}") String jwtSecret,
            @Value("${app.monitoring.session-ttl-seconds:28800}") long sessionTtlSeconds) {
        this.signingKey = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        this.sessionTtlSeconds = Math.max(60L, sessionTtlSeconds);
    }

    @Operation(summary = "Tạo mới phiên")
    @PostMapping("/session")
    public ResponseEntity<Void> createSession(HttpServletRequest request, Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof GatewayPrincipal principal)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        Instant now = Instant.now();
        String ssoToken = Jwts.builder()
                .id(java.util.UUID.randomUUID().toString())
                .subject(principal.userId())
                .claim("userId", principal.userId())
                .claim("sid", java.util.UUID.randomUUID().toString())
                .claim("role", principal.role() != null ? principal.role() : "ROLE_ADMIN")
                .claim("type", GRAFANA_SSO_TOKEN_TYPE)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(sessionTtlSeconds)))
                .signWith(signingKey)
                .compact();

        ResponseCookie cookie = ResponseCookie.from(GRAFANA_COOKIE_NAME, ssoToken)
                .httpOnly(true)
                .secure(isHttpsRequest(request))
                .sameSite("Lax")
                .path("/grafana")
                .maxAge(sessionTtlSeconds)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .cacheControl(CacheControl.noStore())
                .build();
    }

    @Operation(summary = "Xóa clear phiên")
    @DeleteMapping("/session")
    public ResponseEntity<Void> clearSession(HttpServletRequest request) {
        ResponseCookie cleared = ResponseCookie.from(GRAFANA_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(isHttpsRequest(request))
                .sameSite("Lax")
                .path("/grafana")
                .maxAge(0)
                .build();

        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cleared.toString())
                .cacheControl(CacheControl.noStore())
                .build();
    }

    @Operation(summary = "Xác minh xác thực proxy")
    @GetMapping("/auth-proxy")
    public ResponseEntity<Void> verifyAuthProxy(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof GatewayPrincipal principal)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String webAuthUser = "admin-" + principal.userId();
        return ResponseEntity.ok()
                .header("X-WEBAUTH-USER", webAuthUser)
                .header("X-WEBAUTH-ROLE", "Admin")
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private static boolean isHttpsRequest(HttpServletRequest request) {
        if (request.isSecure()) {
            return true;
        }
        String forwardedProto = request.getHeader("X-Forwarded-Proto");
        if ("https".equalsIgnoreCase(forwardedProto)) {
            return true;
        }
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin != null && origin.startsWith("https://")) {
            return true;
        }
        String referer = request.getHeader(HttpHeaders.REFERER);
        return referer != null && referer.startsWith("https://");
    }
}
