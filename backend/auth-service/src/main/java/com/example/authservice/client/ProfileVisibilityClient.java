package com.example.authservice.client;

import com.example.authservice.service.AsyncContextSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Component
public class ProfileVisibilityClient {

    private static final Logger log = LoggerFactory.getLogger(ProfileVisibilityClient.class);

    private final RestClient restClient;
    private final String internalServiceToken;

    public ProfileVisibilityClient(
            @Value("${app.profile.base-url:${PROFILE_SERVICE_URL:http://localhost:8082}}") String profileBaseUrl,
            @Value("${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        String resolved = StringUtils.hasText(profileBaseUrl)
                ? profileBaseUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8082";
        this.restClient = RestClient.builder()
                .baseUrl(resolved)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    public void forcePrivateAsync(UUID userId, String reason) {
        if (userId == null) {
            return;
        }
        CompletableFuture.runAsync(AsyncContextSupport.wrap(() -> {
            try {
                RestClient.RequestBodySpec spec = restClient.post()
                        .uri("/api/v1/profiles/internal/{userId}/force-private", userId)
                        .contentType(MediaType.APPLICATION_JSON);
                if (StringUtils.hasText(internalServiceToken)) {
                    spec = spec.header("X-Internal-Service-Token", internalServiceToken);
                }
                spec.body(Map.of("reason", reason != null ? reason : "AUTH_LIFECYCLE_CHANGE"))
                        .retrieve()
                        .toBodilessEntity();
            } catch (Exception ex) {
                log.warn("Không đồng bộ được force-private sang profile-service cho userId={}: {}", userId, ex.getMessage());
            }
        }));
    }
}
