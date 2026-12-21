package com.example.recruitment_service.integration;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class RestAuthHrClient implements AuthHrClient {
    private static final Logger log = LoggerFactory.getLogger(RestAuthHrClient.class);

    private final RestClient restClient;
    private final String internalServiceToken;

    @Autowired
    public RestAuthHrClient(
            @Value("${app.integrations.auth-service-url:${AUTH_SERVICE_URL:http://localhost:8081}}")
            String authServiceUrl,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}")
            String internalServiceToken) {
        this(createRestClient(authServiceUrl), internalServiceToken);
    }

    private static RestClient createRestClient(String authServiceUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        return RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(authServiceUrl)
                .build();
    }

    RestAuthHrClient(RestClient restClient) {
        this(restClient, "");
    }

    RestAuthHrClient(RestClient restClient, String internalServiceToken) {
        this.restClient = restClient;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Override
    public List<UUID> findActiveHrUserIdsByCompany(UUID companyId) {
        return findActiveHrAccountsByCompany(companyId).stream()
                .map(HrAccount::id)
                .distinct()
                .toList();
    }

    @Override
    public List<HrAccount> findActiveHrAccountsByCompany(UUID companyId) {
        if (companyId == null) {
            return List.of();
        }
        try {
            RestClient.RequestHeadersSpec<?> spec = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/auth/internal/hr-accounts")
                            .queryParam("companyId", companyId)
                            .build());
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            HrAccountsEnvelope envelope = spec
                    .retrieve()
                    .body(HrAccountsEnvelope.class);
            if (envelope == null || envelope.data() == null) {
                return List.of();
            }
            return envelope.data().stream()
                    .filter(item -> item.id() != null && !"LOCKED".equalsIgnoreCase(item.status()))
                    .map(item -> new HrAccount(item.id(), item.email()))
                    .toList();
        } catch (Exception ex) {
            log.warn("Failed to look up HR accounts for companyId={}: {}", companyId, ex.getMessage());
            return List.of();
        }
    }

    private record HrAccountsEnvelope(Boolean success, List<HrAccountItem> data) {
    }

    private record HrAccountItem(UUID id, String email, String status) {
    }
}
