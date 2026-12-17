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
        this.restClient = RestClient.builder().requestFactory(factory).baseUrl(baseUrl).build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public void sendInAppNotification(
            UUID userId,
            String title,
            String body,
            String actionUrl,
            Map<String, Object> metadata
    ) {
        if (userId == null) return;
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("userId", userId.toString());
            payload.put("type", "SYSTEM_ANNOUNCEMENT");
            payload.put("title", title);
            payload.put("body", body);
            if (actionUrl != null && !actionUrl.isBlank()) {
                payload.put("actionUrl", actionUrl);
            }
            if (metadata != null && !metadata.isEmpty()) {
                payload.put("metadata", objectMapper.writeValueAsString(metadata));
            }

            var spec = restClient.post()
                    .uri("/api/v1/notifications/internal/send")
                    .contentType(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            spec.body(payload).retrieve().toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Không thể gửi thông báo in-app tới userId={}: {}", userId, ex.getMessage());
        }
    }
}
