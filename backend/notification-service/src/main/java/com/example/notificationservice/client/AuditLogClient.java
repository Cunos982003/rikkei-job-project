package com.example.notificationservice.client;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * HTTP client ghi nhận sự kiện audit log sang {@code audit-service}.
 * Lỗi khi gọi audit-service không làm gián đoạn luồng tạo thông báo.
 */
@Slf4j
@Component
public class AuditLogClient {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";

    private final RestClient restClient;
    private final String internalServiceToken;

    public AuditLogClient(
            @Value("${app.audit.base-url:http://localhost:8088}") String auditBaseUrl,
            @Value("${app.internal-service-token:}") String internalServiceToken) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(2000));
        requestFactory.setReadTimeout(Duration.ofMillis(3000));
        this.restClient = RestClient.builder()
                .baseUrl(auditBaseUrl)
                .requestFactory(requestFactory)
                .build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    public void recordSystemAnnouncementSent(
            UUID notificationId,
            String recipientUserId,
            String title,
            String recipientRole) {
        try {
            Map<String, Object> metadata = new LinkedHashMap<>();
            if (recipientUserId != null && !recipientUserId.isBlank()) {
                metadata.put("recipientUserId", recipientUserId);
            }
            if (title != null && !title.isBlank()) {
                metadata.put("title", title);
            }
            if (recipientRole != null && !recipientRole.isBlank()) {
                metadata.put("recipientRole", recipientRole);
            }

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("action", "SYSTEM_ANNOUNCEMENT_SENT");
            payload.put("actorType", "SYSTEM");
            payload.put("targetType", "NOTIFICATION");
            payload.put("targetId", notificationId != null ? notificationId.toString() : null);
            payload.put("sourceService", "notification-service");
            payload.put("summary", "Đã gửi thông báo hệ thống"
                    + (title != null && !title.isBlank() ? ": " + title : ""));
            payload.put("metadata", metadata);

            RestClient.RequestBodySpec spec = restClient.post()
                    .uri("/internal/audit-logs")
                    .contentType(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec = spec.header(INTERNAL_TOKEN_HEADER, internalServiceToken);
            }
            spec.body(payload).retrieve().toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Không thể ghi audit log SYSTEM_ANNOUNCEMENT_SENT sang audit-service: {}", ex.getMessage());
        }
    }
}
