package com.example.apigateway.security;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

final class IdentityHeaderFilter extends OncePerRequestFilter {
    private static final String USER_HEADER = "X-User-Id";
    private static final String ROLE_HEADER = "X-User-Role";
    private static final String COMPANY_HEADER = "X-Company-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String userId = null;
        String userRole = null;
        String companyId = null;
        if (authentication != null && authentication.isAuthenticated()) {
            userId = authentication.getName();
            if (authentication.getPrincipal() instanceof GatewayPrincipal gp) {
                userRole = gp.role();
                companyId = gp.companyId();
            } else {
                userRole = authentication.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .map(a -> a.startsWith("ROLE_") ? a.substring(5) : a)
                        .findFirst().orElse(null);
            }
        }

        final String finalUserId = userId;
        final String finalUserRole = userRole;
        final String finalCompanyId = (companyId != null && !companyId.isBlank()) ? companyId.trim() : null;
        final String SERVICE_KEY_HEADER = "X-Service-Key";
        final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";

        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override
            public String getHeader(String name) {
                if (USER_HEADER.equalsIgnoreCase(name)) {
                    return finalUserId;
                }
                if (ROLE_HEADER.equalsIgnoreCase(name)) {
                    return finalUserRole;
                }
                if (COMPANY_HEADER.equalsIgnoreCase(name)) {
                    return finalCompanyId;
                }
                if (SERVICE_KEY_HEADER.equalsIgnoreCase(name) || INTERNAL_TOKEN_HEADER.equalsIgnoreCase(name)) {
                    return null;
                }
                return super.getHeader(name);
            }

            @Override
            public Enumeration<String> getHeaders(String name) {
                if (USER_HEADER.equalsIgnoreCase(name)) {
                    return Collections.enumeration(finalUserId == null ? List.of() : List.of(finalUserId));
                }
                if (ROLE_HEADER.equalsIgnoreCase(name)) {
                    return Collections.enumeration(finalUserRole == null ? List.of() : List.of(finalUserRole));
                }
                if (COMPANY_HEADER.equalsIgnoreCase(name)) {
                    return Collections.enumeration(finalCompanyId == null ? List.of() : List.of(finalCompanyId));
                }
                if (SERVICE_KEY_HEADER.equalsIgnoreCase(name) || INTERNAL_TOKEN_HEADER.equalsIgnoreCase(name)) {
                    return Collections.emptyEnumeration();
                }
                return super.getHeaders(name);
            }

            @Override
            public Enumeration<String> getHeaderNames() {
                List<String> names = new ArrayList<>(Collections.list(super.getHeaderNames()));
                names.removeIf(h -> USER_HEADER.equalsIgnoreCase(h)
                        || ROLE_HEADER.equalsIgnoreCase(h)
                        || COMPANY_HEADER.equalsIgnoreCase(h)
                        || SERVICE_KEY_HEADER.equalsIgnoreCase(h)
                        || INTERNAL_TOKEN_HEADER.equalsIgnoreCase(h));
                if (finalUserId != null) {
                    names.add(USER_HEADER);
                }
                if (finalUserRole != null) {
                    names.add(ROLE_HEADER);
                }
                if (finalCompanyId != null) {
                    names.add(COMPANY_HEADER);
                }
                return Collections.enumeration(names);
            }
        }, response);
    }
}
