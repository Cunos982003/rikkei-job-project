package com.example.recruitment_service.integration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Đẩy sự kiện kiểm toán vòng đời thực tập/đợt IOC từ recruitment-service sang audit-service
 * sau khi commit DB (best-effort, không chặn nghiệp vụ chính).
 */
@Component
public class RecruitmentAuditClient {

    private static final Logger log = LoggerFactory.getLogger(RecruitmentAuditClient.class);
    private static final String SOURCE_SERVICE = "recruitment-service";
    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";
    private static final int DEFAULT_MAX_ATTEMPTS = 3;
    private static final long DEFAULT_RETRY_BACKOFF_MS = 150L;

    private final RestClient restClient;
    private final String internalServiceToken;
    private final int maxAttempts;
    private final long retryBackoffMs;

    @Autowired
    public RecruitmentAuditClient(
            @Value("${app.integrations.audit-service-url:${AUDIT_SERVICE_URL:http://localhost:8088}}") String auditBaseUrl,
            @Value("${app.integrations.internal-service-token:${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}}") String internalServiceToken) {
        this(createRestClient(auditBaseUrl), internalServiceToken, DEFAULT_MAX_ATTEMPTS, DEFAULT_RETRY_BACKOFF_MS);
    }

    RecruitmentAuditClient(RestClient restClient, String internalServiceToken, int maxAttempts, long retryBackoffMs) {
        this.restClient = restClient;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryBackoffMs = Math.max(0L, retryBackoffMs);
    }

    private static RestClient createRestClient(String auditBaseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(2000));
        factory.setReadTimeout(Duration.ofMillis(3000));
        return RestClient.builder()
                .baseUrl(auditBaseUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    public void recordEvent(
            String actorType,
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            Map<String, Object> detail) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("sourceService", SOURCE_SERVICE);
        payload.put("actorType", actorType != null && !actorType.isBlank() ? actorType.trim() : "STAFF");
        if (actorId != null) {
            payload.put("actorId", actorId.toString());
        }
        payload.put("action", action);
        payload.put("targetType", targetType);
        if (targetId != null) {
            payload.put("targetId", targetId.toString());
        }
        String traceId = MDC.get("traceId");
        if (traceId != null && !traceId.isBlank()) {
            payload.put("traceId", traceId);
        }
        payload.put("occurredAt", OffsetDateTime.now().toString());
        payload.put("detail", detail != null ? detail : Map.of());

        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            Map<String, String> mdcSnapshot = MDC.getCopyOfContextMap();
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    CompletableFuture.runAsync(() -> runWithMdc(mdcSnapshot, () -> sendWithRetry(payload)));
                }
            });
            return;
        }
        sendWithRetry(payload);
    }

    private void runWithMdc(Map<String, String> snapshot, Runnable task) {
        Map<String, String> previous = MDC.getCopyOfContextMap();
        try {
            if (snapshot != null) {
                MDC.setContextMap(snapshot);
            } else {
                MDC.clear();
            }
            task.run();
        } finally {
            if (previous != null) {
                MDC.setContextMap(previous);
            } else {
                MDC.clear();
            }
        }
    }

    private void sendWithRetry(Map<String, Object> payload) {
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
        log.warn("[AUDIT_DLQ] Không thể gửi audit từ recruitment-service sau {} lần thử: action={} targetId={} error={}",
                maxAttempts, payload.get("action"), payload.get("targetId"),
                lastError != null ? lastError.getMessage() : "unknown");
    }
}
