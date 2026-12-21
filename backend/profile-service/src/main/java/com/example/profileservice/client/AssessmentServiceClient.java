package com.example.profileservice.client;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.dto.SkillCatalogResponse;
import com.example.profileservice.dto.SkillProfileResponse;
import com.example.profileservice.skill.application.dto.ExternalRecordDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class AssessmentServiceClient {

    private final RestClient restClient;
    private final String internalServiceToken;

    public AssessmentServiceClient(
            @Value("${app.integrations.assessment-service-url:${ASSESSMENT_SERVICE_URL:http://localhost:8084}}") String baseUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    public record SkillScoreSummaryItem(
            UUID skillId,
            String code,
            String name,
            Short verifiedScore,
            Short selfScore,
            String level
    ) {}

    public record UserAssessmentSummary(
            UUID userId,
            int overallScore,
            String level,
            List<SkillScoreSummaryItem> skills
    ) {}

    public record BadgeSummaryItem(
            UUID id,
            String code,
            String name,
            String icon,
            String ruleDescription,
            boolean granted,
            String grantedType,
            OffsetDateTime grantedAt,
            String grantReason
    ) {}

    public String getLatestMentorComment(UUID userId, String batchId) {
        if (userId == null) {
            return null;
        }
        try {
            ApiResponse<String> res = withInternalToken(
                    restClient.get().uri(uriBuilder -> {
                        var builder = uriBuilder.path("/api/v1/profiles/internal/{userId}/latest-mentor-comment");
                        if (StringUtils.hasText(batchId)) {
                            builder.queryParam("batchId", batchId.trim());
                        }
                        return builder.build(userId);
                    })
            ).retrieve().body(new ParameterizedTypeReference<>() {});
            return res != null ? res.data() : null;
        } catch (Exception ex) {
            log.debug("Failed to fetch latest mentor comment for {}: {}", userId, ex.getMessage());
            return null;
        }
    }

    public List<String> getPmSourceCodes() {
        try {
            ApiResponse<List<String>> res = withInternalToken(
                    restClient.get().uri("/api/v1/profiles/internal/pm-source-codes")
            ).retrieve().body(new ParameterizedTypeReference<>() {});
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Failed to fetch PM source codes from assessment-service: {}", ex.getMessage());
            return List.of();
        }
    }

    public void upsertSelfSkillsFromJson(UUID userId, String rawJson) {
        if (userId == null) {
            return;
        }
        try {
            withInternalToken(
                    restClient.put()
                            .uri("/api/v1/profiles/internal/{userId}/self-skills-json", userId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(rawJson != null ? rawJson : "[]")
            ).retrieve().toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Failed to call assessment-service upsertSelfSkillsFromJson for user {}: {}", userId, ex.getMessage());
        }
    }

    public void recomputeSkills(UUID userId, List<ExternalRecordDto> records) {
        recomputeSkillsWithStatus(userId, records);
    }

    public boolean recomputeSkillsWithStatus(UUID userId, List<ExternalRecordDto> records) {
        if (userId == null) {
            return true;
        }
        try {
            withInternalToken(
                    restClient.post()
                            .uri("/api/v1/profiles/internal/{userId}/recompute", userId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(records != null ? records : List.of())
            ).retrieve().toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.warn("Failed to call assessment-service recompute for user {}: {}", userId, ex.getMessage());
            return false;
        }
    }

    public List<SkillCatalogResponse> getSkillCatalog() {
        try {
            ApiResponse<List<SkillCatalogResponse>> res = restClient.get()
                    .uri("/api/v1/skill-catalog")
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Failed to fetch skill catalog from assessment-service: {}", ex.getMessage());
            return List.of();
        }
    }

    public List<SkillProfileResponse> getUserSkills(UUID userId) {
        if (userId == null) {
            return List.of();
        }
        try {
            ApiResponse<List<SkillProfileResponse>> res = withInternalToken(
                    restClient.get().uri("/api/v1/profiles/internal/{userId}/skills", userId)
            ).retrieve().body(new ParameterizedTypeReference<>() {});
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Failed to fetch user skills from assessment-service for {}: {}", userId, ex.getMessage());
            return List.of();
        }
    }

    public List<BadgeSummaryItem> getUserBadges(UUID userId) {
        if (userId == null) {
            return List.of();
        }
        try {
            ApiResponse<List<BadgeSummaryItem>> res = withInternalToken(
                    restClient.get().uri("/api/v1/profiles/internal/{userId}/badges", userId)
            ).retrieve().body(new ParameterizedTypeReference<>() {});
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Failed to fetch user badges from assessment-service for {}: {}", userId, ex.getMessage());
            return List.of();
        }
    }

    public record BatchAssessmentResult(Map<UUID, UserAssessmentSummary> summaries, boolean degraded) {}

    public Map<UUID, UserAssessmentSummary> getBatchUserAssessments(Collection<UUID> userIds) {
        return getBatchUserAssessmentsWithStatus(userIds).summaries();
    }

    private static final int ASSESSMENT_BATCH_LIMIT = 200;

    public BatchAssessmentResult getBatchUserAssessmentsWithStatus(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return new BatchAssessmentResult(Map.of(), false);
        }
        List<UUID> distinctIds = userIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        Map<UUID, UserAssessmentSummary> merged = new java.util.LinkedHashMap<>();
        boolean degraded = false;
        for (int start = 0; start < distinctIds.size(); start += ASSESSMENT_BATCH_LIMIT) {
            List<UUID> chunk = distinctIds.subList(start, Math.min(start + ASSESSMENT_BATCH_LIMIT, distinctIds.size()));
            try {
                ApiResponse<Map<UUID, UserAssessmentSummary>> res = withInternalToken(
                        restClient.post()
                                .uri("/api/v1/profiles/internal/skills/batch")
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(chunk)
                ).retrieve().body(new ParameterizedTypeReference<>() {});
                if (res != null && res.data() != null) {
                    merged.putAll(res.data());
                }
            } catch (Exception ex) {
                log.error("Failed to batch fetch user assessments from assessment-service (degraded fallback): {}", ex.getMessage());
                degraded = true;
            }
        }
        return new BatchAssessmentResult(merged, degraded);
    }

    public void eraseUserAssessmentData(UUID userId) {
        if (userId == null) {
            return;
        }
        try {
            withInternalToken(
                    restClient.delete().uri("/api/v1/profiles/internal/{userId}/erasure", userId)
            ).retrieve().toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Failed to erase assessment-service data for user {}: {}", userId, ex.getMessage());
        }
    }

    private RestClient.RequestHeadersSpec<?> withInternalToken(RestClient.RequestHeadersSpec<?> spec) {
        RestClient.RequestHeadersSpec<?> updated = spec.accept(MediaType.APPLICATION_JSON);
        if (StringUtils.hasText(internalServiceToken)) {
            updated = updated.header("X-Internal-Service-Token", internalServiceToken);
        }
        return updated;
    }
}
