package com.example.auditservice.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import com.example.auditservice.dto.AuditEventRequest;
import com.example.auditservice.entity.AuditLog;
import com.example.auditservice.repository.AuditLogRepository;
import com.example.auditservice.service.AuditLogService;

class AuditMetricsTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-14T10:00:00Z");

    private SimpleMeterRegistry meterRegistry;
    private AuditMetricsService auditMetricsService;
    private AuditLogRepository auditLogRepository;
    private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        auditMetricsService = new AuditMetricsService(meterRegistry);
        auditLogRepository = mock(AuditLogRepository.class);
        when(auditLogRepository.save(any(AuditLog.class))).thenAnswer(inv -> {
            AuditLog entity = inv.getArgument(0);
            if (entity.getId() == null) {
                entity.setId(UUID.randomUUID());
            }
            if (entity.getCreatedAt() == null) {
                entity.setCreatedAt(OffsetDateTime.ofInstant(FIXED_NOW, ZoneOffset.UTC));
            }
            return entity;
        });

        auditLogService = new AuditLogService(auditLogRepository);
        auditLogService.setAuditMetricsService(auditMetricsService);
        auditLogService.setClock(Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    @Test
    void recordEvent_measuresLatencyFromEventOccurredAtAndExposesP95() {
        // Record 20 events with latencies 50ms, 100ms, ..., 1000ms
        for (int i = 1; i <= 20; i++) {
            long latencyMs = i * 50L;
            OffsetDateTime occurredAt = OffsetDateTime.ofInstant(FIXED_NOW.minusMillis(latencyMs), ZoneOffset.UTC);
            AuditEventRequest req = new AuditEventRequest(
                    UUID.randomUUID(),
                    "auth-service",
                    "ADMIN",
                    UUID.randomUUID(),
                    "USER_LOCKED",
                    "USER",
                    UUID.randomUUID(),
                    "trace-audit-01-" + i,
                    occurredAt,
                    Map.of("reason", "test"));
            auditLogService.recordEvent(req);
        }

        Timer timer = meterRegistry.find(AuditMetricsService.METRIC_AUDIT_WRITE_LATENCY).timer();
        assertNotNull(timer);
        assertEquals(20L, timer.count());

        HistogramSnapshot snapshot = timer.takeSnapshot();
        assertTrue(snapshot.percentileValues().length >= 3, "Expected 0.5, 0.95, 0.99 percentiles");

        double p95Ms = auditMetricsService.getP95LatencyMillis();
        assertTrue(p95Ms >= 900.0 && p95Ms <= 1050.0,
                "Expected p95 latency around 950ms, got: " + p95Ms + "ms");
        assertTrue(timer.max(TimeUnit.MILLISECONDS) >= 1000.0);

        var persistedCounter = meterRegistry.find(AuditMetricsService.METRIC_AUDIT_EVENT_PERSISTED)
                .tag("source_service", "auth-service").counter();
        assertNotNull(persistedCounter);
        assertEquals(20.0, persistedCounter.count());
    }

    @Test
    void recordEvent_clampsNegativeClockSkewToZeroAndHandlesNullOccurredAt() {
        // Future occurredAt (clock skew) -> clamped to 0ms
        OffsetDateTime futureOccurredAt = OffsetDateTime.ofInstant(FIXED_NOW.plusSeconds(5), ZoneOffset.UTC);
        auditLogService.recordEvent(new AuditEventRequest(
                UUID.randomUUID(),
                "evidence-service",
                "ADMIN",
                UUID.randomUUID(),
                "REPORT_RESOLVED",
                "EVIDENCE_REPORT",
                UUID.randomUUID(),
                "trace-skew",
                futureOccurredAt,
                null));

        // Null occurredAt -> fallback to local write duration (0ms under fixed clock)
        auditLogService.recordEvent(new AuditEventRequest(
                UUID.randomUUID(),
                "evidence-service",
                "SYSTEM",
                null,
                "AUTO_CHECK",
                "SYSTEM",
                null,
                "trace-null-ts",
                null,
                null));

        Timer timer = meterRegistry.find(AuditMetricsService.METRIC_AUDIT_WRITE_LATENCY).timer();
        assertNotNull(timer);
        assertEquals(2L, timer.count());
        assertEquals(0.0, timer.totalTime(TimeUnit.MILLISECONDS), 0.001);
    }
}
