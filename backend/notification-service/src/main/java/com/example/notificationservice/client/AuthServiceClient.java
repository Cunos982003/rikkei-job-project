package com.example.notificationservice.client;

import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Component
public class AuthServiceClient {

    private final RestClient restClient;
    private final String internalServiceToken;

    @Autowired
    public AuthServiceClient(
            @Value("${app.auth-service.base-url:http://localhost:8081}") String authServiceBaseUrl,
            @Value("${app.internal-service-token:}") String internalServiceToken) {
        this(createRestClient(authServiceBaseUrl), internalServiceToken);
    }

    AuthServiceClient(RestClient restClient, String internalServiceToken) {
        this.restClient = restClient;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    private static RestClient createRestClient(String authServiceBaseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(3000));
        factory.setReadTimeout(Duration.ofMillis(5000));
        return RestClient.builder()
                .baseUrl(authServiceBaseUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    public UserCountResponse getUserCountsByRoles(Set<String> roles) {
        String rolesParam = String.join(",", roles);
        UserCountEnvelope envelope = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/auth/internal/user-counts-by-roles")
                        .queryParam("roles", rolesParam)
                        .build())
                .header("X-Internal-Service-Token", internalServiceToken)
                .retrieve()
                .body(UserCountEnvelope.class);
        if (envelope == null || envelope.data() == null) {
            throw new IllegalStateException("Phản hồi rỗng từ auth-service khi thống kê người nhận");
        }
        return envelope.data();
    }

    public List<String> getUserIdsByRoles(Set<String> roles) {
        String rolesParam = String.join(",", roles);
        UserIdsEnvelope envelope = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/auth/internal/user-ids-by-roles")
                        .queryParam("roles", rolesParam)
                        .build())
                .header("X-Internal-Service-Token", internalServiceToken)
                .retrieve()
                .body(UserIdsEnvelope.class);
        return envelope != null && envelope.data() != null ? envelope.data() : List.of();
    }

    public List<ActiveUserRecipient> getActiveUsersByRoles(Set<String> roles) {
        String rolesParam = String.join(",", roles);
        ActiveUsersEnvelope envelope = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/auth/internal/active-users-by-roles")
                        .queryParam("roles", rolesParam)
                        .build())
                .header("X-Internal-Service-Token", internalServiceToken)
                .retrieve()
                .body(ActiveUsersEnvelope.class);
        return envelope != null && envelope.data() != null ? envelope.data() : List.of();
    }

    public List<ActiveUserRecipient> getActiveUsersByRolesPage(Set<String> roles, int page, int size) {
        String rolesParam = String.join(",", roles);
        int safePage = Math.max(0, page);
        int safeSize = Math.min(1000, Math.max(1, size));
        ActiveUsersEnvelope envelope = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/auth/internal/active-users-by-roles")
                        .queryParam("roles", rolesParam)
                        .queryParam("page", safePage)
                        .queryParam("size", safeSize)
                        .build())
                .header("X-Internal-Service-Token", internalServiceToken)
                .retrieve()
                .body(ActiveUsersEnvelope.class);
        return envelope != null && envelope.data() != null ? envelope.data() : List.of();
    }

    @lombok.Data
    @Builder
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class UserCountResponse {
        private long total;
        private Map<String, Long> byRole;
    }

    public record ActiveUserRecipient(String userId, String role) {
    }

    private record UserCountEnvelope(Boolean success, UserCountResponse data) {
    }

    private record UserIdsEnvelope(Boolean success, List<String> data) {
    }

    private record ActiveUsersEnvelope(Boolean success, List<ActiveUserRecipient> data) {
    }
}
