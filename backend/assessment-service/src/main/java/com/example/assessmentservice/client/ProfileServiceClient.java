package com.example.assessmentservice.client;

import com.example.assessmentservice.common.ApiResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;

@Slf4j
@Component
public class ProfileServiceClient {

    private final RestClient restClient;
    private final String internalServiceToken;

    public ProfileServiceClient(
            @Value("${app.profile.base-url:${PROFILE_SERVICE_URL:http://localhost:8082}}") String profileServiceUrl,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        this.restClient = RestClient.builder()
                .baseUrl(profileServiceUrl)
                .requestFactory(factory)
                .requestInterceptor(new com.example.common.logging.TracingClientHttpRequestInterceptor())
                .build();
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    public record CandidateSummary(
            UUID userId,
            String fullName,
            String email,
            String classCode,
            String visibility) {
    }

    public record InternshipSummary(
            List<Double> normalizedFinalScores,
            boolean hasAnyInternshipTask) {
    }

    public record MentorInternshipRow(
            UUID internshipId,
            UUID userId,
            String fullName,
            String email,
            String batchId,
            String batchName,
            String groupName,
            String topicName,
            LocalDate startDate,
            LocalDate endDate,
            BigDecimal finalScore,
            long taskCount,
            BigDecimal avgTaskScore,
            Long acceptedTaskCount,
            String status) {
        public MentorInternshipRow(
                UUID internshipId,
                UUID userId,
                String fullName,
                String email,
                String batchId,
                String batchName,
                String groupName,
                String topicName,
                LocalDate startDate,
                LocalDate endDate,
                BigDecimal finalScore,
                long taskCount,
                BigDecimal avgTaskScore) {
            this(internshipId, userId, fullName, email, batchId, batchName, groupName, topicName,
                    startDate, endDate, finalScore, taskCount, avgTaskScore, null, "ACTIVE");
        }

        public MentorInternshipRow(
                UUID internshipId,
                UUID userId,
                String fullName,
                String email,
                String batchId,
                String batchName,
                String groupName,
                String topicName,
                LocalDate startDate,
                LocalDate endDate,
                BigDecimal finalScore,
                long taskCount,
                BigDecimal avgTaskScore,
                Long acceptedTaskCount) {
            this(internshipId, userId, fullName, email, batchId, batchName, groupName, topicName,
                    startDate, endDate, finalScore, taskCount, avgTaskScore, acceptedTaskCount, "ACTIVE");
        }
    }

    public record InternshipTaskRow(
            UUID taskId,
            String title,
            BigDecimal acceptedScore,
            OffsetDateTime acceptedAt,
            String batchName) {
    }

    public record CandidateInternshipDetailRow(
            UUID internshipId,
            UUID userId,
            String batchId,
            String batchName,
            String groupName,
            String topicName,
            UUID jobId,
            String jobTitle,
            String companyName,
            UUID mentorId,
            String mentorEmail,
            LocalDate startDate,
            LocalDate endDate,
            BigDecimal finalScore,
            long taskCount,
            BigDecimal avgTaskScore) {
    }

    public record MentorAssignedCandidateRow(
            UUID userId,
            String fullName,
            String email,
            String classCode,
            List<String> batchIds,
            List<UUID> jobIds,
            int internshipCount,
            long acceptedTaskCount) {
    }

    public boolean canViewProfile(UUID requesterId, UUID targetUserId, String requesterRole) {
        if (requesterId == null || targetUserId == null) {
            return false;
        }
        if (requesterId.equals(targetUserId)) {
            return true;
        }
        if (requesterRole != null && !requesterRole.isBlank()) {
            String normalizedRole = requesterRole.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
            if ("STAFF".equals(normalizedRole) || "ADMIN".equals(normalizedRole)) {
                return true;
            }
        }
        try {
            ApiResponse<Boolean> res = withInternalToken(
                    restClient.get().uri("/api/v1/profiles/internal/visibility/{userId}", targetUserId)).retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });
            return res != null && Boolean.TRUE.equals(res.data());
        } catch (Exception ex) {
            log.debug("Failed to check profile visibility for user {}: {}", targetUserId, ex.getMessage());
            return false;
        }
    }

    public Optional<CandidateSummary> getCandidateSummary(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        try {
            ApiResponse<CandidateSummary> res = withInternalToken(
                    restClient.get().uri("/api/v1/profiles/internal/candidates/{userId}", userId)).retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });
            return Optional.ofNullable(res != null ? res.data() : null);
        } catch (Exception ex) {
            log.debug("Failed to fetch candidate summary for {}: {}", userId, ex.getMessage());
            return Optional.empty();
        }
    }

    public Map<UUID, CandidateSummary> getCandidateSummaries(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        try {
            ApiResponse<List<CandidateSummary>> res = withInternalToken(
                    restClient.post()
                            .uri("/api/v1/profiles/internal/candidates/batch")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(userIds))
                    .retrieve().body(new ParameterizedTypeReference<>() {
                    });
            if (res == null || res.data() == null) {
                return Map.of();
            }
            Map<UUID, CandidateSummary> map = new HashMap<>();
            for (CandidateSummary item : res.data()) {
                if (item != null && item.userId() != null) {
                    map.putIfAbsent(item.userId(), item);
                }
            }
            return map;
        } catch (Exception ex) {
            log.debug("Failed to batch fetch candidate summaries: {}", ex.getMessage());
            return Map.of();
        }
    }

    public List<CandidateSummary> searchCandidates(String keyword) {
        try {
            ApiResponse<List<CandidateSummary>> res = withInternalToken(
                    restClient.get().uri(uriBuilder -> uriBuilder
                            .path("/api/v1/profiles/internal/candidates/search")
                            .queryParam("keyword", keyword == null ? "" : keyword.trim())
                            .build()))
                    .retrieve().body(new ParameterizedTypeReference<>() {
                    });
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.debug("Failed to search candidates from profile-service: {}", ex.getMessage());
            return List.of();
        }
    }

    public InternshipSummary getInternshipSummary(UUID userId) {
        return tryGetInternshipSummary(userId).orElse(new InternshipSummary(List.of(), false));
    }

    public Optional<InternshipSummary> tryGetInternshipSummary(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        try {
            ApiResponse<InternshipSummary> res = withInternalToken(
                    restClient.get().uri("/api/v1/profiles/internal/internships/user/{userId}/summary", userId))
                    .retrieve().body(new ParameterizedTypeReference<>() {
                    });
            if (res == null || res.data() == null) {
                log.warn("profile-service returned empty internship summary payload for user {}", userId);
                return Optional.empty();
            }
            return Optional.of(res.data());
        } catch (Exception ex) {
            log.warn("Failed to fetch internship summary for user {}: {}", userId, ex.getMessage());
            return Optional.empty();
        }
    }

    public List<MentorInternshipRow> getMentorInternships(String mentorEmail) {
        return getMentorInternships(mentorEmail, false);
    }

    public List<MentorInternshipRow> getMentorInternships(String mentorEmail, boolean includeEnded) {
        if (!StringUtils.hasText(mentorEmail)) {
            return List.of();
        }
        try {
            ApiResponse<List<MentorInternshipRow>> res = withInternalToken(
                    restClient.get().uri(uriBuilder -> {
                        var builder = uriBuilder
                                .path("/api/v1/profiles/internal/internships/mentor")
                                .queryParam("email", mentorEmail.trim());
                        if (includeEnded) {
                            builder.queryParam("includeEnded", true);
                        }
                        return builder.build();
                    }))
                    .retrieve().body(new ParameterizedTypeReference<>() {
                    });
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Failed to fetch mentor internships for {}: {}", mentorEmail, ex.getMessage());
            return List.of();
        }
    }

    public List<InternshipTaskRow> getCandidateInternshipTasks(UUID candidateUserId, String mentorEmail) {
        return getCandidateInternshipTasks(candidateUserId, mentorEmail, null);
    }

    public List<InternshipTaskRow> getCandidateInternshipTasks(UUID candidateUserId, String mentorEmail,
            String batchId) {
        if (candidateUserId == null) {
            return List.of();
        }
        try {
            ApiResponse<List<InternshipTaskRow>> res = withInternalToken(
                    restClient.get().uri(uriBuilder -> {
                        var builder = uriBuilder.path("/api/v1/profiles/internal/internships/user/{userId}/tasks");
                        if (StringUtils.hasText(mentorEmail)) {
                            builder.queryParam("mentorEmail", mentorEmail.trim());
                        }
                        if (StringUtils.hasText(batchId)) {
                            builder.queryParam("batchId", batchId.trim());
                        }
                        return builder.build(candidateUserId);
                    })).retrieve().body(new ParameterizedTypeReference<>() {
                    });
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.debug("Failed to fetch internship tasks for {}: {}", candidateUserId, ex.getMessage());
            return List.of();
        }
    }

    public List<CandidateInternshipDetailRow> getCandidateInternships(UUID candidateUserId) {
        if (candidateUserId == null)
            return List.of();
        try {
            ApiResponse<List<CandidateInternshipDetailRow>> res = withInternalToken(
                    restClient.get().uri("/api/v1/profiles/internal/internships/user/{userId}", candidateUserId))
                    .retrieve().body(new ParameterizedTypeReference<>() {
                    });
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.debug("Failed to fetch candidate internships for {}: {}", candidateUserId, ex.getMessage());
            return List.of();
        }
    }

    public List<MentorAssignedCandidateRow> getMentorAssignedCandidates(UUID mentorId, String mentorEmail) {
        if (mentorId == null && !StringUtils.hasText(mentorEmail))
            return List.of();
        try {
            ApiResponse<List<MentorAssignedCandidateRow>> res = withInternalToken(
                    restClient.get().uri(uriBuilder -> {
                        var b = uriBuilder.path("/api/v1/profiles/internal/mentor/assigned-candidates");
                        if (mentorId != null)
                            b.queryParam("mentorId", mentorId.toString());
                        if (StringUtils.hasText(mentorEmail))
                            b.queryParam("mentorEmail", mentorEmail.trim());
                        return b.build();
                    })).retrieve().body(new ParameterizedTypeReference<>() {
                    });
            return res != null && res.data() != null ? res.data() : List.of();
        } catch (Exception ex) {
            log.warn("Failed to fetch mentor assigned candidates from profile-service: {}", ex.getMessage());
            return List.of();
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
