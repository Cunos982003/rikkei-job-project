package com.example.recruitment_service.integration;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class RestNotificationClient implements NotificationClient {
    private static final Logger log = LoggerFactory.getLogger(RestNotificationClient.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public RestNotificationClient(
            @Value("${app.integrations.notification-service-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}")
            String notificationServiceUrl) {
        this(RestClient.builder().baseUrl(notificationServiceUrl).build());
    }

    RestNotificationClient(RestClient restClient) {
        this.restClient = restClient;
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
        if (userId == null) {
            return;
        }
        try {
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
                payload.put("metadata", objectMapper.writeValueAsString(metadata));
            }

            restClient.post()
                    .uri("/api/v1/notifications/internal/send")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Failed to deliver in-app notification to userId={}, type={}: {}",
                    userId, type, ex.getMessage());
        }
    }
}
