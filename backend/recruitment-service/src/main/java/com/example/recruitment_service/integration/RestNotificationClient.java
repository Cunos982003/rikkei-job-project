package com.example.recruitment_service.integration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class RestNotificationClient implements NotificationClient {
    private static final Logger log = LoggerFactory.getLogger(RestNotificationClient.class);
    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_BACKOFF_MS = 150L;

    private final RestClient restClient;
    private final String internalServiceToken;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public RestNotificationClient(
            @Value("${app.integrations.notification-service-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}") String notificationServiceUrl,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this(createRestClient(notificationServiceUrl), internalServiceToken);
    }

    private static RestClient createRestClient(String notificationServiceUrl) {
        return UpstreamResilienceSupport.defaultRestClientBuilder(3000, 4000)
                .baseUrl(notificationServiceUrl)
                .build();
    }

    RestNotificationClient(RestClient restClient) {
        this(restClient, "");
    }

    RestNotificationClient(RestClient restClient, String internalServiceToken) {
        this.restClient = restClient;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @Override
    public void sendNotification(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, String> metadata) {
        sendNotification(userId, recipientRole, type, title, body, actionUrl, metadata, null);
    }

    @Override
    public void sendNotification(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, String> metadata,
            String idempotencyKey) {
        if (userId == null) {
            return;
        }
        Map<String, Object> payload = buildNotificationPayload(
                userId, recipientRole, type, title, body, actionUrl, metadata, idempotencyKey);

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                var requestSpec = restClient.post()
                        .uri("/api/v1/notifications/internal/send")
                        .contentType(MediaType.APPLICATION_JSON);
                if (!internalServiceToken.isBlank()) {
                    requestSpec.header("X-Internal-Service-Token", internalServiceToken);
                }
                requestSpec.body(payload)
                        .retrieve()
                        .toBodilessEntity();
                return;
            } catch (RestClientResponseException ex) {
                boolean retryable = ex.getStatusCode().is5xxServerError();
                if (!retryable || attempt == MAX_ATTEMPTS) {
                    log.warn(
                            "Failed to deliver in-app notification to userId={}, type={} (status={}, attempt={}/{}): {}",
                            userId, type, ex.getStatusCode().value(), attempt, MAX_ATTEMPTS, ex.getMessage());
                    return;
                }
                sleepBeforeRetry(attempt);
            } catch (ResourceAccessException ex) {
                if (attempt == MAX_ATTEMPTS) {
                    log.warn("Failed to deliver in-app notification to userId={}, type={} after {} attempts: {}",
                            userId, type, MAX_ATTEMPTS, ex.getMessage());
                    return;
                }
                sleepBeforeRetry(attempt);
            } catch (Exception ex) {
                log.warn("Failed to deliver in-app notification to userId={}, type={}: {}",
                        userId, type, ex.getMessage());
                return;
            }
        }
    }

    @Override
    public void sendNotificationsBatch(List<BatchNotificationItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        List<BatchNotificationItem> validItems = items.stream()
                .filter(i -> i != null && i.userId() != null)
                .toList();
        if (validItems.isEmpty()) {
            return;
        }
        if (validItems.size() == 1) {
            NotificationClient.super.sendNotificationsBatch(validItems);
            return;
        }
        int chunkSize = 100;
        for (int start = 0; start < validItems.size(); start += chunkSize) {
            List<BatchNotificationItem> chunk = validItems.subList(start, Math.min(start + chunkSize, validItems.size()));
            List<Map<String, Object>> payloads = new ArrayList<>(chunk.size());
            for (BatchNotificationItem item : chunk) {
                payloads.add(buildNotificationPayload(
                        item.userId(),
                        item.recipientRole(),
                        item.type(),
                        item.title(),
                        item.body(),
                        item.actionUrl(),
                        item.metadata(),
                        item.idempotencyKey()));
            }
            boolean delivered = false;
            boolean fallbackSingle = false;
            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                try {
                    var requestSpec = restClient.post()
                            .uri("/api/v1/notifications/internal/send-batch")
                            .contentType(MediaType.APPLICATION_JSON);
                    if (!internalServiceToken.isBlank()) {
                        requestSpec.header("X-Internal-Service-Token", internalServiceToken);
                    }
                    requestSpec.body(payloads)
                            .retrieve()
                            .toBodilessEntity();
                    delivered = true;
                    break;
                } catch (RestClientResponseException ex) {
                    if (ex.getStatusCode().value() == 404 || ex.getStatusCode().value() == 405) {
                        fallbackSingle = true;
                        break;
                    }
                    boolean retryable = ex.getStatusCode().is5xxServerError();
                    if (!retryable || attempt == MAX_ATTEMPTS) {
                        log.warn("Failed to deliver notification batch (size={}, status={}, attempt={}/{}): {}",
                                chunk.size(), ex.getStatusCode().value(), attempt, MAX_ATTEMPTS, ex.getMessage());
                        break;
                    }
                    sleepBeforeRetry(attempt);
                } catch (ResourceAccessException ex) {
                    if (attempt == MAX_ATTEMPTS) {
                        log.warn("Failed to deliver notification batch (size={}) after {} attempts: {}",
                                chunk.size(), MAX_ATTEMPTS, ex.getMessage());
                        break;
                    }
                    sleepBeforeRetry(attempt);
                } catch (Exception ex) {
                    log.warn("Failed to deliver notification batch (size={}): {}", chunk.size(), ex.getMessage());
                    break;
                }
            }
            if (!delivered && fallbackSingle) {
                NotificationClient.super.sendNotificationsBatch(chunk);
            }
        }
    }

    private Map<String, Object> buildNotificationPayload(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, String> metadata,
            String idempotencyKey) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", userId.toString());
        if (recipientRole != null && !recipientRole.isBlank()) {
            payload.put("recipientRole", recipientRole);
        }
        payload.put("type", type);
        payload.put("title", title);
        payload.put("body", body);
        if (actionUrl != null && !actionUrl.isBlank()) {
            payload.put("actionUrl", actionUrl);
        }
        if (metadata != null && !metadata.isEmpty()) {
            try {
                payload.put("metadata", objectMapper.writeValueAsString(metadata));
            } catch (Exception ex) {
                log.warn("Failed to serialize notification metadata for userId={}, type={}: {}",
                        userId, type, ex.getMessage());
            }
        }
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            payload.put("idempotencyKey", idempotencyKey.trim());
        }
        return payload;
    }

    private void sleepBeforeRetry(int attempt) {
        try {
            Thread.sleep(RETRY_BACKOFF_MS * attempt);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public Optional<RenderedEmailTemplate> renderEmailTemplate(String code, Map<String, String> variables) {
        if (code == null || code.isBlank() || internalServiceToken.isBlank()) {
            return Optional.empty();
        }
        try {
            RenderEnvelope envelope = restClient.post()
                    .uri("/api/v1/notifications/internal/email-templates/{code}/render", code.trim().toUpperCase())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .body(variables != null ? variables : Map.of())
                    .retrieve()
                    .body(RenderEnvelope.class);
            if (envelope == null || envelope.data() == null) {
                return Optional.empty();
            }
            RenderData data = envelope.data();
            if (data.error() != null && !data.error().isBlank()) {
                log.warn("Email template {} returned error ({}), using fallback", code, data.error());
                return Optional.empty();
            }
            if (data.subject() == null || data.subject().isBlank() || data.body() == null || data.body().isBlank()) {
                return Optional.empty();
            }
            return Optional.of(new RenderedEmailTemplate(data.subject(), data.body()));
        } catch (Exception ex) {
            log.warn("Failed to render email template {} via notification-service ({}), using fallback",
                    code, ex.getMessage());
            return Optional.empty();
        }
    }

    private record RenderData(String subject, String body, String error) {
    }

    private record RenderEnvelope(Boolean success, RenderData data) {
    }
}