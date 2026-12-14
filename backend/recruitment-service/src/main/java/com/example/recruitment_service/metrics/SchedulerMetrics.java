package com.example.recruitment_service.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;

/**
 * Micrometer metrics, OTel span/MDC propagation, and in-memory duplicate-execution guard for schedulers.
 */
@Component
public class SchedulerMetrics {

    public enum SchedulerName {
        INTERVIEW_REMINDER,
        OFFER_EXPIRATION,
        INTERVIEW_EXPIRATION
    }

    private static final Logger log = LoggerFactory.getLogger(SchedulerMetrics.class);

    private final MeterRegistry registry;
    private final Clock clock;
    private final Map<SchedulerName, SchedulerState> states = new EnumMap<>(SchedulerName.class);

    @Autowired
    public SchedulerMetrics(ObjectProvider<MeterRegistry> registryProvider, ObjectProvider<Clock> clockProvider) {
        this(
                registryProvider != null ? registryProvider.getIfAvailable() : null,
                clockProvider != null ? clockProvider.getIfAvailable(Clock::systemUTC) : Clock.systemUTC()
        );
    }

    public SchedulerMetrics(MeterRegistry registry, Clock clock) {
        this.registry = registry;
        this.clock = clock != null ? clock : Clock.systemUTC();
        double startupEpochSeconds = (double) this.clock.instant().getEpochSecond();
        for (SchedulerName name : SchedulerName.values()) {
            SchedulerState state = new SchedulerState(startupEpochSeconds);
            states.put(name, state);
            if (this.registry != null) {
                Gauge.builder("scheduler_last_success_timestamp_seconds", state.lastSuccessEpochSeconds, AtomicReference::get)
                        .description("Epoch giây lần chạy thành công gần nhất của scheduler")
                        .tag("scheduler", name.name())
                        .register(this.registry);
                Gauge.builder("scheduler_expected_interval_seconds", state.expectedIntervalSeconds, AtomicReference::get)
                        .description("Chu kỳ danh định của scheduler suy ra từ cron (giây)")
                        .tag("scheduler", name.name())
                        .register(this.registry);
            }
        }
    }

    public void runGuarded(SchedulerName name, String cronExpression, IntSupplier work) {
        if (name == null || work == null) {
            return;
        }
        SchedulerState state = states.get(name);
        Instant now = clock.instant();
        Duration nominalPeriod = resolveNominalPeriod(cronExpression, now);
        if (nominalPeriod != null) {
            state.expectedIntervalSeconds.set((double) nominalPeriod.toSeconds());
        }

        if (!state.running.compareAndSet(false, true)) {
            recordDuplicateSkipped(name);
            log.warn("Scheduler {} bỏ qua: lần chạy trước còn đang chạy", name);
            return;
        }

        try {
            Instant prevStart = state.lastStartAt.get();
            if (prevStart != null && nominalPeriod != null && !nominalPeriod.isZero() && !nominalPeriod.isNegative()) {
                Duration elapsed = Duration.between(prevStart, now);
                if (elapsed.compareTo(nominalPeriod.dividedBy(2)) < 0) {
                    recordDuplicateSkipped(name);
                    log.warn("Scheduler {} bỏ qua: chạy lặp trong cùng chu kỳ (elapsedMs={}, halfPeriodMs={})",
                            name, elapsed.toMillis(), nominalPeriod.dividedBy(2).toMillis());
                    return;
                }
            }
            state.lastStartAt.set(now);

            executeWithSpanAndMetrics(name, state, work);
        } finally {
            state.running.set(false);
        }
    }

    private void executeWithSpanAndMetrics(SchedulerName name, SchedulerState state, IntSupplier work) {
        Span span = GlobalOpenTelemetry.getTracer("recruitment-service")
                .spanBuilder("scheduler." + name.name().toLowerCase(Locale.ROOT))
                .startSpan();
        String traceId = span.getSpanContext().isValid() ? span.getSpanContext().getTraceId() : "n/a";
        String prevTraceId = MDC.get("traceId");
        String prevSpanId = MDC.get("spanId");
        if (span.getSpanContext().isValid()) {
            MDC.put("traceId", span.getSpanContext().getTraceId());
            MDC.put("spanId", span.getSpanContext().getSpanId());
        }

        long startNanos = System.nanoTime();
        Timer.Sample sample = startSample();
        try (Scope scope = span.makeCurrent()) {
            log.info("Scheduler {} bắt đầu run traceId={}", name, traceId);
            int processed = work.getAsInt();
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;

            recordProcessed(name, processed);
            recordDuration(name, "success", sample);
            state.lastSuccessEpochSeconds.set((double) clock.instant().getEpochSecond());

            log.info("Scheduler {} kết thúc processed={} durationMs={} result=success traceId={}",
                    name, processed, durationMs, traceId);
        } catch (Exception ex) {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
            span.recordException(ex);
            recordError(name);
            recordDuration(name, "failure", sample);
            log.error("Scheduler {} kết thúc processed=0 durationMs={} result=failure traceId={} error=[{}] {}",
                    name, durationMs, traceId, ex.getClass().getSimpleName(), EmailMetrics.sanitizeMessage(ex.getMessage()));
        } finally {
            if (prevTraceId != null) {
                MDC.put("traceId", prevTraceId);
            } else {
                MDC.remove("traceId");
            }
            if (prevSpanId != null) {
                MDC.put("spanId", prevSpanId);
            } else {
                MDC.remove("spanId");
            }
            span.end();
        }
    }

