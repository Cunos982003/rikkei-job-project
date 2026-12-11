package com.example.apigateway.security;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.server.webmvc.common.MvcUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        request.setAttribute(MvcUtils.GATEWAY_ROUTE_ID_ATTR, "recruitment-board");

        assertEquals("recruitment-board",
                GatewayMetricsConfig.GatewayServerRequestObservationConvention.resolveRouteId(request));

        MockHttpServletRequest actuatorRequest = new MockHttpServletRequest("GET", "/actuator/prometheus");
        assertEquals("actuator",
                GatewayMetricsConfig.GatewayServerRequestObservationConvention.resolveRouteId(actuatorRequest));
    }
}
