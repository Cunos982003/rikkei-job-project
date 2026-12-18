package com.example.learningservice.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Tra cứu lmsUserId thực của ứng viên từ auth-service qua endpoint nội bộ.
 */
@Slf4j
@Component
public class AuthServiceClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String internalServiceToken;

    @Autowired
    public AuthServiceClient(
            RestClient.Builder restClientBuilder,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Value("${app.integrations.auth-service-url:${AUTH_SERVICE_URL:http://localhost:8081}}") String authServiceUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        String resolvedUrl = authServiceUrl != null && !authServiceUrl.isBlank()
                ? authServiceUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8081";
        this.restClient = restClientBuilder
                .baseUrl(resolvedUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    AuthServiceClient(RestClient restClient, ObjectMapper objectMapper, String internalServiceToken) {
        this.restClient = restClient;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public Optional<String> resolveLmsUserId(UUID userId) {
        if (userId == null || internalServiceToken.isBlank()) {
            return Optional.empty();
        }
        try {
            String raw = restClient.get()
                    .uri("/api/v1/auth/internal/users/{userId}", userId)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .retrieve()
                    .body(String.class);
            if (raw == null || raw.isBlank()) {
                return Optional.empty();
            }
            JsonNode root = objectMapper.readTree(raw);
            JsonNode data = root.has("data") && !root.get("data").isNull() ? root.get("data") : root;
            if (data != null && data.hasNonNull("lmsUserId")) {
                String lmsId = data.get("lmsUserId").asText();
                if (lmsId != null && !lmsId.isBlank()) {
                    return Optional.of(lmsId.trim());
                }
            }
        } catch (Exception ex) {
            log.debug("Không thể tra cứu lmsUserId từ auth-service cho userId={}: {}", userId, ex.getMessage());
        }
        return Optional.empty();
    }
}
