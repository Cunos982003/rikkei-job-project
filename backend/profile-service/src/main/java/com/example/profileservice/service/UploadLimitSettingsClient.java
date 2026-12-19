package com.example.profileservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Component
public class UploadLimitSettingsClient {

    private static final Logger log = LoggerFactory.getLogger(UploadLimitSettingsClient.class);
    private static final long CACHE_TTL_NANOS = TimeUnit.SECONDS.toNanos(30);
    private static final long BYTES_PER_MB = 1024L * 1024L;
    private static final int MIN_MB = 1;
    private static final int MAX_MB = 10;
    private static final int DEFAULT_CERTIFICATE_MB = 5;
    private static final int DEFAULT_AVATAR_MB = 2;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String internalServiceToken;

    private volatile CachedLimit cachedCertificate;
    private volatile CachedLimit cachedAvatar;

    @Autowired
    public UploadLimitSettingsClient(
            RestClient.Builder restClientBuilder,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Value("${app.integrations.auth-service-url:${AUTH_SERVICE_URL:${AUTH_SERVICE_BASE_URL:http://localhost:8081}}}") String authServiceUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(2));
        requestFactory.setReadTimeout(Duration.ofSeconds(2));
        String resolvedUrl = authServiceUrl != null && !authServiceUrl.isBlank()
                ? authServiceUrl.trim().replaceAll("/+$", "")
                : "http://localhost:8081";
        this.restClient = restClientBuilder
                .baseUrl(resolvedUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    public long getMaxCertificateSizeBytes() {
        CachedLimit cached = this.cachedCertificate;
        long now = System.nanoTime();
        if (cached != null && now < cached.expiresAtNanos()) {
            return cached.bytes();
        }
        long bytes = fetchLimitBytes("profile.max_certificate_size_mb", DEFAULT_CERTIFICATE_MB);
        this.cachedCertificate = new CachedLimit(bytes, now + CACHE_TTL_NANOS);
        return bytes;
    }

    public long getMaxAvatarSizeBytes() {
        CachedLimit cached = this.cachedAvatar;
        long now = System.nanoTime();
        if (cached != null && now < cached.expiresAtNanos()) {
            return cached.bytes();
        }
        long bytes = fetchLimitBytes("profile.max_avatar_size_mb", DEFAULT_AVATAR_MB);
        this.cachedAvatar = new CachedLimit(bytes, now + CACHE_TTL_NANOS);
        return bytes;
    }

    private long fetchLimitBytes(String settingKey, int defaultMb) {
        if (internalServiceToken.isBlank()) {
            return defaultMb * BYTES_PER_MB;
        }
        try {
            String raw = restClient.get()
                    .uri("/api/v1/auth/internal/settings/{key}", settingKey)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .retrieve()
                    .body(String.class);
            if (raw != null && !raw.isBlank()) {
                JsonNode root = objectMapper.readTree(raw);
                JsonNode data = root.has("data") && !root.get("data").isNull() ? root.get("data") : root;
                JsonNode valueObj = data != null ? data.get("value") : null;
                if (valueObj != null && valueObj.has("value")) {
                    int mb = valueObj.get("value").asInt(defaultMb);
                    int clamped = Math.max(MIN_MB, Math.min(MAX_MB, mb));
                    return clamped * BYTES_PER_MB;
                }
            }
        } catch (Exception ex) {
            log.debug("Không thể đọc cấu hình {} từ auth-service, dùng mặc định {}MB: {}",
                    settingKey, defaultMb, ex.getMessage());
        }
        return defaultMb * BYTES_PER_MB;
    }

    private record CachedLimit(long bytes, long expiresAtNanos) {}
}
