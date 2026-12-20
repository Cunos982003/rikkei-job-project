package com.example.ai_career_service.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;
    private final String internalServiceToken;

    public JwtAuthenticationFilter(
            JwtTokenProvider jwtTokenProvider,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String resolvedUserId = null;
        String resolvedRole = null;

        if (isValidInternalServiceCall(request)) {
            UsernamePasswordAuthenticationToken internalAuth = new UsernamePasswordAuthenticationToken(
                    "internal-service",
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_INTERNAL_SERVICE"))
            );
            SecurityContextHolder.getContext().setAuthentication(internalAuth);
            resolvedRole = "ROLE_INTERNAL_SERVICE";
        } else {
            String token = resolveBearerToken(request);
            if (StringUtils.hasText(token) && jwtTokenProvider.validateToken(token)) {
                Authentication authentication = jwtTokenProvider.getAuthentication(token);
                if (authentication != null) {
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                    resolvedUserId = authentication.getName();
                    resolvedRole = authentication.getAuthorities().stream()
                            .map(GrantedAuthority::getAuthority)
                            .findFirst()
                            .orElse(null);
                }
            }
        }

        final String finalUserId = resolvedUserId;
        final String finalRole = resolvedRole;

        HttpServletRequest sanitizedRequest = new HttpServletRequestWrapper(request) {
            @Override
            public String getHeader(String name) {
                if ("X-User-Id".equalsIgnoreCase(name)) {
                    return finalUserId;
                }
                if ("X-User-Role".equalsIgnoreCase(name)) {
                    return finalRole;
                }
                return super.getHeader(name);
            }

            @Override
            public Enumeration<String> getHeaders(String name) {
                if ("X-User-Id".equalsIgnoreCase(name)) {
                    return finalUserId != null
                            ? Collections.enumeration(List.of(finalUserId))
                            : Collections.emptyEnumeration();
                }
                if ("X-User-Role".equalsIgnoreCase(name)) {
                    return finalRole != null
                            ? Collections.enumeration(List.of(finalRole))
                            : Collections.emptyEnumeration();
                }
                return super.getHeaders(name);
            }

            @Override
            public Enumeration<String> getHeaderNames() {
                List<String> names = new ArrayList<>();
                Enumeration<String> parentNames = super.getHeaderNames();
                while (parentNames != null && parentNames.hasMoreElements()) {
                    String headerName = parentNames.nextElement();
                    if (!"X-User-Id".equalsIgnoreCase(headerName)
                            && !"X-User-Role".equalsIgnoreCase(headerName)) {
                        names.add(headerName);
                    }
                }
                if (finalUserId != null) {
                    names.add("X-User-Id");
                }
                if (finalRole != null) {
                    names.add("X-User-Role");
                }
                return Collections.enumeration(names);
            }
        };

        filterChain.doFilter(sanitizedRequest, response);
    }

    private boolean isValidInternalServiceCall(HttpServletRequest request) {
        if (!StringUtils.hasText(internalServiceToken)) {
            return false;
        }
        String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        boolean isInternalEndpoint = uri.startsWith("/internal/")
                || uri.startsWith("/api/v1/ai/internal/")
                || (uri.startsWith("/api/v1/recruitments/") && uri.endsWith("/match-score"));
        if (!isInternalEndpoint) {
            return false;
        }
        String providedToken = request.getHeader("X-Internal-Service-Token");
        if (!StringUtils.hasText(providedToken)) {
            return false;
        }
        return MessageDigest.isEqual(
                providedToken.trim().getBytes(StandardCharsets.UTF_8),
                internalServiceToken.getBytes(StandardCharsets.UTF_8));
    }

    private String resolveBearerToken(HttpServletRequest request) {
        String bearer = request.getHeader("Authorization");
        if (StringUtils.hasText(bearer) && bearer.startsWith("Bearer ")) {
            return bearer.substring(7).trim();
        }
        return null;
    }
}