    private Duration resolveNominalPeriod(String cronExpression, Instant now) {
        if (cronExpression == null || cronExpression.isBlank()) {
            return null;
        }
        try {
            CronExpression cron = CronExpression.parse(cronExpression.trim());
            ZonedDateTime base = ZonedDateTime.ofInstant(now, ZoneId.systemDefault());
            ZonedDateTime t1 = cron.next(base);
            if (t1 == null) {
                return null;
            }
            ZonedDateTime t2 = cron.next(t1);
            if (t2 == null) {
                return null;
            }
            return Duration.between(t1, t2);
        } catch (Exception ex) {
            log.warn("Không thể phân tích biểu thức cron '{}' cho {}: {}", cronExpression, SchedulerMetrics.class.getSimpleName(), ex.getMessage());
            return null;
        }
    }

    private Timer.Sample startSample() {
        if (registry == null) {
            return null;
        }
        try {
            return Timer.start(registry);
        } catch (Exception ex) {
            log.warn("Không thể khởi tạo Timer.Sample scheduler: {}", ex.getMessage());
            return null;
        }
    }

    private void recordProcessed(SchedulerName name, int processed) {
        if (registry == null) {
            return;
        }
        try {
            Counter counter = Counter.builder("scheduler_processed_total")
                    .description("Tổng số bản ghi được scheduler xử lý")
                    .tag("scheduler", name.name())
                    .register(registry);
            if (processed > 0) {
                counter.increment(processed);
            }
        } catch (Exception ex) {
            log.warn("Lỗi khi ghi nhận scheduler_processed_total ({}): {}", name, ex.getMessage());
        }
    }

    private void recordError(SchedulerName name) {
        if (registry == null) {
            return;
        }
        try {
            Counter.builder("scheduler_errors_total")
                    .description("Tổng số lần scheduler gặp lỗi")
                    .tag("scheduler", name.name())
                    .register(registry)
                    .increment();
        } catch (Exception ex) {
            log.warn("Lỗi khi ghi nhận scheduler_errors_total ({}): {}", name, ex.getMessage());
        }
    }

    private void recordDuplicateSkipped(SchedulerName name) {
        if (registry == null) {
            return;
        }
        try {
            Counter.builder("scheduler_duplicate_skipped_total")
                    .description("Tổng số lần scheduler bị bỏ qua do chạy trùng hoặc quá sớm trong cùng chu kỳ")
                    .tag("scheduler", name.name())
                    .register(registry)
                    .increment();
        } catch (Exception ex) {
            log.warn("Lỗi khi ghi nhận scheduler_duplicate_skipped_total ({}): {}", name, ex.getMessage());
        }
    }

    private void recordDuration(SchedulerName name, String result, Timer.Sample sample) {
        if (registry == null || sample == null) {
            return;
        }
        try {
            Timer timer = Timer.builder("scheduler_run_duration_seconds")
                    .description("Thời gian mỗi lần chạy scheduler")
                    .tag("scheduler", name.name())
                    .tag("result", result)
                    .publishPercentiles(0.5, 0.95, 0.99)
                    .publishPercentileHistogram()
                    .register(registry);
            sample.stop(timer);
        } catch (Exception ex) {
            log.warn("Lỗi khi ghi nhận scheduler_run_duration_seconds ({}, {}): {}", name, result, ex.getMessage());
        }
    }

    private static final class SchedulerState {
        private final AtomicBoolean running = new AtomicBoolean(false);
        private final AtomicReference<Instant> lastStartAt = new AtomicReference<>();
        private final AtomicReference<Double> lastSuccessEpochSeconds;
        private final AtomicReference<Double> expectedIntervalSeconds = new AtomicReference<>(Double.NaN);

        private SchedulerState(double startupEpochSeconds) {
            this.lastSuccessEpochSeconds = new AtomicReference<>(startupEpochSeconds);
        }
    }
}

