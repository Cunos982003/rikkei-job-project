package com.example.recruitment_service.integration;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class RestAuthHrClient implements AuthHrClient {
    private static final Logger log = LoggerFactory.getLogger(RestAuthHrClient.class);

    private final RestClient restClient;

    @Autowired
    public RestAuthHrClient(
            @Value("${app.integrations.auth-service-url:${AUTH_SERVICE_URL:http://localhost:8081}}")
            String authServiceUrl) {
        this(RestClient.builder().baseUrl(authServiceUrl).build());
    }

    RestAuthHrClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Override
    public List<UUID> findActiveHrUserIdsByCompany(UUID companyId) {
        if (companyId == null) {
            return List.of();
        }
        try {
            HrAccountsEnvelope envelope = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/auth/internal/hr-accounts")
                            .queryParam("companyId", companyId)
                            .build())
                    .retrieve()
                    .body(HrAccountsEnvelope.class);
            if (envelope == null || envelope.data() == null) {
                return List.of();
            }
            return envelope.data().stream()
                    .filter(item -> item.id() != null && !"LOCKED".equalsIgnoreCase(item.status()))
                    .map(HrAccountItem::id)
                    .distinct()
                    .toList();
        } catch (Exception ex) {
            log.warn("Failed to look up HR accounts for companyId={}: {}", companyId, ex.getMessage());
            return List.of();
        }
    }

    private record HrAccountsEnvelope(Boolean success, List<HrAccountItem> data) {
    }

    private record HrAccountItem(UUID id, String status) {
    }
}
