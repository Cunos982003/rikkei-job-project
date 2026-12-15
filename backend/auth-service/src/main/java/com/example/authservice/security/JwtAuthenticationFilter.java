package com.example.authservice.security;

import com.example.authservice.entity.User;
import com.example.authservice.entity.UserStatus;
import com.example.authservice.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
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

    private final JwtTokenProvider jwtTokenProvider;
    private final UserRepository userRepository;
    private final String internalServiceToken;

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

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String token = resolveToken(request);

        if (StringUtils.hasText(token) && jwtTokenProvider.validateToken(token)) {
            Authentication authentication = jwtTokenProvider.getAuthentication(token);
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        if (SecurityContextHolder.getContext().getAuthentication() != null
            && SecurityContextHolder.getContext().getAuthentication().isAuthenticated()) {
            var principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
            if (principal instanceof String principalStr && !principalStr.isBlank()) {
                request.setAttribute("currentUser", principalStr);
                java.util.Optional<User> userOpt;
                try {
                    java.util.UUID uid = java.util.UUID.fromString(principalStr);
                    userOpt = userRepository.findById(uid);
                } catch (IllegalArgumentException e) {
                    userOpt = userRepository.findByEmail(principalStr);
                }
                if (userOpt.isPresent()) {
                    User user = userOpt.get();
                    if (!isPublicAuthPath(request.getRequestURI())) {
                        Instant now = Instant.now();
                        if (user.getStatus() == UserStatus.LOCKED
                                && (user.getLockedUntil() == null || user.getLockedUntil().isAfter(now))) {
                            SecurityContextHolder.clearContext();
                            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                            response.setContentType("application/json");
                            response.setCharacterEncoding("UTF-8");
                            response.getWriter().write("{\"success\":false,\"statusCode\":403,\"message\":\"Tài khoản đã bị khoá\"}");
                            return;
                        }
                    }
                    if (user.isMustChangePassword()) {
                        request.setAttribute("mustChangePassword", true);
                    }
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
        if (!StringUtils.hasText(internalServiceToken) || !HttpMethod.GET.matches(request.getMethod())) {
            return false;
        }
        String uri = request.getRequestURI();
        if (!"/api/v1/auth/internal/hr-accounts".equals(uri)
            && !"/api/v1/auth/internal/hr-accounts/count".equals(uri)
            && !"/api/v1/auth/internal/user-counts-by-roles".equals(uri)
            && !"/api/v1/auth/internal/user-ids-by-roles".equals(uri)
            && !"/api/v1/auth/internal/active-users-by-roles".equals(uri)
            && !uri.startsWith("/api/v1/auth/internal/users/")) {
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

    private boolean isPublicAuthPath(String uri) {
        if (uri == null) {
            return false;
        }
        return uri.contains("/login")
            || uri.contains("/sso")
            || uri.contains("/forgot-password")
            || uri.contains("/reset-password");
    }

    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
