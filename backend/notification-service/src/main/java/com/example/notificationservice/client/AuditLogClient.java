package com.example.notificationservice.client;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

/**
 * HTTP client ghi nhận sự kiện audit log sang {@code audit-service}.
 * AUDIT-02: Đồng bộ audit_event_published_total, retry 3 lần và DLQ fallback (audit_event_dlq_total).
 * Lỗi khi gọi audit-service không làm gián đoạn luồng tạo thông báo.
 */
@Slf4j
@Component
public class AuditLogClient {

    public static final String METRIC_AUDIT_EVENT_PUBLISHED = "audit_event_published_total";
    public static final String METRIC_AUDIT_EVENT_DLQ = "audit_event_dlq_total";
    private static final String SOURCE_SERVICE = "notification-service";
    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";
    private static final int DEFAULT_MAX_ATTEMPTS = 3;
    private static final long DEFAULT_RETRY_BACKOFF_MS = 150L;
    private static final int MAX_DLQ_SIZE = 500;

    private final RestClient restClient;
    private final String internalServiceToken;
    private final int maxAttempts;
    private final long retryBackoffMs;
    private final Deque<Map<String, Object>> deadLetterQueue = new ConcurrentLinkedDeque<>();

    private Counter publishedCounter;
    private Counter dlqCounter;
    private Executor asyncExecutor;

