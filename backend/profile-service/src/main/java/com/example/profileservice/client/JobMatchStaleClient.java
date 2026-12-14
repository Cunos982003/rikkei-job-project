package com.example.profileservice.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

/**
 * Thông báo cho job-service đánh dấu stale bộ đệm match_scores khi điểm kỹ năng ứng viên thay đổi (NT-16).
 */
@Slf4j
@Component
public class JobMatchStaleClient {

    private final RestClient restClient;
    private final String serviceKey;

    public JobMatchStaleClient(
            @Value("${JOB_SERVICE_URL:http://localhost:8085}") String jobServiceUrl,
            @Value("${app.lms.service-key:${LMS_SERVICE_KEY:dev-key}}") String serviceKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2000);
        this.restClient = RestClient.builder()
                .baseUrl(jobServiceUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.serviceKey = serviceKey;
    }

    public void markStaleForUser(UUID userId) {
        if (userId == null) return;
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.post()
                    .uri("/api/v1/jobs/internal/match-scores/mark-stale/{userId}", userId)
                    .header("X-Service-Key", serviceKey)
                    .accept(MediaType.APPLICATION_JSON);

            var attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes servletAttrs) {
                String auth = servletAttrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
                if (auth != null && !auth.isBlank()) {
                    spec = spec.header(HttpHeaders.AUTHORIZATION, auth);
                }
            }
            spec.retrieve().toBodilessEntity();
        } catch (Exception e) {
            log.debug("Không thể đánh dấu stale match_scores tại job-service cho userId={}: {}", userId, e.getMessage());
        }
    }
}
