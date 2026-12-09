package com.example.ai_career_service.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.LocalDate;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;

class AiMetricsTest {

    @Test
    void preRegistersAllSupportedProvidersWithHistogramBuckets() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        new AiMetrics(registry);

        for (String provider : AiMetrics.SUPPORTED_PROVIDERS) {
            Timer timer = registry.find("ai.request").tag("provider", provider).timer();
            assertThat(timer).isNotNull();

            Counter errorCounter = registry.find("ai.request.errors")
                    .tag("provider", provider)
                    .tag("type", "error")
                    .counter();
            Counter timeoutCounter = registry.find("ai.request.errors")
                    .tag("provider", provider)
                    .tag("type", "timeout")
                    .counter();
            Counter fallbackCounter = registry.find("ai.fallback")
                    .tag("provider", provider)
                    .counter();

            assertThat(errorCounter).isNotNull();
            assertThat(timeoutCounter).isNotNull();
            assertThat(fallbackCounter).isNotNull();
        }
    }

    @Test
    void recordsLatencyErrorsTimeoutsAndFallbacksPerProvider() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AiMetrics metrics = new AiMetrics(registry);

        metrics.recordRequestDuration("OpenAI", TimeUnit.MILLISECONDS.toNanos(250));
        metrics.recordError("openai", new IllegalStateException("HTTP 502"));
        metrics.recordError("gemini", new RuntimeException("wrapped", new HttpTimeoutException("request timed out")));
        metrics.recordError("claude", new SocketTimeoutException("read timed out"));
        metrics.recordError("mock", new TimeoutException("deadline exceeded"));
        metrics.recordFallback("gemini");
        metrics.recordFallback("gemini");

        Timer openAiTimer = registry.find("ai.request").tag("provider", "openai").timer();
        assertThat(openAiTimer).isNotNull();
        assertThat(openAiTimer.count()).isEqualTo(1L);
        assertThat(openAiTimer.takeSnapshot().histogramCounts()).isNotEmpty();

        assertThat(registry.find("ai.request.errors").tag("provider", "openai").tag("type", "error").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.find("ai.request.errors").tag("provider", "gemini").tag("type", "timeout").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.find("ai.request.errors").tag("provider", "claude").tag("type", "timeout").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.find("ai.request.errors").tag("provider", "mock").tag("type", "timeout").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.find("ai.fallback").tag("provider", "gemini").counter().count())
                .isEqualTo(2.0);
    }

    @Test
    void normalizesUnknownProviderToMock() {
        assertThat(AiMetrics.normalizeProvider(null)).isEqualTo("mock");
        assertThat(AiMetrics.normalizeProvider("unknown-llm")).isEqualTo("mock");
        assertThat(AiMetrics.normalizeProvider("  CLAUDE ")).isEqualTo("claude");
    }

    @Test
    void recordsConversationTypesAndSseOutcomes() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AiMetrics metrics = new AiMetrics(registry);

        assertThat(registry.find("ai.conversation").tag("type", "buddy").counter()).isNotNull();
        assertThat(registry.find("ai.conversation").tag("type", "interview_practice").counter()).isNotNull();
        assertThat(registry.find("ai.sse.stream").tag("outcome", "completed").tag("mode", "buddy").counter()).isNotNull();
        assertThat(registry.find("ai.sse.stream").tag("outcome", "aborted").tag("mode", "interview_practice").counter()).isNotNull();

        metrics.recordConversation("buddy");
        metrics.recordConversation("interview_practice");
        metrics.recordConversation("interview_practice");
        metrics.recordSseStream("completed", "buddy");
        metrics.recordSseStream("completed", "interview_practice");
        metrics.recordSseStream("aborted", "interview_practice");

        assertThat(registry.find("ai.conversation").tag("type", "buddy").counter().count()).isEqualTo(1.0);
        assertThat(registry.find("ai.conversation").tag("type", "interview_practice").counter().count()).isEqualTo(2.0);
        assertThat(registry.find("ai.sse.stream").tag("outcome", "completed").tag("mode", "buddy").counter().count()).isEqualTo(1.0);
        assertThat(registry.find("ai.sse.stream").tag("outcome", "completed").tag("mode", "interview_practice").counter().count()).isEqualTo(1.0);
        assertThat(registry.find("ai.sse.stream").tag("outcome", "aborted").tag("mode", "interview_practice").counter().count()).isEqualTo(1.0);
    }

    @Test
    void recordsDailyUsageWithoutUserIdAndQuotaExceeded() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AiMetrics metrics = new AiMetrics(registry);
        LocalDate day = LocalDate.of(2026, 12, 9);

        metrics.recordUsage(day, 120, 340);
        metrics.recordUsage(day, 30, 60);
        metrics.recordQuotaExceeded();

        Counter reqCounter = registry.find("ai.usage").tag("date", "2026-12-09").tag("unit", "requests").counter();
        Counter inCounter = registry.find("ai.usage").tag("date", "2026-12-09").tag("unit", "tokens_in").counter();
        Counter outCounter = registry.find("ai.usage").tag("date", "2026-12-09").tag("unit", "tokens_out").counter();
        Counter quotaCounter = registry.find("ai.quota.exceeded").counter();

        assertThat(reqCounter).isNotNull();
        assertThat(reqCounter.count()).isEqualTo(2.0);
        assertThat(reqCounter.getId().getTag("userId")).isNull();
        assertThat(inCounter.count()).isEqualTo(150.0);
        assertThat(outCounter.count()).isEqualTo(400.0);
        assertThat(quotaCounter).isNotNull();
        assertThat(quotaCounter.count()).isEqualTo(1.0);
    }
}
