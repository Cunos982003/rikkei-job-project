package com.example.apigateway.security;

import io.micrometer.common.KeyValue;
import io.micrometer.common.KeyValues;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Enumeration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.http.server.observation.ServerRequestObservationConvention;

@Configuration
public class GatewayMetricsConfig {

    static void recordRateLimited(MeterRegistry meterRegistry, String limiter) {
        if (meterRegistry == null) {
            return;
        }
        Counter.builder("gateway_rate_limited_total")
                .description("Total number of requests rejected with HTTP 429 by API Gateway rate limiting")
                .tag("limiter", limiter)
                .register(meterRegistry)
                .increment();
    }

    static void recordAuthFailure(MeterRegistry meterRegistry, String type) {
        if (meterRegistry == null) {
            return;
        }
        Counter.builder("gateway_auth_failures_total")
                .description("Total number of authentication and authorization failures at API Gateway")
                .tag("type", type)
                .register(meterRegistry)
                .increment();
    }

    @Bean
    ServerRequestObservationConvention gatewayServerRequestObservationConvention() {
        return new GatewayServerRequestObservationConvention();
    }

    static final class GatewayServerRequestObservationConvention extends DefaultServerRequestObservationConvention {

        static final String GATEWAY_ROUTE_ID_ATTR = "org.springframework.cloud.gateway.server.webmvc.MvcUtils.routeId";
        private static final String LEGACY_ROUTE_ID_ATTR = "org.springframework.cloud.gateway.server.webmvc.routeId";

        @Override
        public KeyValues getLowCardinalityKeyValues(ServerRequestObservationContext context) {
            KeyValues base = super.getLowCardinalityKeyValues(context);
            String routeId = resolveRouteId(context.getCarrier());
            return base.and(KeyValue.of("route", routeId));
        }

        static String resolveRouteId(HttpServletRequest request) {
            if (request == null) {
                return "unknown";
            }
            Object routeAttr = request.getAttribute(GATEWAY_ROUTE_ID_ATTR);
            if (routeAttr == null) {
                routeAttr = request.getAttribute(LEGACY_ROUTE_ID_ATTR);
            }
            if (routeAttr == null) {
                Enumeration<String> attrNames = request.getAttributeNames();
                while (attrNames != null && attrNames.hasMoreElements()) {
                    String name = attrNames.nextElement();
                    if (name != null && (name.endsWith(".routeId") || name.endsWith("GATEWAY_ROUTE_ID"))) {
                        routeAttr = request.getAttribute(name);
                        if (routeAttr != null) {
                            break;
                        }
                    }
                }
            }
            if (routeAttr != null) {
                String routeId = routeAttr.toString().trim();
                if (!routeId.isEmpty()) {
                    return routeId;
                }
            }
            String uri = request.getRequestURI();
            if (uri != null && uri.startsWith("/actuator")) {
                return "actuator";
            }
            return "unmatched";
        }
    }
}
