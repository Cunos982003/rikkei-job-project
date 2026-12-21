package com.example.authservice.client;

import java.time.Instant;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Executor;

import com.example.authservice.service.AsyncContextSupport;
import com.example.common.logging.TracingClientHttpRequestInterceptor;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * Best-effort internal client that publishes standardized Audit Log events to audit-service.
 * AUDIT-02: Tracks audit_event_published_total & audit_event_dlq_total with bounded retry + DLQ fallback.
 * Never logs PII secrets (passwords, password hashes, temporary passwords, or JWTs).
 */
@Component
public class AuditLogClient {
    private static final Logger log = LoggerFactory.getLogger(AuditLogClient.class);

    public static final String METRIC_AUDIT_EVENT_PUBLISHED = "audit_event_published_total";
    public static final String METRIC_AUDIT_EVENT_DLQ = "audit_event_dlq_total";
    private static final String SOURCE_SERVICE = "auth-service";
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
    public void setAsyncExecutor(@Qualifier("authAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    @Autowired
    public AuditLogClient(
            @Value("${app.audit.base-url:${AUDIT_SERVICE_URL:http://localhost:8088}}") String auditBaseUrl,
            @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this(createRestClient(auditBaseUrl), internalServiceToken, DEFAULT_MAX_ATTEMPTS, DEFAULT_RETRY_BACKOFF_MS);
    }

    AuditLogClient(RestClient restClient, String internalServiceToken, int maxAttempts, long retryBackoffMs) {
        this.restClient = restClient;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryBackoffMs = Math.max(0L, retryBackoffMs);
    }

    private static RestClient createRestClient(String auditBaseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        return RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new TracingClientHttpRequestInterceptor())
                .baseUrl(auditBaseUrl)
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

    public void recordAdminAction(
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            Map<String, Object> detail) {
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("sourceService", SOURCE_SERVICE);
        payload.put("actorType", "ADMIN");
        payload.put("actorId", actorId != null ? actorId.toString() : null);
        payload.put("action", action);
        payload.put("targetType", targetType);
        payload.put("targetId", targetId != null ? targetId.toString() : null);
        String traceId = MDC.get("traceId");
        if (traceId != null && !traceId.isBlank()) {
            payload.put("traceId", traceId);
        }
        payload.put("occurredAt", Instant.now().toString());
        payload.put("detail", detail != null ? detail : Map.of());

        if (publishedCounter != null) {
            publishedCounter.increment();
        }

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            Runnable asyncDelivery = AsyncContextSupport.wrap(() -> publishWithRetry(payload));
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    if (asyncExecutor != null) {
                        CompletableFuture.runAsync(asyncDelivery, asyncExecutor);
                    } else {
                        CompletableFuture.runAsync(asyncDelivery);
                    }
                }
            });
            return;
        }

        publishWithRetry(payload);
    }

    private void publishWithRetry(Map<String, Object> payload) {
        Exception lastError = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                var spec = restClient.post()
                        .uri("/internal/audit-logs")
                        .contentType(MediaType.APPLICATION_JSON);
                if (!internalServiceToken.isBlank()) {
                    spec.header("X-Internal-Service-Token", internalServiceToken);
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
        deadLetterQueue.addLast(Map.copyOf(payload));
        if (dlqCounter != null) {
            dlqCounter.increment();
        }
        log.error(
                "[AUDIT_DLQ] Failed to deliver audit event after {} attempts: eventId={} sourceService={} action={} targetType={} targetId={} traceId={} error={}",
                maxAttempts,
                payload.get("eventId"),
                SOURCE_SERVICE,
                payload.get("action"),
                payload.get("targetType"),
                payload.get("targetId"),
                payload.getOrDefault("traceId", "-"),
                error != null ? error.getMessage() : "unknown");
    }

    public List<Map<String, Object>> getDeadLetterEvents() {
        return List.copyOf(deadLetterQueue);
    }
}
