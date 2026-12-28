package com.example.profileservice.client;

import com.example.common.logging.TracingClientHttpRequestInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class ProfileNotificationClient {

    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_BACKOFF_MS = 150L;

    private final RestClient restClient;
    private final String internalServiceToken;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public ProfileNotificationClient(
            @Value("${app.integrations.notification-service-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}") String notificationServiceUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this(createRestClient(notificationServiceUrl), internalServiceToken);
    }

    ProfileNotificationClient(RestClient restClient, String internalServiceToken) {
        this.restClient = restClient;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    private static RestClient createRestClient(String notificationServiceUrl) {
        String normalizedBaseUrl = notificationServiceUrl != null && !notificationServiceUrl.isBlank()
                ? notificationServiceUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8087";
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        return RestClient.builder()
                .baseUrl(normalizedBaseUrl)
                .requestFactory(factory)
                .requestInterceptor(new TracingClientHttpRequestInterceptor())
                .build();
    }

    public void sendMentorEvaluationSubmitted(
            UUID candidateUserId,
            UUID evaluationId,
            String mentorName,
            String templateName,
            String periodLabel,
            Double averageScore,
            String context) {
        if (candidateUserId == null || evaluationId == null) {
            return;
        }
        String safeMentor = (mentorName != null && !mentorName.isBlank()) ? mentorName.trim() : "Mentor";
        String safeTemplate = (templateName != null && !templateName.isBlank()) ? templateName.trim() : "Khung năng lực";
        String periodSuffix = (periodLabel != null && !periodLabel.isBlank())
                ? " (" + periodLabel.trim() + ")"
                : "";
        String scoreSuffix = "";
        if (averageScore != null) {
            double avgFive = Math.round((averageScore / 20.0) * 100.0) / 100.0;
            scoreSuffix = String.format(Locale.ROOT, " — Điểm TB: %.2f/5 (%.1f/100)", avgFive, averageScore);
        }

        String title = "Bạn có kết quả đánh giá mới từ Mentor";
        String body = String.format(
                "%s vừa gửi phiếu đánh giá \"%s\"%s%s. Vào mục Kết quả đánh giá để xem chi tiết.",
                safeMentor, safeTemplate, periodSuffix, scoreSuffix);

        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("evaluationId", evaluationId.toString());
        metadata.put("templateName", safeTemplate);
        if (periodLabel != null && !periodLabel.isBlank()) {
            metadata.put("periodLabel", periodLabel.trim());
        }
        if (averageScore != null) {
            metadata.put("averageScore", String.valueOf(averageScore));
        }
        if (context != null && !context.isBlank()) {
            metadata.put("context", context.trim());
        }

        sendNotification(
                candidateUserId,
                "CANDIDATE",
                "MENTOR_EVALUATION_SUBMITTED",
                title,
                body,
                "/candidate/evaluations",
                metadata,
                "mentor-evaluation-submitted:" + evaluationId
        );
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

        if (internalServiceToken.isBlank()) {
            log.warn("Cannot send notification to userId={}, type={}: app.internal.service-token / INTERNAL_SERVICE_TOKEN is blank",
                    userId, type);
            return;
        }

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                restClient.post()
                        .uri("/api/v1/notifications/internal/send")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Internal-Service-Token", internalServiceToken)
                        .body(payload)
                        .retrieve()
                        .toBodilessEntity();
                return;
            } catch (RestClientResponseException ex) {
                boolean retryable = ex.getStatusCode().is5xxServerError();
                if (!retryable || attempt == MAX_ATTEMPTS) {
                    log.warn("Failed to deliver notification to userId={}, type={} (status={}, attempt={}/{}): {} body={}",
                            userId, type, ex.getStatusCode().value(), attempt, MAX_ATTEMPTS,
                            ex.getMessage(), ex.getResponseBodyAsString());
                    return;
                }
                sleepBeforeRetry(attempt);
            } catch (ResourceAccessException ex) {
                if (attempt == MAX_ATTEMPTS) {
                    log.warn("Failed to deliver notification to userId={}, type={} after {} attempts: {}",
                            userId, type, MAX_ATTEMPTS, ex.getMessage());
                    return;
                }
                sleepBeforeRetry(attempt);
            } catch (Exception ex) {
                log.warn("Failed to deliver notification to userId={}, type={}: {}",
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
