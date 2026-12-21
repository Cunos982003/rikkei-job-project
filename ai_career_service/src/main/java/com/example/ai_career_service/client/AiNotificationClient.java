package com.example.ai_career_service.client;

import com.example.common.logging.TracingClientHttpRequestInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.context.Context;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Slf4j
@Component
public class AiNotificationClient {

    private final RestClient notificationClient;
    private final RestClient authClient;
    private final String internalServiceToken;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "ai-notif-worker");
        t.setDaemon(true);
        return t;
    });

    @Autowired
    public AiNotificationClient(
            @Value("${app.integrations.notification-service-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}")
                    String notificationServiceUrl,
            @Value("${app.integrations.auth-service-url:${AUTH_SERVICE_URL:http://localhost:8081}}")
                    String authServiceUrl,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}")
                    String internalServiceToken) {
        SimpleClientHttpRequestFactory notifFactory = new SimpleClientHttpRequestFactory();
        notifFactory.setConnectTimeout(2000);
        notifFactory.setReadTimeout(4000);
        String notifBase = StringUtils.hasText(notificationServiceUrl)
                ? notificationServiceUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8087";
        this.notificationClient = RestClient.builder()
                .baseUrl(notifBase)
                .requestFactory(notifFactory)
                .requestInterceptor(new TracingClientHttpRequestInterceptor())
                .build();

        SimpleClientHttpRequestFactory authFactory = new SimpleClientHttpRequestFactory();
        authFactory.setConnectTimeout(2000);
        authFactory.setReadTimeout(4000);
        String authBase = StringUtils.hasText(authServiceUrl)
                ? authServiceUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8081";
        this.authClient = RestClient.builder()
                .baseUrl(authBase)
                .requestFactory(authFactory)
                .requestInterceptor(new TracingClientHttpRequestInterceptor())
                .build();

        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
    }

    public void sendNotificationAsync(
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
        submitWithContext(() -> sendNotificationSync(
                userId, recipientRole, type, title, body, actionUrl, metadata, idempotencyKey));
    }

    public void notifyAdminsAsync(
            UUID excludeActorId,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, String> metadata,
            String idempotencyPrefix) {
        submitWithContext(() -> {
            List<UUID> adminIds = fetchActiveAdminIds();
            for (UUID adminId : adminIds) {
                if (adminId == null || adminId.equals(excludeActorId)) {
                    continue;
                }
                String key = StringUtils.hasText(idempotencyPrefix)
                        ? idempotencyPrefix.trim() + ":" + adminId
                        : null;
                sendNotificationSync(adminId, "ADMIN", type, title, body, actionUrl, metadata, key);
            }
        });
    }

    private void submitWithContext(Runnable task) {
        Map<String, String> mdcContext = MDC.getCopyOfContextMap();
        Runnable otelWrapped = Context.current().wrap(() -> {
            Map<String, String> previous = MDC.getCopyOfContextMap();
            if (mdcContext != null) {
                MDC.setContextMap(mdcContext);
            } else {
                MDC.clear();
            }
            try {
                task.run();
            } catch (Exception ex) {
                log.warn("Lỗi bất đồng bộ khi gửi thông báo AI: {}", ex.getMessage());
            } finally {
                if (previous != null) {
                    MDC.setContextMap(previous);
                } else {
                    MDC.clear();
                }
            }
        });
        try {
            executor.execute(otelWrapped);
        } catch (Exception ex) {
            log.warn("Không thể lập lịch gửi thông báo AI: {}", ex.getMessage());
        }
    }

    private List<UUID> fetchActiveAdminIds() {
        try {
            RestClient.RequestHeadersSpec<?> spec = authClient.get()
                    .uri("/api/v1/auth/internal/users/admins");
            if (StringUtils.hasText(internalServiceToken)) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            Map<String, Object> response = spec.retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});
            if (response == null || !(response.get("data") instanceof List<?> rawList)) {
                return List.of();
            }
            List<UUID> ids = new ArrayList<>();
            for (Object item : rawList) {
                if (item == null) {
                    continue;
                }
                try {
                    ids.add(UUID.fromString(item.toString().trim()));
                } catch (IllegalArgumentException ignored) {
                    // skip malformed entry
                }
            }
            return ids;
        } catch (Exception ex) {
            log.warn("Không thể tải danh sách ADMIN từ auth-service để gửi cảnh báo AI: {}", ex.getMessage());
            return List.of();
        }
    }

    private void sendNotificationSync(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, String> metadata,
            String idempotencyKey) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("userId", userId.toString());
            if (StringUtils.hasText(recipientRole)) {
                payload.put("recipientRole", recipientRole.trim().toUpperCase(Locale.ROOT));
            }
            payload.put("type", StringUtils.hasText(type) ? type.trim().toUpperCase(Locale.ROOT) : "AI_ALERT");
            payload.put("title", title != null ? title : "Thông báo hệ thống AI");
            payload.put("body", body != null ? body : "");
            if (StringUtils.hasText(actionUrl)) {
                payload.put("actionUrl", actionUrl.trim());
            }
            if (metadata != null && !metadata.isEmpty()) {
                payload.put("metadata", objectMapper.writeValueAsString(metadata));
            }
            if (StringUtils.hasText(idempotencyKey)) {
                payload.put("idempotencyKey", idempotencyKey.trim());
            }

            long[] backoffMs = {150L, 350L};
            for (int attempt = 1; attempt <= 3; attempt++) {
                try {
                    RestClient.RequestBodySpec spec = notificationClient.post()
                            .uri("/api/v1/notifications/internal/send")
                            .contentType(MediaType.APPLICATION_JSON);
                    if (StringUtils.hasText(internalServiceToken)) {
                        spec = spec.header("X-Internal-Service-Token", internalServiceToken);
                    }
                    spec.body(payload).retrieve().toBodilessEntity();
                    return;
                } catch (HttpClientErrorException e) {
                    throw e;
                } catch (RuntimeException e) {
                    if (attempt == 3) {
                        throw e;
                    }
                    try {
                        Thread.sleep(backoffMs[attempt - 1]);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo AI cho userId={}, type={}: {}", userId, type, ex.getMessage());
        }
    }
}
