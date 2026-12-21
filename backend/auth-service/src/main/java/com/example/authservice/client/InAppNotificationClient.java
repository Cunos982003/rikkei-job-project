package com.example.authservice.client;

import com.example.authservice.service.AsyncContextSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Component
public class InAppNotificationClient {

    private static final Logger log = LoggerFactory.getLogger(InAppNotificationClient.class);

    private final RestClient restClient;
    private final String internalServiceToken;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private Executor asyncExecutor;

    @Autowired(required = false)
    public void setAsyncExecutor(@Qualifier("authAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    @Autowired
    public InAppNotificationClient(
            @Value("${app.notification.base-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}") String baseUrl,
            @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        String resolved = StringUtils.hasText(baseUrl) ? baseUrl.trim().replaceAll("/+$", "") : "http://localhost:8087";
        this.restClient = RestClient.builder()
                .baseUrl(resolved)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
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
        if (userId == null) return;
        Runnable task = AsyncContextSupport.wrap(() ->
                sendNotification(userId, recipientRole, type, title, body, actionUrl, metadata, idempotencyKey));
        if (asyncExecutor != null) {
            CompletableFuture.runAsync(task, asyncExecutor);
        } else {
            CompletableFuture.runAsync(task);
        }
    }

    public void sendNotification(
            UUID userId,
            String recipientRole,
            String type,
            String title,
            String body,
            String actionUrl,
            Map<String, String> metadata,
            String idempotencyKey) {
        if (userId == null) return;
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("userId", userId.toString());
            if (StringUtils.hasText(recipientRole)) {
                payload.put("recipientRole", recipientRole.trim().toUpperCase(Locale.ROOT));
            }
            payload.put("type", StringUtils.hasText(type) ? type.trim().toUpperCase(Locale.ROOT) : "ACCOUNT_SECURITY");
            payload.put("title", title != null ? title : "Thông báo bảo mật tài khoản");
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
                    var spec = restClient.post()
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
            log.warn("Không gửi được thông báo in-app (userId={}, type={}): {}", userId, type, ex.getMessage());
        }
    }
}
