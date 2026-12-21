package com.example.auditservice.client;

import com.example.auditservice.common.ApiResponse;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

@Slf4j
@Component
public class AuthUserClient {

    private static final long CACHE_TTL_MS = Duration.ofMinutes(5).toMillis();
    private static final long NEGATIVE_CACHE_TTL_MS = Duration.ofMinutes(1).toMillis();
    static final int MAX_CACHE_ENTRIES = 500;
    private static final int MAX_BATCH_SIZE = 100;

    private record CachedUser(AuthUserSummary summary, long expiresAtMillis) {}

    private final RestClient restClient;
    private final Map<UUID, CachedUser> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_CACHE_ENTRIES, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, CachedUser> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            }
    );

    @Autowired
    public AuthUserClient(@Value("${app.auth.base-url:${AUTH_SERVICE_URL:http://localhost:8081}}") String authBaseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2500);
        this.restClient = RestClient.builder()
                .baseUrl(authBaseUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    AuthUserClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public AuthUserSummary getUserById(UUID userId, String internalServiceToken, String authorizationHeader) {
        if (userId == null) {
            return null;
        }
        String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        String trimmedAuth = authorizationHeader != null ? authorizationHeader.trim() : "";
        if (trimmedToken.isEmpty() && trimmedAuth.isEmpty()) {
            return null;
        }

        long now = System.currentTimeMillis();
        CachedUser cached = getCachedEntry(userId, now);
        if (cached != null) {
            return cached.summary();
        }

        RestClient.RequestHeadersSpec<?> request = restClient.get()
                .uri("/api/v1/auth/internal/users/{userId}", userId)
                .accept(MediaType.APPLICATION_JSON);

        if (!trimmedToken.isEmpty()) {
            request = request.header("X-Internal-Service-Token", trimmedToken);
        }
        if (!trimmedAuth.isEmpty()) {
            request = request.header("Authorization", trimmedAuth);
        }

        try {
            ApiResponse<AuthUserSummary> response = request
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            AuthUserSummary summary = response != null ? response.data() : null;
            putCachedEntry(userId, summary, now, summary != null ? CACHE_TTL_MS : NEGATIVE_CACHE_TTL_MS);
            return summary;
        } catch (HttpClientErrorException.NotFound ex) {
            putCachedEntry(userId, null, now, NEGATIVE_CACHE_TTL_MS);
            return null;
        }
    }

    public Map<UUID, AuthUserSummary> getUsersByIds(
            Collection<UUID> userIds,
            String internalServiceToken,
            String authorizationHeader,
            ExecutorService executor) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        String trimmedToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        String trimmedAuth = authorizationHeader != null ? authorizationHeader.trim() : "";
        if (trimmedToken.isEmpty() && trimmedAuth.isEmpty()) {
            return Map.of();
        }

        long now = System.currentTimeMillis();
        Map<UUID, AuthUserSummary> resolved = new HashMap<>();
        List<UUID> missingIds = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (UUID id : userIds) {
            if (id == null || !seen.add(id)) {
                continue;
            }
            CachedUser cached = getCachedEntry(id, now);
            if (cached != null) {
                if (cached.summary() != null) {
                    resolved.put(id, cached.summary());
                }
            } else {
                missingIds.add(id);
            }
        }
        if (missingIds.isEmpty()) {
            return resolved;
        }

        List<List<UUID>> chunks = new ArrayList<>();
        for (int i = 0; i < missingIds.size(); i += MAX_BATCH_SIZE) {
            chunks.add(missingIds.subList(i, Math.min(i + MAX_BATCH_SIZE, missingIds.size())));
        }

        if (executor != null && chunks.size() > 1) {
            Map<String, String> mdcSnapshot = MDC.getCopyOfContextMap();
            List<CompletableFuture<Map<UUID, AuthUserSummary>>> futures = chunks.stream()
                    .map(chunk -> CompletableFuture.supplyAsync(() -> {
                        Map<String, String> previous = MDC.getCopyOfContextMap();
                        try {
                            if (mdcSnapshot != null) {
                                MDC.setContextMap(mdcSnapshot);
                            } else {
                                MDC.clear();
                            }
                            return fetchBatchChunk(chunk, trimmedToken, trimmedAuth);
                        } finally {
                            if (previous != null) {
                                MDC.setContextMap(previous);
                            } else {
                                MDC.clear();
                            }
                        }
                    }, executor))
                    .toList();
            for (CompletableFuture<Map<UUID, AuthUserSummary>> future : futures) {
                try {
                    resolved.putAll(future.join());
                } catch (Exception ex) {
                    log.debug("Batch actor lookup failed: {}", ex.getMessage());
                }
            }
        } else {
            for (List<UUID> chunk : chunks) {
                resolved.putAll(fetchBatchChunk(chunk, trimmedToken, trimmedAuth));
            }
        }
        return resolved;
    }

    private Map<UUID, AuthUserSummary> fetchBatchChunk(List<UUID> chunk, String trimmedToken, String trimmedAuth) {
        long now = System.currentTimeMillis();
        Map<UUID, AuthUserSummary> result = new HashMap<>();
        try {
            RestClient.RequestBodySpec spec = restClient.post()
                    .uri("/api/v1/auth/internal/users/batch")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON);
            if (!trimmedToken.isEmpty()) {
                spec = spec.header("X-Internal-Service-Token", trimmedToken);
            }
            if (!trimmedAuth.isEmpty()) {
                spec = spec.header("Authorization", trimmedAuth);
            }
            ApiResponse<List<AuthUserSummary>> response = spec
                    .body(chunk)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            List<AuthUserSummary> items = response != null && response.data() != null ? response.data() : List.of();
            Set<UUID> foundIds = new HashSet<>();
            for (AuthUserSummary summary : items) {
                if (summary != null && summary.id() != null) {
                    foundIds.add(summary.id());
                    putCachedEntry(summary.id(), summary, now, CACHE_TTL_MS);
                    result.put(summary.id(), summary);
                }
            }
            for (UUID requestedId : chunk) {
                if (!foundIds.contains(requestedId)) {
                    putCachedEntry(requestedId, null, now, NEGATIVE_CACHE_TTL_MS);
                }
            }
            return result;
        } catch (Exception ex) {
            log.debug("Batch actor lookup failed for {} ids, skipping batch: {}", chunk.size(), ex.getMessage());
            return result;
        }
    }

    private CachedUser getCachedEntry(UUID userId, long nowMillis) {
        synchronized (cache) {
            CachedUser cached = cache.get(userId);
            if (cached == null) {
                return null;
            }
            if (cached.expiresAtMillis() > nowMillis) {
                return cached;
            }
            cache.remove(userId);
            return null;
        }
    }

    private void putCachedEntry(UUID userId, AuthUserSummary summary, long nowMillis, long ttlMillis) {
        synchronized (cache) {
            cache.put(userId, new CachedUser(summary, nowMillis + ttlMillis));
        }
    }

    int cacheSize() {
        synchronized (cache) {
            return cache.size();
        }
    }

    public void evictUser(UUID userId) {
        if (userId != null) {
            cache.remove(userId);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AuthUserSummary(
            UUID id,
            String email,
            String fullName,
            String role
    ) {}
}
