package com.example.evidenceservice.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * AUDIT-02: Publishes audit events from evidence-service with audit_event_published_total,
 * bounded retries, and DLQ fallback (audit_event_dlq_total + [AUDIT_DLQ] log).
 */
@Slf4j
@Component
public class AuditEventClient {

    public static final String METRIC_AUDIT_EVENT_PUBLISHED = "audit_event_published_total";
    public static final String METRIC_AUDIT_EVENT_DLQ = "audit_event_dlq_total";
    private static final String SOURCE_SERVICE = "evidence-service";
    private static final int DEFAULT_MAX_ATTEMPTS = 3;
    private static final long DEFAULT_RETRY_BACKOFF_MS = 150L;
    private static final int MAX_DLQ_SIZE = 500;

    private final RestClient restClient;
    private final String serviceToken;
    private final int maxAttempts;
    private final long retryBackoffMs;
    private final boolean asyncDispatch;
    private final ExecutorService asyncExecutor;
    private final Deque<Map<String, Object>> deadLetterQueue = new ConcurrentLinkedDeque<>();

    private Counter publishedCounter;
    private Counter dlqCounter;

    @Autowired
    public AuditEventClient(
            @Value("${app.audit.base-url:http://localhost:8088}") String auditBaseUrl,
            @Value("${app.internal.service-token:${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}}") String serviceToken
    ) {
        this(createRestClient(auditBaseUrl), serviceToken, DEFAULT_MAX_ATTEMPTS, DEFAULT_RETRY_BACKOFF_MS, true);
    }

    AuditEventClient(RestClient restClient, String serviceToken, int maxAttempts, long retryBackoffMs) {
        this(restClient, serviceToken, maxAttempts, retryBackoffMs, false);
    }

    AuditEventClient(RestClient restClient, String serviceToken, int maxAttempts, long retryBackoffMs, boolean asyncDispatch) {
        this.restClient = restClient;
        this.serviceToken = serviceToken != null ? serviceToken.trim() : "";
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryBackoffMs = Math.max(0L, retryBackoffMs);
        this.asyncDispatch = asyncDispatch;
        this.asyncExecutor = asyncDispatch
                ? new ThreadPoolExecutor(
                        1,
                        2,
                        60L,
                        TimeUnit.SECONDS,
                        new ArrayBlockingQueue<>(200),
                        r -> {
                            Thread t = new Thread(r, "evidence-audit-async");
                            t.setDaemon(true);
                            return t;
                        })
                : null;
    }

    @PreDestroy
    void shutdownExecutor() {
        if (asyncExecutor != null) {
            asyncExecutor.shutdown();
        }
    }

    private static RestClient createRestClient(String auditBaseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        return RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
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

    public void emitAdminAction(String action, String targetType, UUID targetId, UUID actorId, Map<String, Object> detail) {
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventId", eventId);
        body.put("sourceService", SOURCE_SERVICE);
        body.put("actorType", "ADMIN");
        body.put("actorId", actorId != null ? actorId.toString() : null);
        body.put("action", action);
        body.put("targetType", targetType);
        body.put("targetId", targetId != null ? targetId.toString() : null);
        body.put("traceId", MDC.get("traceId"));
        body.put("occurredAt", OffsetDateTime.now().toString());
        body.put("detail", detail != null ? detail : Map.of());

        if (publishedCounter != null) {
            publishedCounter.increment();
        }

        if (asyncDispatch && asyncExecutor != null) {
            Map<String, String> mdcContext = MDC.getCopyOfContextMap();
            try {
                asyncExecutor.execute(() -> {
                    if (mdcContext != null) {
                        MDC.setContextMap(mdcContext);
                    }
                    try {
                        sendWithRetry(body);
                    } finally {
                        MDC.clear();
                    }
                });
            } catch (RejectedExecutionException ex) {
                enqueueDeadLetter(body, ex);
            }
            return;
        }

        sendWithRetry(body);
    }

    private void sendWithRetry(Map<String, Object> body) {
        Exception lastError = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                restClient.post()
                        .uri("/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Internal-Service-Token", serviceToken)
                        .body(body)
                        .retrieve()
                        .toBodilessEntity();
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

        enqueueDeadLetter(body, lastError);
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
                "[AUDIT_DLQ] Không thể gửi sự kiện kiểm toán sau {} lần thử: eventId={} sourceService={} action={} targetType={} targetId={} traceId={} error={}",
                maxAttempts,
                payload.get("eventId"),
                SOURCE_SERVICE,
                payload.get("action"),
                payload.get("targetType"),
                payload.get("targetId"),
                payload.get("traceId") != null ? payload.get("traceId") : "-",
                error != null ? error.getMessage() : "unknown");
    }

    public List<Map<String, Object>> getDeadLetterEvents() {
        return List.copyOf(deadLetterQueue);
    }
}
