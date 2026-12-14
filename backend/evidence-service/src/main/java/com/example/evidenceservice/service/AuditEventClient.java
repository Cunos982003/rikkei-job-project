package com.example.evidenceservice.service;

import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class AuditEventClient {

    private final RestClient restClient;
    private final String serviceToken;

    public AuditEventClient(
            @Value("${app.audit.base-url:http://localhost:8088}") String auditBaseUrl,
            @Value("${app.internal.service-token:rikkei-internal-dev-token}") String serviceToken
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        this.restClient = RestClient.builder().requestFactory(factory).baseUrl(auditBaseUrl).build();
        this.serviceToken = serviceToken;
    }

    public void emitAdminAction(String action, String targetType, UUID targetId, UUID actorId, Map<String, Object> detail) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("eventId", UUID.randomUUID().toString());
            body.put("sourceService", "evidence-service");
            body.put("actorType", "ADMIN");
            body.put("actorId", actorId != null ? actorId.toString() : null);
            body.put("action", action);
            body.put("targetType", targetType);
            body.put("targetId", targetId != null ? targetId.toString() : null);
            body.put("traceId", MDC.get("traceId"));
            body.put("occurredAt", OffsetDateTime.now().toString());
            body.put("detail", detail);

            restClient.post()
                    .uri("/events")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Internal-Service-Token", serviceToken)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Không thể gửi sự kiện kiểm toán action={} targetId={}: {}", action, targetId, ex.getMessage());
        }
    }
}