    @Autowired(required = false)
    public void setAsyncExecutor(@Qualifier("notificationAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    @Autowired
    public AuditLogClient(
            @Value("${app.audit.base-url:http://localhost:8088}") String auditBaseUrl,
            @Value("${app.internal.service-token:${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}}") String internalServiceToken) {
        this(createRestClient(auditBaseUrl), internalServiceToken, DEFAULT_MAX_ATTEMPTS, DEFAULT_RETRY_BACKOFF_MS);
    }

    AuditLogClient(RestClient restClient, String internalServiceToken, int maxAttempts, long retryBackoffMs) {
        this.restClient = restClient;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryBackoffMs = Math.max(0L, retryBackoffMs);
    }

    private static RestClient createRestClient(String auditBaseUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(2000));
        requestFactory.setReadTimeout(Duration.ofMillis(3000));
        return RestClient.builder()
                .baseUrl(auditBaseUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        if (meterRegistry != null) {
            this.publishedCounter = Counter.builder(METRIC_AUDIT_EVENT_PUBLISHED)
                    .description("Total audit events published by producer service")
                    .tag("source_service", SOURCE_SERVICE)
                    .register(meterRegistry);
            this.dlqCounter = Counter.builder(METRIC_AUDIT_EVENT_DLQ)
                    .description("Total audit events routed to DLQ after retries exhausted")
                    .tag("source_service", SOURCE_SERVICE)
                    .register(meterRegistry);
        }
    }

    public void recordSystemAnnouncementBatchSent(
            UUID announcementId,
            UUID actorId,
            String title,
            String targetRoles,
            int recipientCount) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("summary", "Đã gửi thông báo hệ thống"
                + (title != null && !title.isBlank() ? ": " + title : ""));
        if (title != null && !title.isBlank()) {
            detail.put("title", title);
        }
        detail.put("targetRoles", targetRoles == null || targetRoles.isBlank() ? "ALL" : targetRoles);
        detail.put("recipientCount", recipientCount);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("action", "SYSTEM_ANNOUNCEMENT_SENT");
        payload.put("actorType", actorId != null ? "ADMIN" : "SYSTEM");
        if (actorId != null) {
            payload.put("actorId", actorId.toString());
        }
        payload.put("targetType", "SYSTEM_ANNOUNCEMENT");
        payload.put("targetId", announcementId != null ? announcementId.toString() : null);
        payload.put("sourceService", SOURCE_SERVICE);
        String traceId = MDC.get("traceId");
        if (traceId != null && !traceId.isBlank()) {
            payload.put("traceId", traceId);
        }
        payload.put("occurredAt", OffsetDateTime.now().toString());
        payload.put("detail", detail);

        publishAuditPayload(payload);
    }

    public void recordSystemAnnouncementSent(
            UUID notificationId,
            String recipientUserId,
            String title,
            String recipientRole) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("summary", "Đã gửi thông báo hệ thống"
                + (title != null && !title.isBlank() ? ": " + title : ""));
        if (recipientUserId != null && !recipientUserId.isBlank()) {
            detail.put("recipientUserId", recipientUserId);
        }
        if (title != null && !title.isBlank()) {
            detail.put("title", title);
        }
        if (recipientRole != null && !recipientRole.isBlank()) {
            detail.put("recipientRole", recipientRole);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("action", "SYSTEM_ANNOUNCEMENT_SENT");
        payload.put("actorType", "SYSTEM");
        payload.put("targetType", "NOTIFICATION");
        payload.put("targetId", notificationId != null ? notificationId.toString() : null);
        payload.put("sourceService", SOURCE_SERVICE);
        String traceId = MDC.get("traceId");
        if (traceId != null && !traceId.isBlank()) {
            payload.put("traceId", traceId);
        }
        payload.put("occurredAt", OffsetDateTime.now().toString());
        payload.put("detail", detail);

        publishAuditPayload(payload);
    }

    private void publishAuditPayload(Map<String, Object> payload) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            Map<String, String> mdcSnapshot = MDC.getCopyOfContextMap();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    Runnable task = () -> {
                        Map<String, String> previous = MDC.getCopyOfContextMap();
                        try {
                            if (mdcSnapshot != null) {
                                MDC.setContextMap(mdcSnapshot);
                            } else {
                                MDC.clear();
                            }
                            sendWithRetry(payload);
                        } finally {
                            if (previous != null) {
                                MDC.setContextMap(previous);
                            } else {
                                MDC.clear();
                            }
                        }
                    };
                    if (asyncExecutor != null) {
                        CompletableFuture.runAsync(task, asyncExecutor);
                    } else {
                        CompletableFuture.runAsync(task);
                    }
                }
            });
            return;
        }
        sendWithRetry(payload);
    }

    private void sendWithRetry(Map<String, Object> payload) {
        if (publishedCounter != null) {
            publishedCounter.increment();
        }

        Exception lastError = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                RestClient.RequestBodySpec spec = restClient.post()
                        .uri("/internal/audit-logs")
                        .contentType(MediaType.APPLICATION_JSON);
                if (!internalServiceToken.isBlank()) {
                    spec = spec.header(INTERNAL_TOKEN_HEADER, internalServiceToken);
                }
                spec.body(payload).retrieve().toBodilessEntity();
                return;
            } catch (Exception ex) {
                lastError = ex;
                if (attempt < maxAttempts && retryBackoffMs > 0) {
                    try {
                        Thread.sleep(retryBackoffMs * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }

        enqueueDeadLetter(payload, lastError);
    }

    private void enqueueDeadLetter(Map<String, Object> payload, Exception error) {
        while (deadLetterQueue.size() >= MAX_DLQ_SIZE) {
            deadLetterQueue.pollFirst();
        }
        deadLetterQueue.addLast(new LinkedHashMap<>(payload));
        if (dlqCounter != null) {
            dlqCounter.increment();
        }
        log.error(
                "[AUDIT_DLQ] Không thể ghi audit log action={} sau {} lần thử: eventId={} sourceService={} targetId={} traceId={} error={}",
                payload.get("action"),
                maxAttempts,
                payload.get("eventId"),
                payload.getOrDefault("sourceService", SOURCE_SERVICE),
                payload.get("targetId"),
                payload.getOrDefault("traceId", "-"),
                error != null ? error.getMessage() : "unknown");
    }

    public List<Map<String, Object>> getDeadLetterEvents() {
        return List.copyOf(deadLetterQueue);
    }

    /**
     * Generic method to record any audit event to audit-service.
     * Used by EmailTemplateService for EMAIL_TEMPLATE_UPDATED events.
     */
    public void recordEvent(
            UUID eventId,
            String sourceService,
            String actorType,
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            String traceId,
            OffsetDateTime occurredAt,
            Map<String, Object> detail) {

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId.toString());
        payload.put("sourceService", sourceService);
        payload.put("actorType", actorType);
        payload.put("actorId", actorId != null ? actorId.toString() : null);
        payload.put("action", action);
        payload.put("targetType", targetType);
        payload.put("targetId", targetId != null ? targetId.toString() : null);
        if (traceId != null) payload.put("traceId", traceId);
        payload.put("occurredAt", occurredAt.toString());
        payload.put("detail", detail);

        publishAuditPayload(payload);
    }
}
