package com.example.evidenceservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;

    @Value("${app.internal.service-token:}")
    private String internalServiceToken;

    public JwtAuthenticationFilter(JwtTokenProvider jwtTokenProvider) {
        this.jwtTokenProvider = jwtTokenProvider;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String token = resolveToken(request);
        String resolvedUserId = null;
        String resolvedRole = null;
        String resolvedEmail = null;
        String resolvedCompanyId = null;

        boolean hasValidInternalToken = false;
        if (StringUtils.hasText(internalServiceToken)) {
            String providedToken = request.getHeader("X-Internal-Service-Token");
            hasValidInternalToken = StringUtils.hasText(providedToken)
                    && MessageDigest.isEqual(
                            providedToken.trim().getBytes(StandardCharsets.UTF_8),
                            internalServiceToken.trim().getBytes(StandardCharsets.UTF_8));
        }

        if (StringUtils.hasText(token) && jwtTokenProvider.validateToken(token)) {
            Authentication authentication = jwtTokenProvider.getAuthentication(token);
            resolvedUserId = jwtTokenProvider.getUserId(token);
            resolvedEmail = jwtTokenProvider.getEmail(token);
            resolvedCompanyId = jwtTokenProvider.getCompanyId(token);
            List<String> roles = jwtTokenProvider.getRoles(token);
            if (roles != null && !roles.isEmpty()) {
                resolvedRole = roles.get(0);
            } else if (!authentication.getAuthorities().isEmpty()) {
                resolvedRole = authentication.getAuthorities().iterator().next().getAuthority();
            } else {
                resolvedRole = "ROLE_CANDIDATE";
            }
            if (hasValidInternalToken) {
                List<SimpleGrantedAuthority> authorities = new ArrayList<>();
                authentication.getAuthorities().forEach(a -> authorities.add(new SimpleGrantedAuthority(a.getAuthority())));
                authorities.add(new SimpleGrantedAuthority("ROLE_INTERNAL_SERVICE"));
                authentication = new UsernamePasswordAuthenticationToken(authentication.getPrincipal(), authentication.getCredentials(), authorities);
            }
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } else if (hasValidInternalToken) {
            String headerUserId = request.getHeader("X-User-Id");
            resolvedUserId = StringUtils.hasText(headerUserId) ? headerUserId.trim() : null;
            String headerRole = request.getHeader("X-User-Role");
            if (StringUtils.hasText(headerRole)) {
                String upper = headerRole.trim().toUpperCase(Locale.ROOT);
                resolvedRole = upper.startsWith("ROLE_") ? upper : "ROLE_" + upper;
            } else {
                resolvedRole = "ROLE_INTERNAL_SERVICE";
            }
            String headerEmail = request.getHeader("X-User-Email");
            resolvedEmail = StringUtils.hasText(headerEmail) ? headerEmail.trim() : null;
            String headerCompanyId = request.getHeader("X-Company-Id");
            resolvedCompanyId = StringUtils.hasText(headerCompanyId) ? headerCompanyId.trim() : null;

            List<SimpleGrantedAuthority> authorities = new ArrayList<>();
            if (!"ROLE_INTERNAL_SERVICE".equals(resolvedRole)) {
                authorities.add(new SimpleGrantedAuthority(resolvedRole));
            }
            authorities.add(new SimpleGrantedAuthority("ROLE_INTERNAL_SERVICE"));
            String principalUserId = resolvedUserId != null ? resolvedUserId : "internal-service";
            var authentication = new UsernamePasswordAuthenticationToken(principalUserId, null, authorities);
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }

        final String finalUserId = StringUtils.hasText(resolvedUserId) ? resolvedUserId.trim() : null;
        final String finalRole = StringUtils.hasText(resolvedRole) ? resolvedRole.trim() : null;
        final String finalEmail = StringUtils.hasText(resolvedEmail) ? resolvedEmail.trim() : null;
        final String finalCompanyId = StringUtils.hasText(resolvedCompanyId) ? resolvedCompanyId.trim() : null;

        HttpServletRequest effectiveRequest = new HttpServletRequestWrapper(request) {
            @Override
            public String getHeader(String name) {
                if ("X-User-Id".equalsIgnoreCase(name)) return finalUserId;
                if ("X-User-Role".equalsIgnoreCase(name)) return finalRole;
                if ("X-User-Email".equalsIgnoreCase(name)) return finalEmail;
                if ("X-Company-Id".equalsIgnoreCase(name)) return finalCompanyId;
                return super.getHeader(name);
            }

            @Override
            public Enumeration<String> getHeaders(String name) {
                if ("X-User-Id".equalsIgnoreCase(name)) {
                    return finalUserId != null ? Collections.enumeration(List.of(finalUserId)) : Collections.emptyEnumeration();
                }
                if ("X-User-Role".equalsIgnoreCase(name)) {
                    return finalRole != null ? Collections.enumeration(List.of(finalRole)) : Collections.emptyEnumeration();
                }
                if ("X-User-Email".equalsIgnoreCase(name)) {
                    return finalEmail != null ? Collections.enumeration(List.of(finalEmail)) : Collections.emptyEnumeration();
                }
                if ("X-Company-Id".equalsIgnoreCase(name)) {
                    return finalCompanyId != null ? Collections.enumeration(List.of(finalCompanyId)) : Collections.emptyEnumeration();
                }
                return super.getHeaders(name);
            }

            @Override
            public Enumeration<String> getHeaderNames() {
                List<String> names = new ArrayList<>();
                for (String headerName : Collections.list(super.getHeaderNames())) {
                    if (!"X-User-Id".equalsIgnoreCase(headerName)
                            && !"X-User-Role".equalsIgnoreCase(headerName)
                            && !"X-User-Email".equalsIgnoreCase(headerName)
                            && !"X-Company-Id".equalsIgnoreCase(headerName)) {
                        names.add(headerName);
                    }
                }
                if (finalUserId != null) names.add("X-User-Id");
                if (finalRole != null) names.add("X-User-Role");
                if (finalEmail != null) names.add("X-User-Email");
                if (finalCompanyId != null) names.add("X-Company-Id");
                return Collections.enumeration(names);
            }
        };

        filterChain.doFilter(effectiveRequest, response);
    }

    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
