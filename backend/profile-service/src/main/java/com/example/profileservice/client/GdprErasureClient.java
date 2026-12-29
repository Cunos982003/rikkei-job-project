package com.example.profileservice.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class GdprErasureClient {

    private final RestClient restClient;
    private final String internalServiceToken;
    private final String authServiceUrl;
    private final Map<String, String> downstreamErasureEndpoints;

    public GdprErasureClient(
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken,
            @Value("${app.integrations.auth-service-url:${app.auth.base-url:${AUTH_SERVICE_URL:http://localhost:8081}}}") String authServiceUrl,
            @Value("${app.integrations.assessment-service-url:${ASSESSMENT_SERVICE_URL:http://localhost:8084}}") String assessmentServiceUrl,
            @Value("${app.integrations.evidence-service-url:${EVIDENCE_SERVICE_URL:http://localhost:8083}}") String evidenceServiceUrl,
            @Value("${app.integrations.learning-service-url:${LEARNING_SERVICE_URL:http://localhost:8089}}") String learningServiceUrl,
            @Value("${app.integrations.job-service-url:${JOB_SERVICE_URL:http://localhost:8085}}") String jobServiceUrl,
            @Value("${app.integrations.recruitment-service-url:${RECRUITMENT_SERVICE_URL:http://localhost:8086}}") String recruitmentServiceUrl,
            @Value("${app.integrations.ai-career-service-url:${AI_CAREER_SERVICE_URL:http://localhost:8090}}") String aiCareerServiceUrl,
            @Value("${app.integrations.notification-service-url:${NOTIFICATION_SERVICE_URL:http://localhost:8087}}") String notificationServiceUrl,
            @Value("${app.integrations.audit-service-url:${AUDIT_SERVICE_URL:http://localhost:8088}}") String auditServiceUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(8000);
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        this.authServiceUrl = trimTrailingSlash(authServiceUrl);

        Map<String, String> endpoints = new LinkedHashMap<>();
        endpoints.put("assessment-service", trimTrailingSlash(assessmentServiceUrl) + "/api/v1/profiles/internal/{userId}/erasure");
        endpoints.put("evidence-service", trimTrailingSlash(evidenceServiceUrl) + "/api/v1/profiles/internal/{userId}/erasure");
        endpoints.put("learning-service", trimTrailingSlash(learningServiceUrl) + "/api/v1/learning/internal/{userId}/erasure");
        endpoints.put("job-service", trimTrailingSlash(jobServiceUrl) + "/api/v1/jobs/internal/{userId}/erasure");
        endpoints.put("recruitment-service", trimTrailingSlash(recruitmentServiceUrl) + "/api/v1/recruitments/internal/{userId}/erasure");
        endpoints.put("ai_career_service", trimTrailingSlash(aiCareerServiceUrl) + "/api/v1/ai/internal/{userId}/erasure");
        endpoints.put("notification-service", trimTrailingSlash(notificationServiceUrl) + "/api/v1/notifications/internal/{userId}/erasure");
        endpoints.put("audit-service", trimTrailingSlash(auditServiceUrl) + "/api/v1/audit/internal/{userId}/erasure");
        this.downstreamErasureEndpoints = endpoints;
    }

    public boolean eraseAuthAccount(UUID userId) {
        if (userId == null || authServiceUrl.isBlank()) {
            return false;
        }
        return invokeDelete("auth-service", authServiceUrl + "/api/v1/auth/internal/{userId}/erasure", userId);
    }

    public List<String> allDownstreamServiceNames() {
        List<String> all = new ArrayList<>();
        all.add("auth-service");
        all.addAll(downstreamErasureEndpoints.keySet());
        return all;
    }

    public boolean eraseDownstreamService(String serviceName, UUID userId) {
        if (userId == null || serviceName == null) {
            return false;
        }
        String endpoint = downstreamErasureEndpoints.get(serviceName);
        if (endpoint == null) {
            return true;
        }
        return invokeDelete(serviceName, endpoint, userId);
    }

    public List<String> eraseAllDownstream(UUID userId) {
        List<String> failed = new ArrayList<>();
        if (userId == null) {
            return failed;
        }
        for (Map.Entry<String, String> entry : downstreamErasureEndpoints.entrySet()) {
            if (!invokeDelete(entry.getKey(), entry.getValue(), userId)) {
                failed.add(entry.getKey());
            }
        }
        return failed;
    }

    private boolean invokeDelete(String serviceName, String uriTemplate, UUID userId) {
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.delete().uri(uriTemplate, userId);
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            spec.retrieve().toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.error("GDPR erasure call failed for service={} userId={}: {}", serviceName, userId, ex.getMessage());
            return false;
        }
    }

    private static String trimTrailingSlash(String url) {
        return url == null ? "" : url.trim().replaceAll("/+$", "");
    }
}
