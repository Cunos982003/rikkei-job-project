package com.example.apigateway.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitFallbackTest {

    @Test
    void enforcesLocalFallbackLimitOnSensitiveAuthRoutesWhenRedisFailsAndFailOpenIsTrue() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenThrow(new RedisConnectionFailureException("Redis down"));

        AtomicLong nowMs = new AtomicLong(1_700_000_000_000L);
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return Instant.ofEpochMilli(nowMs.get());
            }
        };

        RateLimitFilter.IpRateLimitFilter filter =
                new RateLimitFilter.IpRateLimitFilter(redis, 60, true, 3, mutableClock);

        for (int i = 0; i < 3; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            req.setRemoteAddr("10.0.0.1");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertThat(res.getStatus()).isEqualTo(200);
        }

        // 4th attempt within the same 60s window (even during 30s Redis retry cooldown) must be blocked with 429
        MockHttpServletRequest blockedReq = new MockHttpServletRequest("POST", "/api/v1/auth/hr/login");
        blockedReq.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse blockedRes = new MockHttpServletResponse();
        filter.doFilter(blockedReq, blockedRes, new MockFilterChain());
        assertThat(blockedRes.getStatus()).isEqualTo(429);
        assertThat(blockedRes.getContentAsString()).contains("\"statusCode\":429");

        // Non-auth endpoint still fails open for the same IP
        MockHttpServletRequest publicReq = new MockHttpServletRequest("GET", "/api/v1/jobs");
        publicReq.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse publicRes = new MockHttpServletResponse();
        filter.doFilter(publicReq, publicRes, new MockFilterChain());
        assertThat(publicRes.getStatus()).isEqualTo(200);

        // Window resets after 60 seconds
        nowMs.addAndGet(61_000L);
        MockHttpServletRequest afterWindowReq = new MockHttpServletRequest("POST", "/api/v1/auth/sso");
        afterWindowReq.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse afterWindowRes = new MockHttpServletResponse();
        filter.doFilter(afterWindowReq, afterWindowRes, new MockFilterChain());
        assertThat(afterWindowRes.getStatus()).isEqualTo(200);
    }

    @Test
    void detectsAllSensitiveAuthPathAliases() {
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("POST", "/api/v1/auth/login"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("POST", "/api/v1/auth/hr/login"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("POST", "/api/v1/auth/sso"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("POST", "/api/v1/auth/change-password"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("POST", "/api/v1/auth/first-time-password"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("GET", "/api/v1/evaluate/token-abc"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("POST", "/api/v1/interviews/confirmation"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("POST", "/auth/login"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("POST", "/api/services/auth/api/v1/auth/login"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("POST", "/api/services/job/api/v1/auth/login"))).isTrue();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("GET", "/api/v1/jobs"))).isFalse();
        assertThat(RateLimitFilter.isSensitiveAuthRequest(new MockHttpServletRequest("GET", "/api/v1/candidates"))).isFalse();
    }

    @Test
    void returns503WhenFailOpenIsFalseAndRedisIsDown() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenThrow(new RedisConnectionFailureException("Redis down"));

        RateLimitFilter.IpRateLimitFilter filter = new RateLimitFilter.IpRateLimitFilter(redis, 60, false, 3, Clock.systemUTC());
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        req.setRemoteAddr("10.0.0.2");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, new MockFilterChain());

        assertThat(res.getStatus()).isEqualTo(503);
    }

    @Test
    void doesNotClearBlockedCountersWhenLocalAuthMapReachesCapacity() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenThrow(new RedisConnectionFailureException("Redis down"));

        Clock fixedClock = Clock.fixed(Instant.ofEpochMilli(1_700_000_000_000L), ZoneOffset.UTC);
        RateLimitFilter.IpRateLimitFilter filter = new RateLimitFilter.IpRateLimitFilter(
                redis, 60, 20, true, 1, 2, fixedClock, null, null);

        // Attacker IP consumes its 1 allowed attempt and gets blocked
        MockHttpServletRequest r1 = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        r1.setRemoteAddr("198.51.100.1");
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(r1, res1, new MockFilterChain());
        assertThat(res1.getStatus()).isEqualTo(200);

        // 2nd distinct IP fills map capacity (maxEntries=2)
        MockHttpServletRequest r2 = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        r2.setRemoteAddr("198.51.100.2");
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(r2, res2, new MockFilterChain());
        assertThat(res2.getStatus()).isEqualTo(200);

        // 3rd brand-new IP when map is full must be rejected fail-closed (429), NOT trigger clear()
        MockHttpServletRequest r3 = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        r3.setRemoteAddr("198.51.100.3");
        MockHttpServletResponse res3 = new MockHttpServletResponse();
        filter.doFilter(r3, res3, new MockFilterChain());
        assertThat(res3.getStatus()).isEqualTo(429);

        // Original attacker IP MUST remain throttled (429) — proving map was not cleared
        MockHttpServletRequest r1Again = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        r1Again.setRemoteAddr("198.51.100.1");
        MockHttpServletResponse res1Again = new MockHttpServletResponse();
        filter.doFilter(r1Again, res1Again, new MockFilterChain());
        assertThat(res1Again.getStatus()).isEqualTo(429);
    }
}
