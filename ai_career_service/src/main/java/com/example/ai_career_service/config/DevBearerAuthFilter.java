package com.example.ai_career_service.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Dev-only: trusts the "sub" and "role" claims of any Bearer JWT WITHOUT verifying its signature.
 * Active only with the "dev" profile.
 */
@Component
@Profile("dev")
public class DevBearerAuthFilter extends OncePerRequestFilter {

    private static final Pattern SUB = Pattern.compile("\"sub\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern ROLE = Pattern.compile("\"role\"\\s*:\\s*\"([^\"]+)\"");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String payload = decodePayload(request.getHeader("Authorization"));
        if (payload == null) {
            chain.doFilter(request, response);
            return;
        }
        String subject = extractClaim(payload, SUB);
        String jwtRole = extractClaim(payload, ROLE);
        String existingRole = request.getHeader("X-User-Role");
        String resolvedRole = (existingRole != null && !existingRole.isBlank()) ? existingRole : jwtRole;

        if (subject == null && resolvedRole == null) {
            chain.doFilter(request, response);
            return;
        }

        Principal principal = subject != null ? () -> subject : request.getUserPrincipal();
        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override
            public Principal getUserPrincipal() {
                return principal;
            }

            @Override
            public String getHeader(String name) {
                if ("X-User-Role".equalsIgnoreCase(name) && resolvedRole != null) {
                    return resolvedRole;
                }
                return super.getHeader(name);
            }
        }, response);
    }

    private String decodePayload(String header) {
        if (header == null || !header.startsWith("Bearer ")) {
            return null;
        }
        String[] parts = header.substring(7).trim().split("\\.");
        if (parts.length < 2) {
            return null;
        }
        try {
            return new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String extractClaim(String payload, Pattern pattern) {
        Matcher matcher = pattern.matcher(payload);
        return matcher.find() ? matcher.group(1) : null;
    }
}
