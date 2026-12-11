package com.example.apigateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class JwtRevocationAndMaintenanceTest {
    private static final String SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @SuppressWarnings("unchecked")
    @Test
    void jwtFilter_rejectsLockedUserFromRedis() throws Exception {
        String userId = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .subject(userId)
                .claim("userId", userId)
                .claim("role", "CANDIDATE")
                .issuedAt(Date.from(Instant.now().minusSeconds(60)))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(JwtAuthenticationFilter.REVOKED_USER_KEY_PREFIX + userId)).thenReturn("1");

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(SECRET, redis);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/jobs");
        req.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilterInternal(req, res, chain);

        assertEquals(401, res.getStatus());
        verify(chain, never()).doFilter(req, res);
    }

    @SuppressWarnings("unchecked")
    @Test
    void maintenanceFilter_blocksCandidateWith503ButAllowsAdmin() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(MaintenanceModeFilter.MAINTENANCE_KEY)).thenReturn("true");

        MaintenanceModeFilter filter = new MaintenanceModeFilter(redis);

        // Candidate blocked with 503
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("u1", null, List.of(new SimpleGrantedAuthority("ROLE_CANDIDATE"))));
        MockHttpServletRequest candReq = new MockHttpServletRequest("GET", "/api/v1/jobs");
        MockHttpServletResponse candRes = new MockHttpServletResponse();
        FilterChain candChain = mock(FilterChain.class);
        filter.doFilterInternal(candReq, candRes, candChain);
        assertEquals(503, candRes.getStatus());
        verify(candChain, never()).doFilter(candReq, candRes);

        // Admin allowed
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin1", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        MockHttpServletRequest adminReq = new MockHttpServletRequest("GET", "/api/v1/jobs");
        MockHttpServletResponse adminRes = new MockHttpServletResponse();
        FilterChain adminChain = mock(FilterChain.class);
        filter.doFilterInternal(adminReq, adminRes, adminChain);
        assertEquals(200, adminRes.getStatus());
        verify(adminChain).doFilter(adminReq, adminRes);
    }
}
