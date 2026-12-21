package com.example.evidenceservice.service;

import com.example.evidenceservice.common.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Component
public class AuthServiceClient {

    public record UserSummary(UUID id, String email, String fullName, String role) {
    }

    private final RestClient restClient;
    private final String internalServiceToken;

    public AuthServiceClient(
            @Value("${app.auth.base-url:${AUTH_SERVICE_URL:http://localhost:8081}}") String authBaseUrl,
            @Value("${app.internal.service-token:${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(authBaseUrl)
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public Optional<UserSummary> findById(UUID userId) {
        if (userId == null)
            return Optional.empty();
        try {
            ApiResponse<UserSummary> res = withInternalToken(
                    restClient.get().uri("/api/v1/auth/internal/users/{userId}", userId)).retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });
            return Optional.ofNullable(res != null ? res.data() : null);
        } catch (Exception ex) {
            log.warn("Không thể tra cứu user {} từ auth-service: {}", userId, ex.getMessage());
            return Optional.empty();
        }
    }

    public Optional<UserSummary> findByIdOrThrowOnFailure(UUID userId) {
        if (userId == null)
            return Optional.empty();
        try {
            ApiResponse<UserSummary> res = withInternalToken(
                    restClient.get().uri("/api/v1/auth/internal/users/{userId}", userId)).retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });
            return Optional.ofNullable(res != null ? res.data() : null);
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("Không thể xác thực user {} từ auth-service: {}", userId, ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không thể xác thực tài khoản học viên thay thế từ auth-service, vui lòng thử lại sau");
        }
    }

    public Optional<UserSummary> findByEmail(String email) {
        if (email == null || email.isBlank())
            return Optional.empty();
        try {
            ApiResponse<UserSummary> res = withInternalToken(
                    restClient.get().uri(uriBuilder -> uriBuilder
                            .path("/api/v1/auth/internal/users/by-email")
                            .queryParam("email", email.trim())
                            .build()))
                    .retrieve().body(new ParameterizedTypeReference<>() {
                    });
            return Optional.ofNullable(res != null ? res.data() : null);
        } catch (Exception ex) {
            log.warn("Không thể tra cứu email {} từ auth-service: {}", email, ex.getMessage());
            return Optional.empty();
        }
    }

    public List<UserSummary> listMentors(String keyword) {
        try {
            ApiResponse<List<UserSummary>> res = withInternalToken(
                    restClient.get().uri(uriBuilder -> {
                        var builder = uriBuilder.path("/api/v1/auth/internal/users/mentors");
                        if (keyword != null && !keyword.isBlank()) {
                            builder.queryParam("q", keyword.trim());
                        }
                        return builder.build();
                    })).retrieve().body(new ParameterizedTypeReference<>() {
                    });
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Không thể lấy danh sách mentor từ auth-service: {}", ex.getMessage());
            return List.of();
        }
    }

    public List<UUID> listAdminIds() {
        try {
            ApiResponse<List<UUID>> res = withInternalToken(
                    restClient.get().uri("/api/v1/auth/internal/users/admins")).retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Không thể lấy danh sách admin từ auth-service: {}", ex.getMessage());
            return List.of();
        }
    }

    public List<UUID> listReviewerIds() {
        try {
            ApiResponse<List<UUID>> res = withInternalToken(
                    restClient.get().uri("/api/v1/auth/internal/users/reviewers")).retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });
            if (res != null && res.data() != null && !res.data().isEmpty()) {
                return res.data();
            }
        } catch (Exception ex) {
            log.warn("Không thể lấy danh sách Staff/Admin từ auth-service: {}", ex.getMessage());
        }
        return listAdminIds();
    }

    public boolean lockViolatingUser(UUID userId, String reason, UUID actorId) {
        if (userId == null)
            return false;
        try {
            Map<String, String> body = new LinkedHashMap<>();
            body.put("reason", reason != null && !reason.isBlank() ? reason.trim() : "Khóa tài khoản do vi phạm");
            if (actorId != null) {
                body.put("actorId", actorId.toString());
            }
            var spec = restClient.post()
                    .uri("/api/v1/auth/internal/users/{id}/lock", userId)
                    .contentType(MediaType.APPLICATION_JSON);
            if (!internalServiceToken.isBlank()) {
                spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            spec.body(body)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.warn("Không thể tự động khóa tài khoản vi phạm userId={}: {}", userId, ex.getMessage());
            return false;
        }
    }

    private RestClient.RequestHeadersSpec<?> withInternalToken(RestClient.RequestHeadersSpec<?> spec) {
        RestClient.RequestHeadersSpec<?> updated = spec.accept(MediaType.APPLICATION_JSON);
        if (!internalServiceToken.isBlank()) {
            updated = updated.header("X-Internal-Service-Token", internalServiceToken);
        }
        return updated;
    }
}
