package com.example.learningservice.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class LearningNotificationClient {

    private final RestClient restClient;
    private final String internalServiceToken;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExecutorService asyncExecutor = new ThreadPoolExecutor(
            1,
            2,
            60L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(200),
            r -> {
                Thread t = new Thread(r, "learning-notification-async");
                t.setDaemon(true);
                return t;
            });

    @Autowired
    public LearningNotificationClient(
            @Value("${app.integrations.notification-service-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}") String baseUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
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

    @PreDestroy
    void shutdownExecutor() {
        asyncExecutor.shutdown();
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
            payload.put("type", StringUtils.hasText(type) ? type.trim().toUpperCase(Locale.ROOT) : "LEARNING_MILESTONE");
            payload.put("title", title != null ? title : "Cập nhật lộ trình học tập");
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

            Map<String, String> mdcSnapshot = MDC.getCopyOfContextMap();
            try {
                asyncExecutor.execute(() -> {
                    Map<String, String> previous = MDC.getCopyOfContextMap();
                    try {
                        if (mdcSnapshot != null) {
                            MDC.setContextMap(mdcSnapshot);
                        } else {
                            MDC.clear();
                        }
                        postWithRetry(payload, userId, type);
                    } finally {
                        if (previous != null) {
                            MDC.setContextMap(previous);
                        } else {
                            MDC.clear();
                        }
                    }
                });
            } catch (RejectedExecutionException ex) {
                log.warn("Hàng đợi gửi thông báo học tập đã đầy, bỏ qua userId={}, type={}", userId, type);
            }
        } catch (Exception ex) {
            log.warn("Không gửi được thông báo học tập cho userId={}, type={}: {}", userId, type, ex.getMessage());
        }
    }

    private void postWithRetry(Map<String, Object> payload, UUID userId, String type) {
        try {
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
            log.warn("Không gửi được thông báo học tập cho userId={}, type={}: {}", userId, type, ex.getMessage());
        }
    }
}
