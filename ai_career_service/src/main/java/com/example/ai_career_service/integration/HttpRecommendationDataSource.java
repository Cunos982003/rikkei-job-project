package com.example.ai_career_service.integration;

import com.example.ai_career_service.integration.RecommendationDataSource;
import com.example.ai_career_service.integration.RecommendationSnapshot;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import com.example.ai_career_service.dto.ApiResponse;
import com.example.ai_career_service.dto.recommendation.ProfileSkillResponse;

@Component
@Primary
@Profile("!test")
@Slf4j
public class HttpRecommendationDataSource implements RecommendationDataSource {

    private final RestClient assessmentClient;
    private final RestClient jobClient;
    private final String internalServiceToken;

    public HttpRecommendationDataSource(
            String assessmentServiceUrl,
            String jobServiceUrl) {
        this(assessmentServiceUrl, jobServiceUrl, "");
    }

    @Autowired
    public HttpRecommendationDataSource(
            @Value("${app.integrations.assessment-service-url:http://localhost:8084}") String assessmentServiceUrl,
            @Value("${app.integrations.job-service-url:http://localhost:8085}") String jobServiceUrl,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(8000);
        this.assessmentClient = RestClient.builder().requestFactory(factory).requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor()).baseUrl(assessmentServiceUrl).build();
        this.jobClient = RestClient.builder().requestFactory(factory).requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor()).baseUrl(jobServiceUrl).build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    @Override
    public Optional<Double> fetchAuthoritativeMatchScore(UUID userId, UUID jobId) {
        if (userId == null || jobId == null) {
            return Optional.empty();
        }
        try {
            RestClient.RequestHeadersSpec<?> spec = jobClient.get()
                    .uri("/api/v1/jobs/internal/{jobId}/match/{userId}", jobId, userId);
            if (!internalServiceToken.isBlank()) {
                spec = spec.header("X-Internal-Service-Token", internalServiceToken);
            }
            ApiResponse<Map<String, Object>> response = spec.retrieve()
                    .body(new ParameterizedTypeReference<ApiResponse<Map<String, Object>>>() {});
            Map<String, Object> data = (response != null && response.success()) ? response.data() : null;
            if (data != null && data.get("score") instanceof Number number) {
                return Optional.of(number.doubleValue());
            }
            return Optional.empty();
        } catch (Exception ex) {
            log.warn("Could not fetch authoritative match score from job-service for job {} and user {}: {}",
                    jobId, userId, ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public RecommendationSnapshot loadSnapshot(UUID userId) {
        List<RecommendationSnapshot.VerifiedSkill> verifiedSkills = fetchVerifiedSkills(userId);
        List<RecommendationSnapshot.EligibleJob> eligibleJobs = fetchEligibleJobs();
        String profileRevision = computeProfileRevision(userId, verifiedSkills);
        return new RecommendationSnapshot(profileRevision, verifiedSkills, eligibleJobs);
    }

    static String computeProfileRevision(UUID userId, List<RecommendationSnapshot.VerifiedSkill> verifiedSkills) {
        StringBuilder canonical = new StringBuilder("profile|").append(userId).append("|");
        verifiedSkills.stream()
                .sorted(Comparator
                        .comparing((RecommendationSnapshot.VerifiedSkill s) -> s.skillCode() != null ? s.skillCode() : "")
                        .thenComparing(s -> s.name() != null ? s.name() : "")
                        .thenComparingInt(RecommendationSnapshot.VerifiedSkill::index))
                .forEach(s -> canonical
                        .append(s.skillCode() != null ? s.skillCode() : "").append(':')
                        .append(s.skillId() != null ? s.skillId() : "").append(':')
                        .append(s.name() != null ? s.name() : "").append(':')
                        .append(s.index()).append('|'));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return "profile-" + HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException ex) {
            return "profile-" + userId;
        }
    }


private List<RecommendationSnapshot.VerifiedSkill> fetchVerifiedSkills(UUID userId) {
    try {
        RestClient.RequestHeadersSpec<?> spec = assessmentClient.get()
                .uri("/api/v1/profiles/internal/{userId}/skills", userId);
        if (!internalServiceToken.isBlank()) {
            spec = spec.header("X-Internal-Service-Token", internalServiceToken);
        }
        ApiResponse<List<ProfileSkillResponse>> response = spec
                .retrieve()
                .body(new ParameterizedTypeReference<
                        ApiResponse<List<ProfileSkillResponse>>
                >() {});

        if (response == null || !response.success() || response.data() == null) {
            return List.of();
        }

        List<RecommendationSnapshot.VerifiedSkill> result = new ArrayList<>();

        for (ProfileSkillResponse skill : response.data()) {
            if (skill.verifiedScore() == null) {
                continue;
            }

            String name = skill.skillName();
            if (name == null || name.isBlank()) {
                name = skill.skillCode();
            }
            if (name == null || name.isBlank()) {
                name = skill.skillId() != null ? skill.skillId().toString() : null;
            }
            if (name == null || name.isBlank()) {
                continue;
            }

            int index = clampScore(skill.verifiedScore().intValue());
            String skillId = skill.skillId() != null ? skill.skillId().toString() : null;

            result.add(new RecommendationSnapshot.VerifiedSkill(
                    skill.skillCode(),
                    skillId,
                    name,
                    index));
        }

        return result;

    } catch (Exception ex) {
        log.error(
                "Failed to fetch candidate skills from assessment-service for user {}",
                userId,
                ex
        );

        throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Unable to load candidate skills from assessment-service",
                ex
        );
    }
}

    @SuppressWarnings("unchecked")
    private List<RecommendationSnapshot.EligibleJob> fetchEligibleJobs() {
        try {
            final int pageSize = 100;
            final int maxPages = 10;
            List<RecommendationSnapshot.EligibleJob> jobs = new ArrayList<>();
            java.util.Set<UUID> seenJobIds = new java.util.HashSet<>();

            for (int page = 0; page < maxPages; page++) {
                final int currentPage = page;
                Map<String, Object> response = jobClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/jobs")
                                .queryParam("status", "APPROVED")
                                .queryParam("page", currentPage)
                                .queryParam("size", pageSize)
                                .build())
                        .retrieve()
                        .body(new ParameterizedTypeReference<Map<String, Object>>() {});
                List<?> rawItems = null;
                long total = -1;
                if (response != null) {
                    if (response.get("items") instanceof List<?> rootItems) {
                        rawItems = rootItems;
                        if (response.get("total") instanceof Number n) {
                            total = n.longValue();
                        }
                    } else if (response.get("data") instanceof Map<?, ?> dataMap
                            && dataMap.get("items") instanceof List<?> nestedItems) {
                        rawItems = nestedItems;
                        if (dataMap.get("total") instanceof Number n) {
                            total = n.longValue();
                        }
                    }
                }
                if (rawItems == null || rawItems.isEmpty()) {
                    break;
                }
                for (Object itemObj : rawItems) {
                    if (!(itemObj instanceof Map<?, ?> item)) {
                        continue;
                    }
                    String idStr = stringOrNull(item.get("id"));
                    String title = stringOrNull(item.get("title"));
                    String companyName = stringOrNull(item.get("companyName"));
                    if (idStr == null || isExpired(item.get("deadline"))) {
                        continue;
                    }
                    UUID jobId;
                    try {
                        jobId = UUID.fromString(idStr);
                    } catch (IllegalArgumentException ignored) {
                        continue;
                    }
                    if (!seenJobIds.add(jobId)) {
                        continue;
                    }
                    Object rawSkillsObj = item.get("jobSkills");
                    int skillsHash = rawSkillsObj != null ? rawSkillsObj.hashCode() : 0;
                    String updatedOrCreated = stringOrDefault(
                            item.get("updatedAt"),
                            stringOrDefault(item.get("createdAt"), "v1"));
                    String revision = "job-" + idStr + "-" + updatedOrCreated + "-" + skillsHash;
                    List<RecommendationSnapshot.SkillRequirement> requirements = new ArrayList<>();
                    if (rawSkillsObj instanceof List<?> rawJobSkills) {
                        for (Object jsObj : rawJobSkills) {
                            if (!(jsObj instanceof Map<?, ?> js)) {
                                continue;
                            }
                            String skillCode = stringOrNull(js.get("skillCode"));
                            String skillId = stringOrNull(js.get("skillId"));
                            if ((skillCode == null || skillCode.isBlank()) && skillId != null && !skillId.isBlank()) {
                                skillCode = skillId;
                            }
                            if ("JAVA".equalsIgnoreCase(skillCode)) {
                                skillCode = "JAVA_CORE";
                            }
                            String skillName = stringOrNull(js.get("skillName"));
                            if (skillName == null || skillName.isBlank()) {
                                skillName = (skillCode != null && !skillCode.isBlank()) ? skillCode : skillId;
                            }
                            if (skillName == null || skillName.isBlank()) {
                                continue;
                            }
                            int minScore = js.get("minScore") instanceof Number n ? clampScore(n.intValue()) : 60;
                            boolean mandatory = resolveMandatory(js);
                            requirements.add(new RecommendationSnapshot.SkillRequirement(
                                    skillCode,
                                    skillId,
                                    skillName,
                                    minScore,
                                    mandatory
                                            ? RecommendationSnapshot.RequirementType.REQUIRED
                                            : RecommendationSnapshot.RequirementType.PREFERRED));
                        }
                    }
                    jobs.add(new RecommendationSnapshot.EligibleJob(jobId, title, companyName, revision, requirements));
                }
                if (rawItems.size() < pageSize || (total >= 0 && (long) (page + 1) * pageSize >= total)) {
                    break;
                }
            }
            return jobs;
        } catch (Exception ex) {
            log.error("Failed to fetch approved jobs from job-service", ex);
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Unable to load approved jobs from job-service",
                    ex);
        }
    }

    private static boolean isExpired(Object deadlineObj) {
        if (deadlineObj == null) {
            return false;
        }
        String raw = deadlineObj.toString().trim();
        if (raw.isBlank()) {
            return false;
        }
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        LocalDate today = LocalDate.now(zone);
        try {
            if (raw.length() == 10) {
                return LocalDate.parse(raw).isBefore(today);
            }
            try {
                return java.time.OffsetDateTime.parse(raw).atZoneSameInstant(zone).toLocalDate().isBefore(today);
            } catch (Exception ignored) {
                try {
                    return Instant.parse(raw).atZone(zone).toLocalDate().isBefore(today);
                } catch (Exception ignoredAgain) {
                    return raw.length() > 10 && LocalDate.parse(raw.substring(0, 10)).isBefore(today);
                }
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean resolveMandatory(Map<?, ?> js) {
        if (js.get("required") instanceof Boolean b) {
            return b;
        }
        if (js.get("isMandatory") instanceof Boolean b) {
            return b;
        }
        return true;
    }

    private static int clampScore(int score) {
        return Math.max(0, Math.min(100, score));
    }

    private static String stringOrNull(Object value) {
        return value != null ? value.toString() : null;
    }

    private static String stringOrDefault(Object value, String fallback) {
        return value != null ? value.toString() : fallback;
    }
}
