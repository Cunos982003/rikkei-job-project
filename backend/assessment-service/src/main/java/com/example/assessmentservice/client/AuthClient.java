package com.example.assessmentservice.client;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.AuthUserDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

@Slf4j
@Component
public class AuthClient {

    private final RestClient restClient;

    public AuthClient(@Value("${app.auth.base-url:${AUTH_SERVICE_URL:http://localhost:8081}}") String authBaseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        this.restClient = RestClient.builder()
                .baseUrl(authBaseUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    public AuthUserDto getUserById(UUID userId, String internalServiceToken) {
        return getUserById(userId, internalServiceToken, null);
    }

    public AuthUserDto getUserById(UUID userId, String internalServiceToken, String authorizationHeader) {
        if (userId == null) {
            return null;
        }
        String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        String trimmedAuth = authorizationHeader != null ? authorizationHeader.trim() : "";

        RestClient.RequestHeadersSpec<?> request = restClient.get()
                .uri("/api/v1/auth/internal/users/{userId}", userId)
                .accept(MediaType.APPLICATION_JSON);

        if (!trimmedToken.isEmpty()) {
            request = request.header("X-Internal-Service-Token", trimmedToken);
        }
        if (!trimmedAuth.isEmpty()) {
            request = request.header("Authorization", trimmedAuth);
        }

        ApiResponse<AuthUserDto> response = request
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return response != null ? response.data() : null;
    }

    public List<UUID> searchUserIds(String keyword, String internalServiceToken, String authorizationHeader) {
        String trimmedKeyword = keyword != null ? keyword.trim() : "";
        if (trimmedKeyword.isEmpty()) {
            return List.of();
        }
        String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        String trimmedAuth = authorizationHeader != null ? authorizationHeader.trim() : "";
        RestClient.RequestHeadersSpec<?> request = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/auth/internal/users/search-ids")
                        .queryParam("keyword", trimmedKeyword)
                        .build())
                .accept(MediaType.APPLICATION_JSON);
        if (!trimmedToken.isEmpty()) {
            request = request.header("X-Internal-Service-Token", trimmedToken);
        }
        if (!trimmedAuth.isEmpty()) {
            request = request.header("Authorization", trimmedAuth);
        }
        ApiResponse<List<UUID>> response = request
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return (response != null && response.data() != null)
                ? response.data().stream().filter(id -> id != null).distinct().toList()
                : List.of();
    }

    public List<UUID> listActiveMentorIds(String internalServiceToken) {
        try {
            String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
            RestClient.RequestHeadersSpec<?> request = restClient.get()
                    .uri("/api/v1/auth/internal/users/mentors")
                    .accept(MediaType.APPLICATION_JSON);
            if (!trimmedToken.isEmpty()) {
                request = request.header("X-Internal-Service-Token", trimmedToken);
            }
            ApiResponse<List<AuthUserDto>> response = request
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            if (response == null || response.data() == null) {
                return List.of();
            }
            return response.data().stream()
                    .map(AuthUserDto::id)
                    .filter(id -> id != null)
                    .distinct()
                    .toList();
        } catch (Exception ex) {
            log.warn("Không thể tải danh sách Mentor từ auth-service: {}", ex.getMessage());
            return List.of();
        }
    }
}
