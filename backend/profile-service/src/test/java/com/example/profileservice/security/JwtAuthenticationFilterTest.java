package com.example.profileservice.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

class JwtAuthenticationFilterTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void internalTokenWithoutUserIdDoesNotInjectNonUuidXUserIdHeader() throws Exception {
        JwtTokenProvider jwtTokenProvider = mock(JwtTokenProvider.class);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtTokenProvider);
        ReflectionTestUtils.setField(filter, "internalServiceToken", "secret-internal-token");

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/profiles/00000000-0000-0000-0000-000000000001/internships");
        request.addHeader("X-Internal-Service-Token", "secret-internal-token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<HttpServletRequest> forwarded = new AtomicReference<>();
        FilterChain chain = (req, res) -> forwarded.set((HttpServletRequest) req);

        filter.doFilter(request, response, chain);

        HttpServletRequest effectiveRequest = forwarded.get();
        assertThat(effectiveRequest).isNotNull();
        assertThat(effectiveRequest.getHeader("X-User-Id")).isNull();
        assertThat(effectiveRequest.getHeader("X-User-Role")).isEqualTo("ROLE_INTERNAL_SERVICE");

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getName()).isEqualTo("internal-service");
        assertThat(auth.getAuthorities())
                .extracting(a -> a.getAuthority())
                .containsExactly("ROLE_INTERNAL_SERVICE");
    }

    @Test
    void internalTokenWithUserIdPreservesProvidedUuidHeader() throws Exception {
        JwtTokenProvider jwtTokenProvider = mock(JwtTokenProvider.class);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtTokenProvider);
        ReflectionTestUtils.setField(filter, "internalServiceToken", "secret-internal-token");

        String callerId = "11111111-1111-4111-8111-111111111111";
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/profiles/00000000-0000-0000-0000-000000000001/internships");
        request.addHeader("X-Internal-Service-Token", "secret-internal-token");
        request.addHeader("X-User-Id", callerId);
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<HttpServletRequest> forwarded = new AtomicReference<>();
        FilterChain chain = (req, res) -> forwarded.set((HttpServletRequest) req);

        filter.doFilter(request, response, chain);

        assertThat(forwarded.get().getHeader("X-User-Id")).isEqualTo(callerId);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo(callerId);
    }
}
