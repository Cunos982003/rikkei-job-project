package com.example.recruitment_service.integration;

import java.util.*;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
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
    private final RestClient profileRestClient;
    private final UpstreamResilienceSupport resilience;
    private final String internalServiceToken;

    public RestUserClient(String authServiceUrl, UpstreamResilienceSupport resilience) {
        this(authServiceUrl, "", resilience);
    }

    public RestUserClient(String authServiceUrl, String internalServiceToken, UpstreamResilienceSupport resilience) {
        this(authServiceUrl, "http://localhost:8082", internalServiceToken, resilience);
    }

    @Autowired
    public RestUserClient(
            @Value("${app.integrations.auth-service-url:${AUTH_SERVICE_URL:http://localhost:8081}}") String authServiceUrl,
            @Value("${app.integrations.profile-service-url:${PROFILE_SERVICE_URL:http://localhost:8082}}") String profileServiceUrl,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken,
            UpstreamResilienceSupport resilience) {
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        this.restClient = UpstreamResilienceSupport.defaultRestClientBuilder(3000, 5000)
                .baseUrl(authServiceUrl)
                .requestInterceptor((request, body, execution) -> {
                    if (!this.internalServiceToken.isBlank()) {
                        request.getHeaders().set("X-Internal-Service-Token", this.internalServiceToken);
                    }
                    return execution.execute(request, body);
                })
                .build();
        this.profileRestClient = UpstreamResilienceSupport.defaultRestClientBuilder(3000, 5000)
                .baseUrl(profileServiceUrl)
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
        Set<UUID> seen = new LinkedHashSet<>();
        userIds.forEach(id -> {
            if (id != null && seen.add(id)) {
                ids.add(id);
            }
        });
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<UUID, String> profileNames = fetchCandidateNamesFromProfile(ids);
        Map<UUID, String> result = new HashMap<>();
        List<UUID> missingIds = new ArrayList<>();

        for (UUID userId : ids) {
            String profileName = profileNames.get(userId);
            if (profileName != null && !profileName.isBlank()) {
                result.put(userId, profileName);
            } else {
                missingIds.add(userId);
            }
        }

        if (!missingIds.isEmpty()) {
            Map<UUID, UserDto> batchUsers = fetchUsersBatchFromAuth(missingIds);
            for (UUID userId : missingIds) {
                UserDto user = batchUsers.get(userId);
                if (user != null && user.fullName() != null && !user.fullName().isBlank()) {
                    result.put(userId, user.fullName());
                } else if (user != null && user.email() != null && !user.email().isBlank()) {
                    result.put(userId, user.email());
                } else {
                    result.put(userId, "Không có tên");
                }
            }
        }

        return result;
    }

    private Map<UUID, UserDto> fetchUsersBatchFromAuth(List<UUID> missingIds) {
        Map<UUID, UserDto> resolved = new HashMap<>();
        int chunkSize = 200;
        for (int start = 0; start < missingIds.size(); start += chunkSize) {
            List<UUID> chunk = missingIds.subList(start, Math.min(start + chunkSize, missingIds.size()));
            try {
                UsersBatchResponse response = resilience.execute(
                        "auth-service",
                        () -> restClient.post()
                                .uri("/api/v1/auth/internal/users/batch")
                                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                                .body(chunk)
                                .retrieve()
                                .body(UsersBatchResponse.class),
                        () -> new ApiException(
                                HttpStatus.SERVICE_UNAVAILABLE,
                                "Dịch vụ xác thực tạm thời gián đoạn",
                                "SERVICE_UNAVAILABLE"));
                if (response != null && response.data() != null) {
                    for (UserDto user : response.data()) {
                        if (user != null && user.id() != null) {
                            resolved.put(user.id(), user);
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Batch user lookup failed for {} ids ({}), falling back to single lookup",
                        chunk.size(), ex.getMessage());
                for (UUID userId : chunk) {
                    try {
                        UserDto user = fetchUser(userId);
                        if (user != null) {
                            resolved.put(userId, user);
                        }
                    } catch (Exception singleEx) {
                        log.warn("Failed to fetch user {}: {}", userId, singleEx.getMessage());
                    }
                }
            }
        }
        return resolved;
    }

    private record UsersBatchResponse(
            boolean success,
            int statusCode,
            String message,
            List<UserDto> data,
            String timestamp) {}

    private Map<UUID, String> fetchCandidateNamesFromProfile(List<UUID> ids) {
        try {
            ProfileNamesResponse response = profileRestClient.post()
                    .uri("/api/v1/profiles/internal/batch-candidate-names")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .body(ids)
                    .retrieve()
                    .body(ProfileNamesResponse.class);
            if (response == null || response.data() == null) {
                return Collections.emptyMap();
            }
            Map<UUID, String> mapped = new HashMap<>();
            response.data().forEach((k, v) -> {
                if (k != null && v != null && !v.isBlank()) {
                    try {
                        mapped.put(UUID.fromString(k), v.trim());
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            });
            return mapped;
        } catch (Exception ex) {
            log.warn("Fallback profile name batch lookup failed: {}", ex.getMessage());
            return Collections.emptyMap();
        }
    }

    private record ProfileNamesResponse(boolean success, int statusCode, String message, Map<String, String> data) {}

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
        } catch (org.springframework.web.client.HttpClientErrorException.NotFound ex) {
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