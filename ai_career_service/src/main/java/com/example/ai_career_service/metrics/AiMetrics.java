package com.example.ai_career_service.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Deque;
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
    private static final List<String> CONVERSATION_TYPES = List.of("buddy", "interview_practice");
    private static final List<String> SSE_OUTCOMES = List.of("completed", "aborted");
    private static final List<String> USAGE_UNITS = List.of("requests", "tokens_in", "tokens_out");
    private static final ZoneId DEFAULT_USAGE_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final int MAX_RETAINED_USAGE_DATES = 7;

    private final MeterRegistry meterRegistry;
    private final Deque<String> registeredUsageDates = new ArrayDeque<>();

    public AiMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        for (String provider : ORDERED_PROVIDERS) {
            timerFor(provider);
            errorCounterFor(provider, "error");
            errorCounterFor(provider, "timeout");
            fallbackCounterFor(provider);
        }
        for (String type : CONVERSATION_TYPES) {
            conversationCounterFor(type);
            for (String outcome : SSE_OUTCOMES) {
                sseStreamCounterFor(outcome, type);
            }
        }
        String today = LocalDate.now(DEFAULT_USAGE_ZONE).toString();
        for (String unit : USAGE_UNITS) {
            usageCounterFor(today, unit);
        }
        quotaExceededCounter();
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

    public long getTotalFallbacks() {
        if (meterRegistry == null) {
            return 0L;
        }
        return meterRegistry.find("ai.fallback").counters().stream()
                .mapToLong(counter -> (long) counter.count())
                .sum();
    }

    public void recordConversation(String type) {
        if (meterRegistry == null) {
            return;
        }
        String normalizedType = "interview_practice".equalsIgnoreCase(type) ? "interview_practice" : "buddy";
        conversationCounterFor(normalizedType).increment();
    }

    public void recordSseStream(String outcome) {
        recordSseStream(outcome, "buddy");
    }

    public void recordSseStream(String outcome, String mode) {
        if (meterRegistry == null) {
            return;
        }
        String normalizedOutcome = "aborted".equalsIgnoreCase(outcome) ? "aborted" : "completed";
        String normalizedMode = "interview_practice".equalsIgnoreCase(mode) ? "interview_practice" : "buddy";
        sseStreamCounterFor(normalizedOutcome, normalizedMode).increment();
    }

    public void recordUsage(LocalDate date, int tokensIn, int tokensOut) {
        if (meterRegistry == null) {
            return;
        }
        String day = (date != null ? date : LocalDate.now(DEFAULT_USAGE_ZONE)).toString();
        usageCounterFor(day, "requests").increment();
        if (tokensIn > 0) {
            usageCounterFor(day, "tokens_in").increment(tokensIn);
        }
        if (tokensOut > 0) {
            usageCounterFor(day, "tokens_out").increment(tokensOut);
        }
    }

    public void recordQuotaExceeded() {
        if (meterRegistry == null) {
            return;
        }
        quotaExceededCounter().increment();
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

    private Counter conversationCounterFor(String type) {
        return Counter.builder("ai.conversation")
                .description("Total AI conversations created by type")
                .tag("type", type)
                .register(meterRegistry);
    }

    private Counter sseStreamCounterFor(String outcome, String mode) {
        return Counter.builder("ai.sse.stream")
                .description("Total AI SSE streams by completion outcome and conversation mode")
                .tag("outcome", outcome)
                .tag("mode", mode)
                .register(meterRegistry);
    }

    private Counter usageCounterFor(String date, String unit) {
        synchronized (registeredUsageDates) {
            if (!registeredUsageDates.contains(date)) {
                registeredUsageDates.addLast(date);
                while (registeredUsageDates.size() > MAX_RETAINED_USAGE_DATES) {
                    String evictedDate = registeredUsageDates.removeFirst();
                    for (String u : USAGE_UNITS) {
                        Counter old = meterRegistry.find("ai.usage").tag("date", evictedDate).tag("unit", u).counter();
                        if (old != null) {
                            meterRegistry.remove(old);
                        }
                    }
                }
            }
        }
        return Counter.builder("ai.usage")
                .description("Daily AI usage by unit (requests, tokens_in, tokens_out) without userId")
                .tag("date", date)
                .tag("unit", unit)
                .register(meterRegistry);
    }

    private Counter quotaExceededCounter() {
        return Counter.builder("ai.quota.exceeded")
                .description("Total HTTP 429 responses due to exceeded AI daily quota")
                .register(meterRegistry);
    }
}
