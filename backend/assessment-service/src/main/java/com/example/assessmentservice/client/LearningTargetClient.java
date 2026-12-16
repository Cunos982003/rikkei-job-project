package com.example.assessmentservice.client;

import com.example.assessmentservice.common.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
public class LearningTargetClient {

    private final RestClient restClient;

    @Autowired
    public LearningTargetClient(
            @Value("${app.learning.base-url:${LEARNING_SERVICE_URL:http://localhost:8089}}") String learningServiceUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2500);
        this.restClient = RestClient.builder()
                .baseUrl(learningServiceUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    LearningTargetClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public record CandidateTargetSummary(
            UUID userId,
            String targetType,
            UUID positionId,
            String jobId,
            String targetName
    ) {
    }

    public Optional<CandidateTargetSummary> getCurrentTarget(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri("/api/v1/me/target")
                    .header("X-User-Id", userId.toString())
                    .header("X-User-Role", "CANDIDATE")
                    .accept(MediaType.APPLICATION_JSON);

            var attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes servletAttrs) {
                String auth = servletAttrs.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
                if (auth != null && !auth.isBlank()) {
                    spec = spec.header(HttpHeaders.AUTHORIZATION, auth);
                }
            }

            ApiResponse<CandidateTargetSummary> response = spec.retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (response != null && response.data() != null) {
                return Optional.of(response.data());
            }
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("Không thể tải mục tiêu DT-01 từ learning-service, dùng khung mặc định: {}", ex.getMessage());
            return Optional.empty();
        }
    }
}
