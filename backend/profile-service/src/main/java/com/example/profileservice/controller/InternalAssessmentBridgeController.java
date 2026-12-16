package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Internal bridge endpoints in profile-service consumed by assessment-service.
 */
@RestController
@RequestMapping("/api/v1/profiles/internal")
public class InternalAssessmentBridgeController {

    private static final int SEARCH_LIMIT = 500;
    private static final int BATCH_LIMIT = 500;

    private final CandidateProfileRepository profileRepository;
    private final JdbcTemplate jdbcTemplate;
    private final String internalServiceToken;

    public InternalAssessmentBridgeController(
            CandidateProfileRepository profileRepository,
            JdbcTemplate jdbcTemplate,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.profileRepository = profileRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.internalServiceToken = internalServiceToken == null ? "" : internalServiceToken.trim();
    }

    public record CandidateSummary(
            UUID userId,
            String fullName,
            String email,
            String classCode,
            String visibility
    ) {}

    public record InternshipSummary(
            List<Double> normalizedFinalScores,
            boolean hasAnyInternshipTask
    ) {}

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
            BigDecimal avgTaskScore
    ) {}

    public record InternshipTaskRow(
            UUID taskId,
            String title,
            BigDecimal acceptedScore,
            OffsetDateTime acceptedAt,
            String batchName
    ) {}

    @GetMapping("/visibility/{userId}")
    public ResponseEntity<ApiResponse<Boolean>> checkVisibility(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        boolean visible = profileRepository.findByUserId(userId)
                .map(p -> p.getVisibility() == Visibility.PUBLIC)
                .orElse(false);
        return ResponseEntity.ok(ApiResponse.success("OK", visible));
    }

    @GetMapping("/candidates/{userId}")
    public ResponseEntity<ApiResponse<CandidateSummary>> getCandidateSummary(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        return profileRepository.findByUserId(userId)
                .map(p -> ResponseEntity.ok(ApiResponse.success("OK", toSummary(p))))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Candidate not found")));
    }

    @PostMapping("/candidates/batch")
    public ResponseEntity<ApiResponse<List<CandidateSummary>>> getCandidateSummaries(
            @RequestBody(required = false) List<UUID> userIds,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        if (userIds == null || userIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("OK", List.of()));
        }
        List<UUID> limitedIds = userIds.stream().filter(Objects::nonNull).distinct().limit(BATCH_LIMIT).toList();
        List<CandidateSummary> result = profileRepository.findAllById(limitedIds).stream()
                .map(this::toSummary)
                .toList();
        return ResponseEntity.ok(ApiResponse.success("OK", result));
    }

    @GetMapping("/candidates/search")
    public ResponseEntity<ApiResponse<List<CandidateSummary>>> searchCandidates(
            @RequestParam(required = false, defaultValue = "") String keyword,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        String normalized = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<CandidateSummary> result = jdbcTemplate.query("""
                SELECT user_id, full_name, email, class_code, visibility
                FROM candidate_profiles
                WHERE (? = ''
                    OR LOWER(COALESCE(full_name, '')) LIKE CONCAT('%', ?, '%')
                    OR LOWER(COALESCE(email, '')) LIKE CONCAT('%', ?, '%')
                    OR LOWER(COALESCE(class_code, '')) LIKE CONCAT('%', ?, '%'))
                ORDER BY CASE WHEN LOWER(COALESCE(email, '')) LIKE '%@rikkeijobs.loadtest' THEN 1 ELSE 0 END ASC,
                         COALESCE(full_name, '') ASC,
                         created_at DESC
                LIMIT ?
                """,
                (rs, rowNum) -> new CandidateSummary(
                        rs.getObject("user_id", UUID.class),
                        rs.getString("full_name"),
                        rs.getString("email"),
                        rs.getString("class_code"),
                        rs.getString("visibility")
                ),
                normalized, normalized, normalized, normalized, SEARCH_LIMIT
        );
        return ResponseEntity.ok(ApiResponse.success("OK", result));
    }

    @GetMapping("/internships/user/{userId}/summary")
    public ResponseEntity<ApiResponse<InternshipSummary>> getInternshipSummary(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        List<BigDecimal> rawScores = jdbcTemplate.queryForList(
                "SELECT final_score FROM internships WHERE user_id = ? AND final_score IS NOT NULL",
                BigDecimal.class,
                userId
        );
        List<Double> normalized = new ArrayList<>(rawScores.size());
        for (BigDecimal raw : rawScores) {
            if (raw != null) {
                double val = raw.doubleValue();
                normalized.add(val > 10.0 ? val / 10.0 : val);
            }
        }
        Integer taskCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM internship_tasks t
                JOIN internships i ON i.id = t.internship_id
                WHERE i.user_id = ?
                """,
                Integer.class,
                userId
        );
        return ResponseEntity.ok(ApiResponse.success(
                "OK",
                new InternshipSummary(normalized, taskCount != null && taskCount > 0)
        ));
    }

    @GetMapping("/internships/mentor")
    public ResponseEntity<ApiResponse<List<MentorInternshipRow>>> getMentorInternships(
            @RequestParam String email,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        if (!StringUtils.hasText(email)) {
            return ResponseEntity.ok(ApiResponse.success("OK", List.of()));
        }
        List<MentorInternshipRow> rows = jdbcTemplate.query("""
                SELECT i.id AS internship_id,
                       i.user_id,
                       cp.full_name,
                       cp.email,
                       i.batch_id,
                       i.batch_name,
                       i.group_name,
                       i.topic_name,
                       i.start_date,
                       i.end_date,
                       i.final_score,
                       COUNT(t.id) AS task_count,
                       AVG(t.accepted_score) AS avg_task_score
                FROM internships i
                LEFT JOIN candidate_profiles cp ON cp.user_id = i.user_id
                LEFT JOIN internship_tasks t ON t.internship_id = i.id
                WHERE LOWER(TRIM(i.mentor_email)) = LOWER(TRIM(?))
                GROUP BY i.id, i.user_id, cp.full_name, cp.email,
                         i.batch_id, i.batch_name, i.group_name, i.topic_name,
                         i.start_date, i.end_date, i.final_score
                ORDER BY i.end_date DESC NULLS LAST, cp.full_name ASC
                """,
                (rs, rowNum) -> {
                    Date start = rs.getDate("start_date");
                    Date end = rs.getDate("end_date");
                    return new MentorInternshipRow(
                            rs.getObject("internship_id", UUID.class),
                            rs.getObject("user_id", UUID.class),
                            rs.getString("full_name"),
                            rs.getString("email"),
                            rs.getString("batch_id"),
                            rs.getString("batch_name"),
                            rs.getString("group_name"),
                            rs.getString("topic_name"),
                            start != null ? start.toLocalDate() : null,
                            end != null ? end.toLocalDate() : null,
                            rs.getBigDecimal("final_score"),
                            rs.getLong("task_count"),
                            rs.getBigDecimal("avg_task_score")
                    );
                },
                email.trim()
        );
        return ResponseEntity.ok(ApiResponse.success("OK", rows));
    }

    @GetMapping("/internships/user/{userId}/tasks")
    public ResponseEntity<ApiResponse<List<InternshipTaskRow>>> getCandidateInternshipTasks(
            @PathVariable UUID userId,
            @RequestParam(required = false) String mentorEmail,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        StringBuilder sql = new StringBuilder("""
                SELECT t.id AS task_id,
                       t.title,
                       t.accepted_score,
                       t.accepted_at,
                       i.batch_name
                FROM internship_tasks t
                JOIN internships i ON i.id = t.internship_id
                WHERE i.user_id = ?
                """);
        List<Object> params = new ArrayList<>();
        params.add(userId);
        if (StringUtils.hasText(mentorEmail)) {
            sql.append(" AND LOWER(TRIM(i.mentor_email)) = LOWER(TRIM(?))");
            params.add(mentorEmail.trim());
        }
        sql.append(" ORDER BY t.accepted_at DESC NULLS LAST, t.title ASC");

        List<InternshipTaskRow> rows = jdbcTemplate.query(
                sql.toString(),
                (rs, rowNum) -> {
                    Timestamp ts = rs.getTimestamp("accepted_at");
                    return new InternshipTaskRow(
                            rs.getObject("task_id", UUID.class),
                            rs.getString("title"),
                            rs.getBigDecimal("accepted_score"),
                            ts != null ? ts.toInstant().atOffset(ZoneOffset.UTC) : null,
                            rs.getString("batch_name")
                    );
                },
                params.toArray()
        );
        return ResponseEntity.ok(ApiResponse.success("OK", rows));
    }

    private CandidateSummary toSummary(CandidateProfile p) {
        return new CandidateSummary(
                p.getUserId(),
                p.getFullName(),
                p.getEmail(),
                p.getClassCode(),
                p.getVisibility() != null ? p.getVisibility().name() : null
        );
    }

    private boolean isAuthorized(String requestToken) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            return true;
        }
        return !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
    }

    private <T> ResponseEntity<ApiResponse<T>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
    }
}
