package com.example.profileservice.client;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.dto.AuthUserDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.UUID;

@Component
public class AuthClient {

    private final WebClient webClient;

    public AuthClient(@Value("${app.auth.base-url}") String authBaseUrl) {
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
                .mapNotNull(ApiResponse::data)
                .onErrorResume(e -> {
                    if (e instanceof AuthClientException) {
                        return Mono.error(e);
                    }
                    return Mono.error(new AuthClientException("Failed to fetch user: " + userId, e));
                });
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
