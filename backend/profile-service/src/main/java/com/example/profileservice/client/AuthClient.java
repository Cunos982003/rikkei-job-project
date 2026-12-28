package com.example.profileservice.client;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.dto.AuthUserDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Component
public class AuthClient {

    private static final Logger log = LoggerFactory.getLogger(AuthClient.class);

    private final WebClient webClient;

    public AuthClient(@Value("${app.auth.base-url:${AUTH_SERVICE_URL:http://auth-service:8081}}") String authBaseUrl) {
        this.webClient = WebClient.builder()
                .baseUrl(authBaseUrl)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, "application/json")
                .build();
    }

    public Mono<AuthUserDto> getUserById(UUID userId, String internalServiceToken) {
        String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        return webClient.get()
                .uri("/api/v1/auth/internal/users/{userId}", userId)
                .header("X-Internal-Service-Token", trimmedToken)
                .retrieve()
                .onStatus(HttpStatusCode::is4xxClientError, response ->
                        Mono.error(new AuthClientException("User not found: " + userId, response.statusCode())))
                .onStatus(HttpStatusCode::is5xxServerError, response ->
                        Mono.error(new AuthClientException("Auth service error", response.statusCode())))
                .bodyToMono(new ParameterizedTypeReference<ApiResponse<AuthUserDto>>() {})
                .timeout(Duration.ofSeconds(5))
                .mapNotNull(ApiResponse::data)
                .onErrorResume(e -> {
                    if (e instanceof AuthClientException) {
                        return Mono.error(e);
                    }
                    return Mono.error(new AuthClientException("Failed to fetch user: " + userId, e));
                });
    }

    public Map<UUID, AuthUserDto> getUsersByIds(Collection<UUID> userIds, String internalServiceToken) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> distinctIds = userIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (distinctIds.isEmpty()) {
            return Map.of();
        }
        String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        try {
            ApiResponse<List<AuthUserDto>> res = webClient.post()
                    .uri("/api/v1/auth/internal/users/batch")
                    .header("X-Internal-Service-Token", trimmedToken)
                    .bodyValue(distinctIds)
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<ApiResponse<List<AuthUserDto>>>() {})
                    .timeout(Duration.ofSeconds(5))
                    .block();
            if (res == null || res.data() == null) {
                return Map.of();
            }
            Map<UUID, AuthUserDto> result = new HashMap<>();
            for (AuthUserDto user : res.data()) {
                if (user != null && user.id() != null) {
                    result.put(user.id(), user);
                }
            }
            return result;
        } catch (Exception ex) {
            log.warn("Không lấy được thông tin batch người dùng từ auth-service ({} IDs): {}", distinctIds.size(), ex.getMessage());
            return Map.of();
        }
    }

    public List<UUID> listReviewerUserIds(String internalServiceToken) {
        String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        try {
            ApiResponse<List<UUID>> res = webClient.get()
                    .uri("/api/v1/auth/internal/users/reviewers")
                    .header("X-Internal-Service-Token", trimmedToken)
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<ApiResponse<List<UUID>>>() {})
                    .timeout(Duration.ofSeconds(3))
                    .block();
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    public List<UUID> listActiveHrUserIdsByCompany(UUID companyId, String internalServiceToken) {
        if (companyId == null) return List.of();
        String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        try {
            ApiResponse<List<Map<String, Object>>> res = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/auth/internal/hr-accounts")
                            .queryParam("companyId", companyId)
                            .build())
                    .header("X-Internal-Service-Token", trimmedToken)
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<ApiResponse<List<Map<String, Object>>>>() {})
                    .timeout(Duration.ofSeconds(3))
                    .block();
            if (res == null || res.data() == null) return List.of();
            return res.data().stream()
                    .filter(Objects::nonNull)
                    .filter(row -> row.get("lockedAt") == null)
                    .filter(row -> {
                        Object st = row.get("status");
                        if (st == null) return true;
                        String s = st.toString().trim();
                        return !"LOCKED".equalsIgnoreCase(s) && !"DELETED".equalsIgnoreCase(s) && !"INACTIVE".equalsIgnoreCase(s);
                    })
                    .map(row -> {
                        Object id = row.get("id");
                        if (id == null) return null;
                        try {
                            return UUID.fromString(id.toString());
                        } catch (IllegalArgumentException ex) {
                            return null;
                        }
                    })
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
        } catch (Exception ignored) {
            return List.of();
        }
    }

    public static class AuthClientException extends RuntimeException {
        private final HttpStatusCode statusCode;

        public AuthClientException(String message, HttpStatusCode statusCode) {
            super(message);
            this.statusCode = statusCode;
        }

        public AuthClientException(String message, Throwable cause) {
            super(message, cause);
            this.statusCode = null;
        }

        public HttpStatusCode getStatusCode() {
            return statusCode;
        }
    }
}
