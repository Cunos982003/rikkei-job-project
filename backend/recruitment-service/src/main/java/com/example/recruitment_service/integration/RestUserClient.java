package com.example.recruitment_service.integration;

import java.util.*;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.example.recruitment_service.exception.ApiException;

@Component
public class RestUserClient implements UserClient {
    private static final Logger log = LoggerFactory.getLogger(RestUserClient.class);
    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String USER_ROLE_HEADER = "X-User-Role";
    private static final String AUTHORIZATION_HEADER = "Authorization";

    private final RestClient restClient;
    private final UpstreamResilienceSupport resilience;
    private final String internalServiceToken;

    public RestUserClient(String authServiceUrl, UpstreamResilienceSupport resilience) {
        this(authServiceUrl, "", resilience);
    }

    @Autowired
    public RestUserClient(
            @Value("${app.integrations.auth-service-url:${AUTH_SERVICE_URL:http://localhost:8081}}") String authServiceUrl,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken,
            UpstreamResilienceSupport resilience) {
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(authServiceUrl)
                .requestInterceptor((request, body, execution) -> {
                    if (!this.internalServiceToken.isBlank()) {
                        request.getHeaders().set("X-Internal-Service-Token", this.internalServiceToken);
                    }
                    return execution.execute(request, body);
                })
                .build();
        this.resilience = resilience;
    }

    @Override
    public Map<UUID, String> getUserNamesByIds(Iterable<UUID> userIds) {
        List<UUID> ids = new ArrayList<>();
        userIds.forEach(ids::add);
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<UUID, String> result = new HashMap<>();

        for (UUID userId : ids) {
            try {
                UserDto user = resilience.execute(
                        "auth-service",
                        () -> fetchUser(userId),
                        () -> new ApiException(
                                HttpStatus.SERVICE_UNAVAILABLE,
                                "Dịch vụ xác thực tạm thời gián đoạn",
                                "SERVICE_UNAVAILABLE"));
                if (user != null && user.fullName() != null && !user.fullName().isBlank()) {
                    result.put(userId, user.fullName());
                } else if (user != null && user.email() != null) {
                    result.put(userId, user.email());
                } else {
                    result.put(userId, "Không có tên");
                }
            } catch (Exception ex) {
                log.warn("Failed to fetch user {}: {}", userId, ex.getMessage());
                result.put(userId, "Không có tên");
            }
        }

        return result;
    }

    @Override
    public String getUserEmailById(UUID userId) {
        try {
            UserDto user = resilience.execute(
                    "auth-service",
                    () -> fetchUser(userId),
                    () -> new ApiException(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "Dịch vụ xác thực tạm thời gián đoạn",
                            "SERVICE_UNAVAILABLE"));
            return user != null ? user.email() : null;
        } catch (Exception ex) {
            log.warn("Failed to fetch user email {}: {}", userId, ex.getMessage());
            return null;
        }
    }

    private UserDto fetchUser(UUID userId) {
        try {
            UserServiceResponse response = restClient.get()
                    .uri("/api/v1/auth/internal/users/{userId}", userId)
                    .retrieve()
                    .body(UserServiceResponse.class);
            if (response != null && response.data() != null) {
                return response.data();
            }
            return null;
        } catch (Exception ex) {
            log.warn("Error fetching user {}: {}", userId, ex.getMessage());
            return null;
        }
    }

    private record UserServiceResponse(
            boolean success,
            int statusCode,
            String message,
            UserDto data,
            String timestamp) {}

    public record UserDto(
            UUID id,
            String email,
            String fullName,
            String role,
            String status) {}
}