package com.example.authservice.security;

import com.example.authservice.entity.User;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Pattern INTERNAL_USER_LOCK_PATTERN = Pattern.compile(
            "^/api/v1/auth/internal/users/[0-9a-fA-F-]{36}/lock/?$");
    private static final Pattern INTERNAL_HR_LOCK_UNLOCK_PATTERN = Pattern.compile(
            "^/api/v1/auth/internal/hr-accounts/[0-9a-fA-F-]{36}/(lock|unlock)/?$");
    private static final Pattern INTERNAL_HR_GET_BY_ID_PATTERN = Pattern.compile(
            "^/api/v1/auth/internal/hr-accounts/[0-9a-fA-F-]{36}/?$");
    private static final Pattern INTERNAL_USER_ERASURE_PATTERN = Pattern.compile(
            "^/api/v1/auth/internal/[0-9a-fA-F-]{36}/erasure/?$");
    private static final Set<String> PUBLIC_AUTH_SUBPATHS = Set.of(
            "/login",
            "/hr/login",
            "/sso",
            "/refresh",
            "/logout",
            "/forgot-password",
            "/reset-password");

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final String internalServiceToken;
    private TokenRevocationService tokenRevocationService;

    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider, UserRepository userRepository) {
        this(jwtTokenProvider, userRepository, "");
    }

    @Autowired
    public JwtAuthenticationFilter(
            JwtTokenProvider jwtTokenProvider,
            UserRepository userRepository,
            @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.userRepository = userRepository;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Autowired(required = false)
    public void setTokenRevocationService(TokenRevocationService tokenRevocationService) {
        this.tokenRevocationService = tokenRevocationService;
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String token = resolveToken(request);
        Claims parsedClaims = null;

        if (StringUtils.hasText(token) && jwtTokenProvider.validateToken(token)) {
            parsedClaims = jwtTokenProvider.getClaims(token);
            Authentication authentication = jwtTokenProvider.getAuthentication(token);
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        if (SecurityContextHolder.getContext().getAuthentication() != null
            && SecurityContextHolder.getContext().getAuthentication().isAuthenticated()) {
            var principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
            if (principal instanceof String principalStr && !principalStr.isBlank()) {
                request.setAttribute("currentUser", principalStr);
                Optional<User> userOpt;
                UUID parsedUid = null;
                try {
                    parsedUid = UUID.fromString(principalStr);
                    userOpt = userRepository.findById(parsedUid);
                } catch (IllegalArgumentException e) {
                    userOpt = userRepository.findByEmailIgnoreCase(principalStr);
                }

                boolean mustChange = isMustChangePasswordClaim(parsedClaims);
                if (userOpt.isPresent()) {
                    User user = userOpt.get();
                    if (!isPublicAuthPath(request.getRequestURI())) {
                        Instant now = Instant.now();
                        if (user.getStatus() == UserStatus.LOCKED
                                && (user.getLockedUntil() == null || user.getLockedUntil().isAfter(now))) {
                            SecurityContextHolder.clearContext();
                            writeErrorJson(response, HttpServletResponse.SC_FORBIDDEN, "ACCOUNT_LOCKED", "Tài khoản đã bị khoá");
                            return;
                        }
                    }
                    if (user.isMustChangePassword()) {
                        mustChange = true;
                        request.setAttribute("mustChangePassword", true);
                    }
                }

                // Check Redis token revocation (auth:revoked-user / auth:revoked-before) after DB lock check
                UUID effectiveUid = parsedUid != null ? parsedUid : userOpt.map(User::getId).orElse(null);
                if (parsedClaims != null && tokenRevocationService != null && effectiveUid != null
                        && !isPublicAuthPath(request.getRequestURI())) {
                    String revocationReason = tokenRevocationService.checkTokenRevocation(
                            effectiveUid,
                            parsedClaims.getIssuedAt(),
                            parsedClaims.get("sid", String.class));
                    if (revocationReason != null) {
                        SecurityContextHolder.clearContext();
                        writeErrorJson(response, HttpServletResponse.SC_UNAUTHORIZED, "TOKEN_REVOKED", revocationReason);
                        return;
                    }
                }

                if (mustChange && !isPublicAuthPath(request.getRequestURI()) && !isAllowedDuringPasswordChange(request)) {
                    SecurityContextHolder.clearContext();
                    writeErrorJson(
                            response,
                            HttpServletResponse.SC_FORBIDDEN,
                            "MUST_CHANGE_PASSWORD",
                            "Bắt buộc phải đổi mật khẩu lần đầu trước khi tiếp tục sử dụng hệ thống");
                    return;
                }
            }
        }

        if (SecurityContextHolder.getContext().getAuthentication() == null
            && isValidInternalServiceCall(request)) {
            UsernamePasswordAuthenticationToken internalAuth = new UsernamePasswordAuthenticationToken(
                "internal-service",
                null,
                List.of(new SimpleGrantedAuthority("ROLE_INTERNAL_SERVICE"))
            );
            SecurityContextHolder.getContext().setAuthentication(internalAuth);
        }

        filterChain.doFilter(request, response);
    }

    private boolean isValidInternalServiceCall(HttpServletRequest request) {
        if (!StringUtils.hasText(internalServiceToken)) {
            return false;
        }
        String uri = request.getRequestURI();
        if (!StringUtils.hasText(uri)) {
            return false;
        }
        boolean pathAllowed;
        if (HttpMethod.GET.matches(request.getMethod())) {
            pathAllowed = "/api/v1/auth/internal/hr-accounts".equals(uri)
                    || "/api/v1/auth/internal/hr-accounts/count".equals(uri)
                    || INTERNAL_HR_GET_BY_ID_PATTERN.matcher(uri).matches()
                    || "/api/v1/auth/internal/user-counts-by-roles".equals(uri)
                    || "/api/v1/auth/internal/user-ids-by-roles".equals(uri)
                    || "/api/v1/auth/internal/active-users-by-roles".equals(uri)
                    || uri.startsWith("/api/v1/auth/internal/settings/")
                    || uri.startsWith("/api/v1/auth/internal/users/");
        } else if (HttpMethod.POST.matches(request.getMethod())) {
            pathAllowed = "/api/v1/auth/internal/users/batch".equals(uri)
                    || "/api/v1/auth/internal/users/mentor-session".equals(uri)
                    || INTERNAL_USER_LOCK_PATTERN.matcher(uri).matches()
                    || INTERNAL_HR_LOCK_UNLOCK_PATTERN.matcher(uri).matches();
        } else if (HttpMethod.DELETE.matches(request.getMethod())) {
            pathAllowed = INTERNAL_USER_ERASURE_PATTERN.matcher(uri).matches();
        } else {
            pathAllowed = false;
        }
        if (!pathAllowed) {
            return false;
        }
        String providedToken = request.getHeader("X-Internal-Service-Token");
        if (!StringUtils.hasText(providedToken)) {
            return false;
        }
        return MessageDigest.isEqual(
            providedToken.trim().getBytes(StandardCharsets.UTF_8),
            internalServiceToken.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    private static boolean isMustChangePasswordClaim(Claims claims) {
        if (claims == null) {
            return false;
        }
        Object raw = claims.get("mustChangePassword");
        if (raw instanceof Boolean b) {
            return b;
        }
        if (raw instanceof String s) {
            return Boolean.parseBoolean(s.trim());
        }
        return false;
    }

    private static String normalizeUri(String uri) {
        if (uri == null || uri.isBlank()) {
            return "";
        }
        String normalized = uri.replaceAll("/+", "/");
        if (normalized.endsWith("/") && normalized.length() > 1) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private static boolean isAllowedDuringPasswordChange(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String normalized = normalizeUri(request.getRequestURI());
        if (normalized.isEmpty()) {
            return false;
        }
        if (HttpMethod.GET.matches(request.getMethod())
                && ("/api/v1/auth/me".equals(normalized) || "/auth/me".equals(normalized))) {
            return true;
        }
        return HttpMethod.POST.matches(request.getMethod())
                && ("/api/v1/auth/first-time-password".equals(normalized)
                        || "/auth/first-time-password".equals(normalized)
                        || "/api/v1/auth/change-password".equals(normalized)
                        || "/auth/change-password".equals(normalized));
    }

    private boolean isPublicAuthPath(String uri) {
        String normalized = normalizeUri(uri);
        String subPath;
        if (normalized.startsWith("/api/v1/auth/")) {
            subPath = normalized.substring("/api/v1/auth".length());
        } else if (normalized.startsWith("/auth/")) {
            subPath = normalized.substring("/auth".length());
        } else {
            return false;
        }
        return PUBLIC_AUTH_SUBPATHS.contains(subPath) || subPath.startsWith("/sso/");
    }

    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }

    private static void writeErrorJson(HttpServletResponse response, int status, String errorCode, String message)
            throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        String escapedMessage = message == null ? "" : message.replace("\\", "\\\\").replace("\"", "\\\"");
        String body = "{\"success\":false,\"statusCode\":%d,\"code\":\"%s\",\"message\":\"%s\",\"data\":null,\"timestamp\":\"%s\"}"
                .formatted(status, errorCode, escapedMessage, Instant.now().toString());
        response.getWriter().write(body);
    }
}
