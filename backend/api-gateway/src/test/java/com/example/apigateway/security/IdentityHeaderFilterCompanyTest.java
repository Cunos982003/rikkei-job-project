package com.example.apigateway.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class IdentityHeaderFilterCompanyTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void identityHeaderFilter_stripsSpoofedCompanyIdAndUsesJwtCompanyId() throws Exception {
        GatewayPrincipal principal = new GatewayPrincipal("hr-user-1", "ROLE_HR", "comp-real-123");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        principal, null, List.of(new SimpleGrantedAuthority("ROLE_HR"))));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/candidates/123/contact");
        req.addHeader("X-Company-Id", "comp-spoofed-999");
        req.addHeader("X-User-Id", "attacker-user");
        MockHttpServletResponse res = new MockHttpServletResponse();

        AtomicReference<HttpServletRequest> forwardedRef = new AtomicReference<>();
        FilterChain chain = (request, response) -> forwardedRef.set((HttpServletRequest) request);

        new IdentityHeaderFilter().doFilter(req, res, chain);

        HttpServletRequest forwarded = forwardedRef.get();
        assertThat(forwarded.getHeader("X-User-Id")).isEqualTo("hr-user-1");
        assertThat(forwarded.getHeader("X-Company-Id")).isEqualTo("comp-real-123");
        assertThat(Collections.list(forwarded.getHeaders("X-Company-Id"))).containsExactly("comp-real-123");
    }

    @Test
    void identityHeaderFilter_stripsSpoofedCompanyIdWhenJwtHasNoCompany() throws Exception {
        GatewayPrincipal principal = new GatewayPrincipal("cand-1", "ROLE_CANDIDATE");
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        principal, null, List.of(new SimpleGrantedAuthority("ROLE_CANDIDATE"))));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/candidates");
        req.addHeader("X-Company-Id", "comp-spoofed-999");
        MockHttpServletResponse res = new MockHttpServletResponse();

        AtomicReference<HttpServletRequest> forwardedRef = new AtomicReference<>();
        FilterChain chain = (request, response) -> forwardedRef.set((HttpServletRequest) request);

        new IdentityHeaderFilter().doFilter(req, res, chain);

        HttpServletRequest forwarded = forwardedRef.get();
        assertThat(forwarded.getHeader("X-Company-Id")).isNull();
        assertThat(Collections.list(forwarded.getHeaderNames())).doesNotContain("X-Company-Id");
    }
}
