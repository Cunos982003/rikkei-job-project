package com.example.recruitment_service.integration;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.example.common.logging.TracingClientHttpRequestInterceptor;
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
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        return RestClient.builder()
                .requestFactory(factory)
                .baseUrl(notificationServiceUrl)
                .requestInterceptor(new TracingClientHttpRequestInterceptor())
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

    private void sleepBeforeRetry(int attempt) {
        try {
            Thread.sleep(RETRY_BACKOFF_MS * attempt);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}