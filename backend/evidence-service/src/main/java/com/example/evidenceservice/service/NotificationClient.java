package com.example.evidenceservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class NotificationClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String internalServiceToken;

    public NotificationClient(
            @Value("${app.notification.base-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}") String baseUrl,
            @Value("${app.internal-service-token:${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:local-internal-token}}}") String internalServiceToken
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(baseUrl)
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public void sendInAppNotification(
            UUID userId,
            String title,
            String body,
            String actionUrl,
            Map<String, Object> metadata
    ) {
        String inferredType = inferNotificationType(metadata, actionUrl);
        String inferredRole = inferRecipientRole(actionUrl);
        sendInAppNotification(userId, inferredRole, inferredType, title, body, actionUrl, metadata, null);
    }

    public void sendInAppNotification(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, Object> metadata,
            String idempotencyKey
    ) {
        if (userId == null) return;
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("userId", userId.toString());
            if (recipientRole != null && !recipientRole.isBlank()) {
                payload.put("recipientRole", recipientRole.trim().toUpperCase(java.util.Locale.ROOT));
            }
            payload.put("type", (type != null && !type.isBlank()) ? type.trim().toUpperCase(java.util.Locale.ROOT) : "SYSTEM_ANNOUNCEMENT");
            payload.put("title", title);
            payload.put("body", body);
            if (actionUrl != null && !actionUrl.isBlank()) {
                payload.put("actionUrl", actionUrl);
            }
            if (metadata != null && !metadata.isEmpty()) {
                payload.put("metadata", objectMapper.writeValueAsString(metadata));
            }
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                payload.put("idempotencyKey", idempotencyKey.trim());
            }

            postWithRetry(payload);
        } catch (Exception ex) {
            log.warn("Không thể gửi thông báo in-app tới userId={}, type={}: {}", userId, type, ex.getMessage());
        }
    }

    private void postWithRetry(Map<String, Object> payload) {
        int maxAttempts = 3;
        long[] backoffMs = {150L, 350L};
        RuntimeException lastEx = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                var spec = restClient.post()
                        .uri("/api/v1/notifications/internal/send")
                        .contentType(MediaType.APPLICATION_JSON);
                if (!internalServiceToken.isBlank()) {
                    spec.header("X-Internal-Service-Token", internalServiceToken);
                }
                spec.body(payload).retrieve().toBodilessEntity();
                return;
            } catch (org.springframework.web.client.HttpClientErrorException e) {
                throw e;
            } catch (RuntimeException e) {
                lastEx = e;
                if (attempt < maxAttempts) {
                    try {
                        Thread.sleep(backoffMs[attempt - 1]);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw e;
                    }
                }
            }
        }
        if (lastEx != null) {
            throw lastEx;
        }
    }

    private String inferNotificationType(Map<String, Object> metadata, String actionUrl) {
        String kind = metadata != null && metadata.get("kind") != null
                ? String.valueOf(metadata.get("kind")).trim().toUpperCase(java.util.Locale.ROOT)
                : "";
        if (kind.startsWith("INTERN_COMPLAINT")) {
            return "INTERN_COMPLAINT";
        }
        if (kind.startsWith("EVIDENCE_REPORT")) {
            return "EVIDENCE_REPORT";
        }
        if (kind.startsWith("VIOLATION_")) {
            return "VIOLATION_REPORT";
        }
        if (actionUrl != null && actionUrl.contains("intern-complaints")) {
            return "INTERN_COMPLAINT";
        }
        return "SYSTEM_ANNOUNCEMENT";
    }

    private String inferRecipientRole(String actionUrl) {
        if (actionUrl == null || actionUrl.isBlank()) return null;
        String lower = actionUrl.trim().toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("/hr/")) return "HR";
        if (lower.startsWith("/mentor/")) return "MENTOR";
        if (lower.startsWith("/staff/")) return "STAFF";
        if (lower.startsWith("/admin/")) return "ADMIN";
        if (lower.startsWith("/candidate/") || lower.startsWith("/profile/")) return "CANDIDATE";
        return null;
    }
}
