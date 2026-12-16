package com.example.auditservice.client;

import com.example.auditservice.common.ApiResponse;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.UUID;

@Slf4j
@Component
public class AuthUserClient {

    private final RestClient restClient;

    public AuthUserClient(@Value("${app.auth.base-url:${AUTH_SERVICE_URL:http://localhost:8081}}") String authBaseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2500);
        this.restClient = RestClient.builder()
                .baseUrl(authBaseUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    public AuthUserSummary getUserById(UUID userId, String internalServiceToken, String authorizationHeader) {
        if (userId == null) {
            return null;
        }
        String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        String trimmedAuth = authorizationHeader != null ? authorizationHeader.trim() : "";
        if (trimmedToken.isEmpty() && trimmedAuth.isEmpty()) {
            return null;
        }

        RestClient.RequestHeadersSpec<?> request = restClient.get()
                .uri("/api/v1/auth/internal/users/{userId}", userId)
                .accept(MediaType.APPLICATION_JSON);

        if (!trimmedToken.isEmpty()) {
            request = request.header("X-Internal-Service-Token", trimmedToken);
        }
        if (!trimmedAuth.isEmpty()) {
            request = request.header("Authorization", trimmedAuth);
        }

        ApiResponse<AuthUserSummary> response = request
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return response != null ? response.data() : null;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AuthUserSummary(
            UUID id,
            String email,
            String fullName,
            String role
    ) {}
}
