package com.example.ai_career_service.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Component;

/**
 * Prometheus/Micrometer metrics for AI provider latency, errors/timeouts, and fallbacks.
 */
@Component
public class AiMetrics {

    public static final Set<String> SUPPORTED_PROVIDERS = Set.of("openai", "gemini", "claude", "mock");
    private static final List<String> ORDERED_PROVIDERS = List.of("openai", "gemini", "claude", "mock");

    private final MeterRegistry meterRegistry;

    public AiMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        for (String provider : ORDERED_PROVIDERS) {
            timerFor(provider);
            errorCounterFor(provider, "error");
            errorCounterFor(provider, "timeout");
            fallbackCounterFor(provider);
        }
    }

    public void recordRequestDuration(String provider, long durationNanos) {
        if (meterRegistry == null) {
            return;
        }
        timerFor(normalizeProvider(provider)).record(Math.max(0L, durationNanos), TimeUnit.NANOSECONDS);
    }

    public void recordError(String provider, Throwable error) {
        if (meterRegistry == null) {
            return;
        }
        String normalizedProvider = normalizeProvider(provider);
        String errorType = classifyErrorType(error);
        errorCounterFor(normalizedProvider, errorType).increment();
    }

    public void recordFallback(String provider) {
        if (meterRegistry == null) {
            return;
        }
        fallbackCounterFor(normalizeProvider(provider)).increment();
    }

    public static String normalizeProvider(String provider) {
        if (provider == null) {
            return "mock";
        }
        String normalized = provider.trim().toLowerCase(Locale.ROOT);
        return SUPPORTED_PROVIDERS.contains(normalized) ? normalized : "mock";
    }

    public static String classifyErrorType(Throwable error) {
        Throwable cursor = error;
        int depth = 0;
        while (cursor != null && depth < 16) {
            if (cursor instanceof TimeoutException
                    || cursor instanceof HttpTimeoutException
                    || cursor instanceof SocketTimeoutException) {
                return "timeout";
            }
            String message = cursor.getMessage();
            if (message != null) {
                String lower = message.toLowerCase(Locale.ROOT);
                if (lower.contains("timeout") || lower.contains("timed out")) {
                    return "timeout";
                }
            }
            cursor = cursor.getCause();
            depth++;
        }
        return "error";
    }

    private Timer timerFor(String provider) {
        return Timer.builder("ai.request")
                .description("AI provider request duration in seconds")
                .tag("provider", provider)
                .publishPercentileHistogram(true)
                .serviceLevelObjectives(
                        Duration.ofMillis(100),
                        Duration.ofMillis(250),
                        Duration.ofMillis(500),
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(2),
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(10),
                        Duration.ofSeconds(30))
                .register(meterRegistry);
    }

    private Counter errorCounterFor(String provider, String type) {
        return Counter.builder("ai.request.errors")
                .description("Total AI provider request errors and timeouts")
                .tag("provider", provider)
                .tag("type", type)
                .register(meterRegistry);
    }

    private Counter fallbackCounterFor(String provider) {
        return Counter.builder("ai.fallback")
                .description("Total AI requests that fell back to internal data")
                .tag("provider", provider)
                .register(meterRegistry);
    }
}
