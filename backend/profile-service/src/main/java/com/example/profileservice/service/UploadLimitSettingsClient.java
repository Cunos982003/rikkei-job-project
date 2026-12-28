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
    private static final int MIN_COOLDOWN_DAYS = 0;
    private static final int MAX_COOLDOWN_DAYS = 30;
    private static final int DEFAULT_COOLDOWN_DAYS = 1;

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String internalServiceToken;

    private volatile CachedIntSetting cachedCertificate;
    private volatile CachedIntSetting cachedAvatar;
    private volatile CachedIntSetting cachedCooldownDays;

    @Autowired
    public UploadLimitSettingsClient(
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
        this.restClient = RestClient.builder()
                .baseUrl(resolvedUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
    }

    public long getMaxCertificateSizeBytes() {
        CachedIntSetting cached = this.cachedCertificate;
        long now = System.nanoTime();
        if (cached != null && now < cached.expiresAtNanos()) {
            return cached.value() * BYTES_PER_MB;
        }
        int mb = fetchIntSetting("profile.max_certificate_size_mb", DEFAULT_CERTIFICATE_MB, MIN_MB, MAX_MB);
        this.cachedCertificate = new CachedIntSetting(mb, now + CACHE_TTL_NANOS);
        return mb * BYTES_PER_MB;
    }

    public long getMaxAvatarSizeBytes() {
        CachedIntSetting cached = this.cachedAvatar;
        long now = System.nanoTime();
        if (cached != null && now < cached.expiresAtNanos()) {
            return cached.value() * BYTES_PER_MB;
        }
        int mb = fetchIntSetting("profile.max_avatar_size_mb", DEFAULT_AVATAR_MB, MIN_MB, MAX_MB);
        this.cachedAvatar = new CachedIntSetting(mb, now + CACHE_TTL_NANOS);
        return mb * BYTES_PER_MB;
    }

    public int getContactRequestCooldownDays() {
        CachedIntSetting cached = this.cachedCooldownDays;
        long now = System.nanoTime();
        if (cached != null && now < cached.expiresAtNanos()) {
            return cached.value();
        }
        int days = fetchIntSetting(
                "profile.contact_request_cooldown_days",
                DEFAULT_COOLDOWN_DAYS,
                MIN_COOLDOWN_DAYS,
                MAX_COOLDOWN_DAYS);
        this.cachedCooldownDays = new CachedIntSetting(days, now + CACHE_TTL_NANOS);
        return days;
    }

    private int fetchIntSetting(String settingKey, int defaultValue, int minValue, int maxValue) {
        if (internalServiceToken.isBlank()) {
            return defaultValue;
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
                    int parsed = valueObj.get("value").asInt(defaultValue);
                    return Math.max(minValue, Math.min(maxValue, parsed));
                }
            }
        } catch (Exception ex) {
            log.debug("Không thể đọc cấu hình {} từ auth-service, dùng mặc định {}: {}",
                    settingKey, defaultValue, ex.getMessage());
        }
        return defaultValue;
    }

    private record CachedIntSetting(int value, long expiresAtNanos) {}
}
