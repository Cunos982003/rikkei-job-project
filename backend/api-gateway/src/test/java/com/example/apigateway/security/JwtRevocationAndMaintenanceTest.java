package com.example.apigateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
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
        when(ops.multiGet(List.of(
                JwtAuthenticationFilter.REVOKED_USER_KEY_PREFIX + userId,
                JwtAuthenticationFilter.REVOKED_BEFORE_KEY_PREFIX + userId)))
                .thenReturn(Arrays.asList("1", null));

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(SECRET, redis);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/jobs");
        req.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilterInternal(req, res, chain);

        assertEquals(401, res.getStatus());
        assertThat(res.getContentType()).contains("application/json").contains("UTF-8");
        assertThat(res.getContentAsString()).contains("Z\"}");
        verify(chain, never()).doFilter(req, res);
    }

    @Test
    void jwtFilter_acceptsRolesAsCollectionWithoutRequiredTypeException() throws Exception {
        String userId = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .subject(userId)
                .claim("userId", userId)
                .claim("roles", List.of("HR"))
                .issuedAt(Date.from(Instant.now().minusSeconds(10)))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(SECRET, null);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/jobs");
        req.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilterInternal(req, res, chain);

        assertEquals(200, res.getStatus());
        verify(chain).doFilter(req, res);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_HR");
    }

    @SuppressWarnings("unchecked")
    @Test
    void jwtFilter_rejectsRevokedBeforeAndMalformedValueDoesNotDisableOtherUsers() throws Exception {
        String badUserId = UUID.randomUUID().toString();
        String revokedUserId = UUID.randomUUID().toString();
        long nowSec = Instant.now().getEpochSecond();

        String badUserToken = Jwts.builder()
                .subject(badUserId)
                .claim("userId", badUserId)
                .claim("role", "CANDIDATE")
                .issuedAt(Date.from(Instant.ofEpochSecond(nowSec - 30)))
                .expiration(Date.from(Instant.ofEpochSecond(nowSec + 3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        String revokedToken = Jwts.builder()
                .subject(revokedUserId)
                .claim("userId", revokedUserId)
                .claim("role", "HR")
                .issuedAt(Date.from(Instant.ofEpochSecond(nowSec - 30)))
                .expiration(Date.from(Instant.ofEpochSecond(nowSec + 3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.multiGet(List.of(
                JwtAuthenticationFilter.REVOKED_USER_KEY_PREFIX + badUserId,
                JwtAuthenticationFilter.REVOKED_BEFORE_KEY_PREFIX + badUserId)))
                .thenReturn(Arrays.asList(null, "not-a-number"));
        when(ops.multiGet(List.of(
                JwtAuthenticationFilter.REVOKED_USER_KEY_PREFIX + revokedUserId,
                JwtAuthenticationFilter.REVOKED_BEFORE_KEY_PREFIX + revokedUserId)))
                .thenReturn(Arrays.asList(null, String.valueOf(nowSec)));

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(SECRET, redis);

        // Malformed revoked-before should not crash or trigger global 30s skip cooldown
        MockHttpServletRequest req1 = new MockHttpServletRequest("GET", "/api/v1/jobs");
        req1.addHeader("Authorization", "Bearer " + badUserToken);
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        FilterChain chain1 = mock(FilterChain.class);
        filter.doFilterInternal(req1, res1, chain1);
        assertEquals(200, res1.getStatus());
        verify(chain1).doFilter(req1, res1);

        // Next user with valid revoked-before MUST still be rejected with 401
        SecurityContextHolder.clearContext();
        MockHttpServletRequest req2 = new MockHttpServletRequest("GET", "/api/v1/jobs");
        req2.addHeader("Authorization", "Bearer " + revokedToken);
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        FilterChain chain2 = mock(FilterChain.class);
        filter.doFilterInternal(req2, res2, chain2);
        assertEquals(401, res2.getStatus());
        verify(chain2, never()).doFilter(req2, res2);
    }

    @Test
    void jwtFilter_blocksBusinessApisWith403WhenMustChangePasswordTrueAndAllowsAllowlist() throws Exception {
        String userId = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .subject(userId)
                .claim("userId", userId)
                .claim("role", "HR")
                .claim("mustChangePassword", true)
                .issuedAt(Date.from(Instant.now().minusSeconds(10)))
                .expiration(Date.from(Instant.now().plusSeconds(3600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(SECRET, null);

        // Business API must be blocked with 403
        MockHttpServletRequest blockedReq = new MockHttpServletRequest("GET", "/api/v1/jobs/me");
        blockedReq.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        FilterChain blockedChain = mock(FilterChain.class);
        filter.doFilterInternal(blockedReq, blockedRes, blockedChain);
        assertEquals(403, blockedRes.getStatus());
        verify(blockedChain, never()).doFilter(blockedReq, blockedRes);

        // Allowed endpoints must pass through
        for (String[] pair : new String[][] {
                {"GET", "/api/v1/auth/me"},
                {"POST", "/api/v1/auth/first-time-password"},
                {"POST", "/api/v1/auth/change-password"},
                {"DELETE", "/api/v1/monitoring/session"}
        }) {
            SecurityContextHolder.clearContext();
            MockHttpServletRequest okReq = new MockHttpServletRequest(pair[0], pair[1]);
            okReq.addHeader("Authorization", "Bearer " + token);
            MockHttpServletResponse okRes = new MockHttpServletResponse();
            FilterChain okChain = mock(FilterChain.class);
            filter.doFilterInternal(okReq, okRes, okChain);
            assertEquals(200, okRes.getStatus(), "Expected allowed for " + pair[0] + " " + pair[1]);
            verify(okChain).doFilter(okReq, okRes);
        }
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
