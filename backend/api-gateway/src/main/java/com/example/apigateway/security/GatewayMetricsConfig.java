package com.example.apigateway.security;

import io.micrometer.common.KeyValue;
import io.micrometer.common.KeyValues;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.Enumeration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionCommands;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.http.server.observation.ServerRequestObservationConvention;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
public class GatewayMetricsConfig {

    private static final Logger log = LoggerFactory.getLogger(GatewayMetricsConfig.class);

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
    RateLimitFailOpenMonitor rateLimitFailOpenMonitor(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        return new RateLimitFailOpenMonitor(meterRegistryProvider.getIfAvailable(), Clock.systemUTC());
    }

    @Bean
    RedisFailOpenHealthProbe redisFailOpenHealthProbe(
            ObjectProvider<StringRedisTemplate> redisProvider,
            RateLimitFailOpenMonitor monitor,
            @Value("${app.gateway.rate-limit-fail-open:true}") boolean failOpenEnabled) {
        return new RedisFailOpenHealthProbe(redisProvider.getIfAvailable(), monitor, failOpenEnabled);
    }

    @Bean
    ServerRequestObservationConvention gatewayServerRequestObservationConvention() {
        return new GatewayServerRequestObservationConvention();
    }

    static final class RateLimitFailOpenMonitor {

        static final long WARN_LOG_THROTTLE_MS = 60_000L;

        private final AtomicInteger failOpenState = new AtomicInteger(0);
        private final AtomicLong lastWarnLogAtMs = new AtomicLong(-1L);
        private final AtomicLong nextRetryAtMs = new AtomicLong(0L);
        private final Clock clock;

        RateLimitFailOpenMonitor(MeterRegistry meterRegistry, Clock clock) {
            this.clock = clock != null ? clock : Clock.systemUTC();
            if (meterRegistry != null) {
                Gauge.builder("rate_limit_fail_open", failOpenState, AtomicInteger::get)
                        .description("1 when gateway rate limiter is in fail-open mode (Redis down), 0 when normal")
                        .register(meterRegistry);
            }
        }

        void activateFailOpen(long cooldownMs) {
            failOpenState.set(1);
            nextRetryAtMs.set(clock.millis() + Math.max(0L, cooldownMs));
        }

        void markFailOpen(boolean active) {
            failOpenState.set(active ? 1 : 0);
            if (!active) {
                nextRetryAtMs.set(0L);
            }
        }

        boolean isCooldownActive() {
            return clock.millis() < nextRetryAtMs.get();
        }

        int getFailOpenState() {
            return failOpenState.get();
        }

        boolean shouldLogWarn() {
            long now = clock.millis();
            while (true) {
                long last = lastWarnLogAtMs.get();
                if (last >= 0L && now - last < WARN_LOG_THROTTLE_MS) {
                    return false;
                }
                if (lastWarnLogAtMs.compareAndSet(last, now)) {
                    return true;
                }
            }
        }
    }

    static final class RedisFailOpenHealthProbe {

        private final StringRedisTemplate redis;
        private final RateLimitFailOpenMonitor monitor;
        private final boolean failOpenEnabled;

        RedisFailOpenHealthProbe(
                StringRedisTemplate redis,
                RateLimitFailOpenMonitor monitor,
                boolean failOpenEnabled) {
            this.redis = redis;
            this.monitor = monitor;
            this.failOpenEnabled = failOpenEnabled;
        }

        @Scheduled(fixedDelay = 10_000L)
        void probe() {
            if (!failOpenEnabled || redis == null || redis.getConnectionFactory() == null) {
                return;
            }
            try {
                redis.execute((RedisCallback<String>) RedisConnectionCommands::ping);
                monitor.markFailOpen(false);
            } catch (RuntimeException ex) {
                monitor.markFailOpen(true);
                if (monitor.shouldLogWarn()) {
                    log.warn("Gateway rate-limit Redis unavailable; fail-open mode active: {}", ex.getMessage());
                }
            }
        }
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
