package com.example.profileservice.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.UUID;

@Slf4j
@Component
public class EvidenceServiceClient {

    private final RestClient restClient;
    private final String internalServiceToken;

    public EvidenceServiceClient(
            @Value("${app.integrations.evidence-service-url:${EVIDENCE_SERVICE_URL:http://localhost:8083}}") String baseUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    public void eraseUserEvidenceData(UUID userId) {
        if (userId == null) {
            return;
        }
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.delete()
                    .uri("/api/v1/profiles/internal/{userId}/erasure", userId)
                    .accept(MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(internalServiceToken)) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            spec.retrieve().toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Failed to erase evidence-service data for user {}: {}", userId, ex.getMessage());
        }
    }
}
