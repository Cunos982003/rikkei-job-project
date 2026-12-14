package com.example.apigateway.security;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GatewayMetricsTest {

    @Test
    @SuppressWarnings("unchecked")
    void rateLimit429_incrementsGatewayRateLimitedTotal() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class), anyList(), anyString())).thenReturn(0L);

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        RateLimitFilter.IpRateLimitFilter filter =
                new RateLimitFilter.IpRateLimitFilter(redis, 5, true, 5, registry);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/jobs");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(429, response.getStatus());
        assertEquals(1.0, registry.get("gateway_rate_limited_total").tag("limiter", "ip").counter().count());
    }

    @Test
    void invalidJwt_incrementsGatewayAuthFailuresTotal401() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(
                "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
                null,
                registry);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/profiles/me");
        request.addHeader("Authorization", "Bearer invalid.jwt.token");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
        assertEquals(1.0, registry.get("gateway_auth_failures_total").tag("type", "401").counter().count());
    }

    @Test
    void resolveRouteId_usesMatchedGatewayRouteIdNotParameterizedPath() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/jobs/123e4567/board");
        request.setAttribute(GatewayMetricsConfig.GatewayServerRequestObservationConvention.GATEWAY_ROUTE_ID_ATTR,
                "recruitment-board");

        assertEquals("recruitment-board",
                GatewayMetricsConfig.GatewayServerRequestObservationConvention.resolveRouteId(request));

        MockHttpServletRequest actuatorRequest = new MockHttpServletRequest("GET", "/actuator/prometheus");
        assertEquals("actuator",
                GatewayMetricsConfig.GatewayServerRequestObservationConvention.resolveRouteId(actuatorRequest));
    }

    @Test
    @SuppressWarnings("unchecked")
    void redisFailOpen_updatesGaugeAndThrottlesWarnLogsToOnePerMinute() throws Exception {
        AtomicLong currentMillis = new AtomicLong(1_000_000L);
        Clock mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("UTC");
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return Instant.ofEpochMilli(currentMillis.get());
            }
        };

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        GatewayMetricsConfig.RateLimitFailOpenMonitor monitor =
                new GatewayMetricsConfig.RateLimitFailOpenMonitor(registry, mutableClock);

        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class), anyList(), anyString()))
                .thenThrow(new QueryTimeoutException("Redis down"));

        Logger rateLimitLogger = (Logger) LoggerFactory.getLogger(RateLimitFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        rateLimitLogger.addAppender(appender);

        try {
            RateLimitFilter.IpRateLimitFilter filter = new RateLimitFilter.IpRateLimitFilter(
                    redis, 5, true, 5, mutableClock, registry, monitor);

            assertEquals(0.0, registry.get("rate_limit_fail_open").gauge().value());

            // 1st failure at t=0 -> gauge=1, 1 WARN emitted
            MockHttpServletRequest req1 = new MockHttpServletRequest("GET", "/api/v1/jobs");
            req1.setRemoteAddr("10.0.0.1");
            filter.doFilter(req1, new MockHttpServletResponse(), new MockFilterChain());
            assertEquals(1.0, registry.get("rate_limit_fail_open").gauge().value());

            // Advance past 30s cooldown (but < 60s warn throttle) -> another Redis failure, WARN throttled
            currentMillis.addAndGet(35_000L);
            MockHttpServletRequest req2 = new MockHttpServletRequest("GET", "/api/v1/jobs");
            req2.setRemoteAddr("10.0.0.2");
            filter.doFilter(req2, new MockHttpServletResponse(), new MockFilterChain());

            long warnCountWithinMinute = appender.list.stream()
                    .filter(e -> e.getLevel() == Level.WARN)
                    .count();
            assertEquals(1L, warnCountWithinMinute);

            // Advance past 60s warn throttle -> next failure emits 2nd WARN
            currentMillis.addAndGet(35_000L);
            MockHttpServletRequest req3 = new MockHttpServletRequest("GET", "/api/v1/jobs");
            req3.setRemoteAddr("10.0.0.3");
            filter.doFilter(req3, new MockHttpServletResponse(), new MockFilterChain());

            long warnCountAfterMinute = appender.list.stream()
                    .filter(e -> e.getLevel() == Level.WARN)
                    .count();
            assertEquals(2L, warnCountAfterMinute);

            // Redis recovers -> gauge returns to 0
            currentMillis.addAndGet(35_000L);
            when(redis.execute(any(RedisScript.class), anyList(), anyString())).thenReturn(1L);
            MockHttpServletRequest req4 = new MockHttpServletRequest("GET", "/api/v1/jobs");
            req4.setRemoteAddr("10.0.0.4");
            filter.doFilter(req4, new MockHttpServletResponse(), new MockFilterChain());
            assertEquals(0.0, registry.get("rate_limit_fail_open").gauge().value());
        } finally {
            rateLimitLogger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void healthProbe_flipsFailOpenGaugeOnRedisStopAndRestart() {
        AtomicLong currentMillis = new AtomicLong(2_000_000L);
        Clock mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneId.of("UTC");
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return Instant.ofEpochMilli(currentMillis.get());
            }
        };

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        GatewayMetricsConfig.RateLimitFailOpenMonitor monitor =
                new GatewayMetricsConfig.RateLimitFailOpenMonitor(registry, mutableClock);

        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.getConnectionFactory()).thenReturn(mock(RedisConnectionFactory.class));
        GatewayMetricsConfig.RedisFailOpenHealthProbe probe =
                new GatewayMetricsConfig.RedisFailOpenHealthProbe(redis, monitor, true);

        // Redis down
        when(redis.execute(any(RedisCallback.class))).thenThrow(new QueryTimeoutException("Connection refused"));
        probe.probe();
        assertEquals(1.0, registry.get("rate_limit_fail_open").gauge().value());
        assertFalse(monitor.shouldLogWarn()); // already logged in probe()

        // Redis back up
        when(redis.execute(any(RedisCallback.class))).thenReturn("PONG");
        probe.probe();
        assertEquals(0.0, registry.get("rate_limit_fail_open").gauge().value());

        // Throttle expires after 60s
        currentMillis.addAndGet(60_000L);
        assertTrue(monitor.shouldLogWarn());
    }
}
