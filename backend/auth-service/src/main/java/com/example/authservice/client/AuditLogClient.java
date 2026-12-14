package com.example.authservice.client;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Best-effort internal client that publishes standardized Audit Log events to audit-service.
 * Never logs PII secrets (passwords, password hashes, temporary passwords, or JWTs).
 */
@Component
public class AuditLogClient {
    private static final Logger log = LoggerFactory.getLogger(AuditLogClient.class);

    private final RestClient restClient;
    private final String internalServiceToken;

    @Autowired
    public AuditLogClient(
            @Value("${app.audit.base-url:${AUDIT_SERVICE_URL:http://localhost:8088}}") String auditBaseUrl,
            @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(auditBaseUrl)
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public void recordAdminAction(
            UUID actorId,
            String action,
            String targetType,
            UUID targetId,
            Map<String, Object> detail) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("eventId", UUID.randomUUID().toString());
            payload.put("sourceService", "auth-service");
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

            var spec = restClient.post()
                    .uri("/internal/audit-logs")
                    .contentType(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            spec.body(payload).retrieve().toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Failed to publish audit event action={} targetType={} targetId={}: {}",
                    action, targetType, targetId, ex.getMessage());
        }
    }
}
