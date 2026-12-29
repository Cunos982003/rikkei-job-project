package com.example.ai_career_service.service;

import com.example.ai_career_service.dto.ApiResponse;
import com.example.ai_career_service.dto.recommendation.ProfileSkillResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Fetches a non-PII candidate competency summary (no contact info such as email, phone, address, or social links)
 * to ground career assistant responses.
 */
@Service
@Slf4j
public class CandidateContextService {

    private static final long NAME_CACHE_TTL_NANOS = TimeUnit.SECONDS.toNanos(60);
    private static final int NAME_CACHE_MAX_SIZE = 2000;

    private final RestClient profileClient;
    private final RestClient assessmentClient;
    private final String internalServiceToken;
    private final ConcurrentHashMap<UUID, CachedName> fullNameCache = new ConcurrentHashMap<>();

    private record CachedName(String name, long expiresAtNanos) {}

    public CandidateContextService(String profileServiceUrl) {
        this(profileServiceUrl, "http://localhost:8084", "");
    }

    public CandidateContextService(String profileServiceUrl, String internalServiceToken) {
        this(profileServiceUrl, "http://localhost:8084", internalServiceToken);
    }

    @Autowired
    public CandidateContextService(
            @Value("${app.integrations.profile-service-url:http://localhost:8082}") String profileServiceUrl,
            @Value("${app.integrations.assessment-service-url:http://localhost:8084}") String assessmentServiceUrl,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(8));
        this.profileClient = RestClient.builder()
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(profileServiceUrl)
                .build();
        this.assessmentClient = RestClient.builder()
                .requestFactory(requestFactory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .baseUrl(assessmentServiceUrl)
                .build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @SuppressWarnings("unchecked")
    public Optional<String> fetchCandidateFullName(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        CachedName cached = fullNameCache.get(userId);
        long now = System.nanoTime();
        if (cached != null && now < cached.expiresAtNanos()) {
            return Optional.ofNullable(cached.name());
        }
        try {
            RestClient.RequestHeadersSpec<?> spec = profileClient.get()
                    .uri("/api/v1/profiles/me")
                    .header("X-User-Id", userId.toString());
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            Map<String, Object> profileRes = spec.retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});
            if (profileRes != null && profileRes.get("data") instanceof Map<?, ?> data) {
                Object rawName = data.get("fullName");
                if (rawName == null) {
                    rawName = data.get("name");
                }
                if (rawName != null) {
                    String name = String.valueOf(rawName).trim();
                    if (!name.isBlank() && !"null".equalsIgnoreCase(name)) {
                        cacheFullName(userId, name, now + NAME_CACHE_TTL_NANOS);
                        return Optional.of(name);
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("Candidate fullName unavailable for user {}: {}", userId, ex.getMessage());
        }
        return Optional.empty();
    }

    @SuppressWarnings("unchecked")
    public String buildProfileSummary(UUID userId) {
        StringBuilder summary = new StringBuilder();

        try {
            RestClient.RequestHeadersSpec<?> profileSpec = profileClient.get()
                    .uri("/api/v1/profiles/me")
                    .header("X-User-Id", userId.toString());
            if (!internalServiceToken.isBlank()) {
                profileSpec = profileSpec.header("X-Internal-Service-Token", internalServiceToken);
            }
            Map<String, Object> profileRes = profileSpec
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});

            if (profileRes != null && profileRes.get("data") instanceof Map<?, ?> data) {
                Object rawName = data.get("fullName");
                if (rawName != null) {
                    String name = String.valueOf(rawName).trim();
                    if (!name.isBlank() && !"null".equalsIgnoreCase(name)) {
                        cacheFullName(userId, name, System.nanoTime() + NAME_CACHE_TTL_NANOS);
                    }
                }
                // F-05: Không chèn Họ tên thật vào profile summary gửi tới LLM
                appendIfPresent(summary, "Chức danh / Mục tiêu", data.get("headline"));
                appendIfPresent(summary, "Tóm tắt", data.get("summary"));
                appendIfPresent(summary, "Chương trình đào tạo", data.get("program"));
                appendIfPresent(summary, "Lớp", data.get("classCode"));
                appendIfPresent(summary, "Khóa học", data.get("courseName"));
            }
        } catch (Exception ex) {
            log.debug("Profile details unavailable for user {}: {}", userId, ex.getMessage());
        }

        try {
            RestClient.RequestHeadersSpec<?> skillsSpec = assessmentClient.get()
                    .uri("/api/v1/profiles/internal/{userId}/skills", userId);
            if (!internalServiceToken.isBlank()) {
                skillsSpec = skillsSpec.header("X-Internal-Service-Token", internalServiceToken);
            }
            ApiResponse<List<ProfileSkillResponse>> skillsRes = skillsSpec
                    .retrieve()
                    .body(new ParameterizedTypeReference<ApiResponse<List<ProfileSkillResponse>>>() {});

            if (skillsRes != null && skillsRes.success() && skillsRes.data() != null && !skillsRes.data().isEmpty()) {
                summary.append("- Kỹ năng năng lực: ");
                List<String> skillEntries = skillsRes.data().stream()
                        .map(s -> {
                            String name = (s.skillName() != null && !s.skillName().isBlank()) ? s.skillName() : s.skillCode();
                            if (name == null || name.isBlank()) {
                                return null;
                            }
                            StringBuilder sb = new StringBuilder(name);
                            if (s.verifiedScore() != null) {
                                sb.append(" (verified: ").append(s.verifiedScore()).append("/100)");
                            } else if (s.selfScore() != null) {
                                sb.append(" (tự đánh giá: ").append(s.selfScore()).append("/100)");
                            }
                            if (s.level() != null && !s.level().isBlank()) {
                                sb.append(" [").append(s.level()).append("]");
                            }
                            return sb.toString();
                        })
                        .filter(entry -> entry != null)
                        .toList();
                summary.append(String.join("; ", skillEntries)).append("\n");
            }
        } catch (Exception ex) {
            log.debug("Profile skills unavailable for user {}: {}", userId, ex.getMessage());
        }

        if (summary.isEmpty()) {
            return "Chưa có dữ liệu hồ sơ năng lực chi tiết (ứng viên mới hoặc đang cập nhật kỹ năng).";
        }
        return summary.toString().trim();
    }

    public void evictFullNameCache(UUID userId) {
        if (userId != null) {
            fullNameCache.remove(userId);
        }
    }

    private void cacheFullName(UUID userId, String name, long expiresAtNanos) {
        if (fullNameCache.size() >= NAME_CACHE_MAX_SIZE) {
            long now = System.nanoTime();
            fullNameCache.entrySet().removeIf(entry -> entry.getValue().expiresAtNanos() <= now);
            if (fullNameCache.size() >= NAME_CACHE_MAX_SIZE) {
                fullNameCache.clear();
            }
        }
        fullNameCache.put(userId, new CachedName(name, expiresAtNanos));
    }

    private void appendIfPresent(StringBuilder sb, String label, Object value) {
        if (value == null) {
            return;
        }
        String text = String.valueOf(value).trim();
        if (!text.isBlank() && !"null".equalsIgnoreCase(text)) {
            sb.append("- ").append(label).append(": ").append(text).append("\n");
        }
    }
}
