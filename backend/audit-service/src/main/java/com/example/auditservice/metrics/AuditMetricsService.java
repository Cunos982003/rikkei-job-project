package com.example.auditservice.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.ValueAtPercentile;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * AUDIT-01 & AUDIT-02:
 * - AUDIT-01: Timer audit_log_write_latency (p95 histogram) đo độ trễ từ occurredAt đến lúc ghi audit_logs.
 * - AUDIT-02: Counter audit_event_persisted_total{source_service} để đối chiếu với audit_event_published_total.
 */
@Service
public class AuditMetricsService {

    public static final String METRIC_AUDIT_WRITE_LATENCY = "audit_log_write_latency";
    public static final String METRIC_AUDIT_EVENT_PERSISTED = "audit_event_persisted_total";

    private final MeterRegistry meterRegistry;
    private final Timer writeLatencyTimer;

    public AuditMetricsService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
        this.writeLatencyTimer = Timer.builder(METRIC_AUDIT_WRITE_LATENCY)
                .description("Latency from audit event emission timestamp (occurredAt) to audit_logs persistence")
                .publishPercentileHistogram(true)
                .publishPercentiles(0.5, 0.95, 0.99)
                .register(meterRegistry);

        // Pre-register known audit producers so Prometheus scrape always has series at 0
        persistedCounter("auth-service");
        persistedCounter("evidence-service");
        persistedCounter("notification-service");
    }

    private Counter persistedCounter(String sourceService) {
        String normalized = (sourceService != null && !sourceService.isBlank())
                ? sourceService.trim().toLowerCase(Locale.ROOT)
                : "unknown";
        return Counter.builder(METRIC_AUDIT_EVENT_PERSISTED)
                .description("Total audit events persisted into audit_logs")
                .tag("source_service", normalized)
                .register(meterRegistry);
    }

    public void recordEventPersisted(String sourceService) {
        persistedCounter(sourceService).increment();
    }

    public Duration recordWriteLatency(OffsetDateTime occurredAt, Instant receivedAt, Instant writtenAt) {
        Instant end = writtenAt != null ? writtenAt : Instant.now();
        Instant start = occurredAt != null
                ? occurredAt.toInstant()
                : (receivedAt != null ? receivedAt : end);
        Duration latency = Duration.between(start, end);
        if (latency.isNegative()) {
            latency = Duration.ZERO;
        }
        writeLatencyTimer.record(latency);
        return latency;
    }

    public double getP95LatencyMillis() {
        for (ValueAtPercentile vp : writeLatencyTimer.takeSnapshot().percentileValues()) {
            if (Math.abs(vp.percentile() - 0.95) < 0.001) {
                return vp.value(TimeUnit.MILLISECONDS);
            }
        }
        return 0.0;
    }

    public long getRecordedCount() {
        return writeLatencyTimer.count();
    }
}
