package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.service.InternshipSyncService;
import org.springframework.beans.factory.annotation.Autowired;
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

import io.swagger.v3.oas.annotations.Operation;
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
    private InternshipSyncService internshipSyncService;
    private com.example.profileservice.client.JobMatchStaleClient jobMatchStaleClient;

    @Autowired(required = false)
    public void setInternshipSyncService(InternshipSyncService internshipSyncService) {
        this.internshipSyncService = internshipSyncService;
    }

    @Autowired(required = false)
    public void setJobMatchStaleClient(com.example.profileservice.client.JobMatchStaleClient jobMatchStaleClient) {
        this.jobMatchStaleClient = jobMatchStaleClient;
    }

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
            BigDecimal avgTaskScore,
            long acceptedTaskCount,
            String status
    ) {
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
                BigDecimal avgTaskScore
        ) {
            this(internshipId, userId, fullName, email, batchId, batchName, groupName, topicName,
                    startDate, endDate, finalScore, taskCount, avgTaskScore, 0L, "ACTIVE");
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
                long acceptedTaskCount
        ) {
            this(internshipId, userId, fullName, email, batchId, batchName, groupName, topicName,
                    startDate, endDate, finalScore, taskCount, avgTaskScore, acceptedTaskCount, "ACTIVE");
        }
    }

    public record InternshipTaskRow(
            UUID taskId,
            String title,
            BigDecimal acceptedScore,
            OffsetDateTime acceptedAt,
            String batchName
    ) {}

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
            BigDecimal avgTaskScore
    ) {}

    public record MentorAssignedCandidateRow(
            UUID userId,
            String fullName,
            String email,
            String classCode,
            List<String> batchIds,
            List<UUID> jobIds,
            int internshipCount,
            long acceptedTaskCount
    ) {}

    @Operation(summary = "Kiểm tra trạng thái công khai (nội bộ)")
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

    @Operation(summary = "Lấy ứng viên tổng hợp (nội bộ)")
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

    @Operation(summary = "Lấy ứng viên summaries (nội bộ)")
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

    @Operation(summary = "Tìm kiếm ứng viên (nội bộ)")
    @GetMapping("/candidates/search")
    public ResponseEntity<ApiResponse<List<CandidateSummary>>> searchCandidates(
            @RequestParam(required = false, defaultValue = "") String keyword,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        String normalized = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<CandidateSummary> rawRows = jdbcTemplate.query("""
                SELECT user_id, full_name, email, class_code, visibility
                FROM candidate_profiles
                WHERE (? = ''
                    OR LOWER(COALESCE(full_name, '')) LIKE CONCAT('%', ?, '%')
                    OR LOWER(COALESCE(email, '')) LIKE CONCAT('%', ?, '%')
                    OR LOWER(COALESCE(class_code, '')) LIKE CONCAT('%', ?, '%'))
                ORDER BY CASE WHEN LOWER(COALESCE(email, '')) LIKE '%@rikkeijobs.loadtest' THEN 1 ELSE 0 END ASC,
                         CASE WHEN COALESCE(TRIM(class_code), '') <> '' THEN 0 ELSE 1 END ASC,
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
                normalized, normalized, normalized, normalized, SEARCH_LIMIT * 2
        );
        Map<String, CandidateSummary> deduped = new LinkedHashMap<>();
        for (CandidateSummary row : rawRows) {
            if (row == null || row.userId() == null) continue;
            String emailKey = StringUtils.hasText(row.email())
                    ? "email:" + row.email().trim().toLowerCase(Locale.ROOT)
                    : "id:" + row.userId();
            deduped.putIfAbsent(emailKey, row);
            if (deduped.size() >= SEARCH_LIMIT) {
                break;
            }
        }
        return ResponseEntity.ok(ApiResponse.success("OK", new ArrayList<>(deduped.values())));
    }

    @Operation(summary = "Lấy thực tập IOC tổng hợp (nội bộ)")
    @GetMapping("/internships/user/{userId}/summary")
    public ResponseEntity<ApiResponse<InternshipSummary>> getInternshipSummary(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        List<BigDecimal> rawScores = jdbcTemplate.queryForList(
                "SELECT final_score FROM internships WHERE user_id = ? AND final_score IS NOT NULL AND COALESCE(status, 'ACTIVE') = 'ACTIVE'",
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
                  AND COALESCE(i.status, 'ACTIVE') = 'ACTIVE'
                """,
                Integer.class,
                userId
        );
        return ResponseEntity.ok(ApiResponse.success(
                "OK",
                new InternshipSummary(normalized, taskCount != null && taskCount > 0)
        ));
    }

    public ResponseEntity<ApiResponse<List<MentorInternshipRow>>> getMentorInternships(
            String email,
            String requestToken) {
        return getMentorInternships(email, false, requestToken);
    }

    @Operation(summary = "Lấy Mentor thực tập IOC (nội bộ)")
    @GetMapping("/internships/mentor")
    public ResponseEntity<ApiResponse<List<MentorInternshipRow>>> getMentorInternships(
            @RequestParam String email,
            @RequestParam(defaultValue = "false") boolean includeEnded,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        if (!StringUtils.hasText(email)) {
            return ResponseEntity.ok(ApiResponse.success("OK", List.of()));
        }
        String statusPredicate = includeEnded
                ? "COALESCE(i.status, 'ACTIVE') <> 'REMOVED'"
                : "COALESCE(i.status, 'ACTIVE') = 'ACTIVE'";
        String sql = """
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
                       COALESCE(i.status, 'ACTIVE') AS internship_status,
                       COUNT(t.id) AS task_count,
                       COUNT(CASE WHEN t.accepted_score IS NOT NULL THEN 1 END) AS accepted_task_count,
                       AVG(t.accepted_score) AS avg_task_score
                FROM internships i
                LEFT JOIN candidate_profiles cp ON cp.user_id = i.user_id
                LEFT JOIN internship_tasks t ON t.internship_id = i.id
                WHERE LOWER(TRIM(i.mentor_email)) = LOWER(TRIM(?))
                  AND %s
                GROUP BY i.id, i.user_id, cp.full_name, cp.email,
                         i.batch_id, i.batch_name, i.group_name, i.topic_name,
                         i.start_date, i.end_date, i.final_score, i.status
                ORDER BY i.end_date DESC NULLS LAST, cp.full_name ASC
                """.formatted(statusPredicate);
        List<MentorInternshipRow> rows = jdbcTemplate.query(
                sql,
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
                            rs.getBigDecimal("avg_task_score"),
                            rs.getLong("accepted_task_count"),
                            rs.getString("internship_status")
                    );
                },
                email.trim()
        );
        return ResponseEntity.ok(ApiResponse.success("OK", rows));
    }

    @Operation(summary = "Lấy ứng viên thực tập IOC nhiệm vụ (nội bộ)")
    @GetMapping("/internships/user/{userId}/tasks")
    public ResponseEntity<ApiResponse<List<InternshipTaskRow>>> getCandidateInternshipTasks(
            @PathVariable UUID userId,
            @RequestParam(required = false) String mentorEmail,
            @RequestParam(required = false) String batchId,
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
                  AND COALESCE(i.status, 'ACTIVE') IN ('ACTIVE', 'COMPLETED', 'CLOSED')
                """);
        List<Object> params = new ArrayList<>();
        params.add(userId);
        if (StringUtils.hasText(mentorEmail)) {
            sql.append(" AND LOWER(TRIM(i.mentor_email)) = LOWER(TRIM(?))");
            params.add(mentorEmail.trim());
        }
        if (StringUtils.hasText(batchId)) {
            sql.append(" AND i.batch_id = ?");
            params.add(batchId.trim());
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

    @Operation(summary = "Ghi danh nội bộ tin tuyển dụng (JD) thực tập IOC")
    @PostMapping("/internships/enroll")
    public ResponseEntity<ApiResponse<Map<String, Object>>> enrollPrivateJobInternships(
            @RequestBody InternshipSyncService.EnrollPrivateJobInternshipsCommand command,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        int synced = internshipSyncService != null ? internshipSyncService.enrollPrivateJobInternships(command) : 0;
        return ResponseEntity.ok(ApiResponse.success("Đồng bộ thực tập IOC thành công", Map.of("syncedCount", synced)));
    }

    @Operation(summary = "Hủy ghi danh nội bộ tin tuyển dụng (JD) thực tập IOC")
    @PostMapping("/internships/unenroll")
    public ResponseEntity<ApiResponse<Map<String, Object>>> unenrollPrivateJobInternship(
            @RequestBody InternshipSyncService.UnenrollPrivateJobInternshipCommand command,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        boolean removed = internshipSyncService != null && internshipSyncService.unenrollPrivateJobInternship(command);
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật gỡ thực tập IOC", Map.of("removed", removed)));
    }

    @Operation(summary = "Cập nhật trạng thái thực tập IOC theo vòng đời (nội bộ)")
    @PostMapping("/internships/status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateInternshipStatus(
            @RequestBody InternshipSyncService.UpdateInternshipStatusCommand command,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        int updated = internshipSyncService != null ? internshipSyncService.updateInternshipStatus(command) : 0;
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật trạng thái thực tập IOC", Map.of("updatedCount", updated)));
    }

    @Operation(summary = "Chuyển hồ sơ ứng viên sang PRIVATE khi bị khóa hoặc đổi vai trò ở auth-service (nội bộ)")
    @PostMapping("/{userId}/force-private")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> forceProfilePrivate(
            @PathVariable UUID userId,
            @RequestBody(required = false) Map<String, Object> body,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        int updated = jdbcTemplate.update(
                "UPDATE candidate_profiles SET visibility = 'PRIVATE', consent_withdrawn_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP "
                        + "WHERE user_id = ? AND visibility <> 'PRIVATE'",
                userId);
        if (updated > 0 && jobMatchStaleClient != null) {
            Runnable markStale = () -> jobMatchStaleClient.markStaleForUser(userId);
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                markStale.run();
                            }
                        });
            } else {
                markStale.run();
            }
        }
        return ResponseEntity.ok(ApiResponse.success("Đã chuyển hồ sơ về trạng thái PRIVATE", Map.of("updated", updated > 0)));
    }

    @Operation(summary = "Lấy ứng viên thực tập IOC (nội bộ)")
    @GetMapping("/internships/user/{userId}")
    public ResponseEntity<ApiResponse<List<CandidateInternshipDetailRow>>> getCandidateInternships(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        List<CandidateInternshipDetailRow> rows = jdbcTemplate.query("""
                SELECT i.id AS internship_id,
                       i.user_id,
                       i.batch_id,
                       i.batch_name,
                       i.group_name,
                       i.topic_name,
                       i.job_id,
                       i.job_title,
                       i.company_name,
                       i.mentor_id,
                       i.mentor_email,
                       i.start_date,
                       i.end_date,
                       i.final_score,
                       COUNT(t.id) AS task_count,
                       AVG(t.accepted_score) AS avg_task_score
                FROM internships i
                LEFT JOIN internship_tasks t ON t.internship_id = i.id
                WHERE i.user_id = ?
                  AND COALESCE(i.status, 'ACTIVE') IN ('ACTIVE', 'COMPLETED', 'CLOSED')
                GROUP BY i.id, i.user_id, i.batch_id, i.batch_name, i.group_name, i.topic_name,
                         i.job_id, i.job_title, i.company_name, i.mentor_id, i.mentor_email,
                         i.start_date, i.end_date, i.final_score
                ORDER BY i.end_date DESC NULLS LAST, i.batch_id ASC
                """,
                (rs, rowNum) -> {
                    Date start = rs.getDate("start_date");
                    Date end = rs.getDate("end_date");
                    return new CandidateInternshipDetailRow(
                            rs.getObject("internship_id", UUID.class),
                            rs.getObject("user_id", UUID.class),
                            rs.getString("batch_id"),
                            rs.getString("batch_name"),
                            rs.getString("group_name"),
                            rs.getString("topic_name"),
                            rs.getObject("job_id", UUID.class),
                            rs.getString("job_title"),
                            rs.getString("company_name"),
                            rs.getObject("mentor_id", UUID.class),
                            rs.getString("mentor_email"),
                            start != null ? start.toLocalDate() : null,
                            end != null ? end.toLocalDate() : null,
                            rs.getBigDecimal("final_score"),
                            rs.getLong("task_count"),
                            rs.getBigDecimal("avg_task_score")
                    );
                },
                userId
        );
        return ResponseEntity.ok(ApiResponse.success("OK", rows));
    }

    @Operation(summary = "Lấy Mentor được phân công ứng viên (nội bộ)")
    @GetMapping("/mentor/assigned-candidates")
    public ResponseEntity<ApiResponse<List<MentorAssignedCandidateRow>>> getMentorAssignedCandidates(
            @RequestParam(required = false) UUID mentorId,
            @RequestParam(required = false) String mentorEmail,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return unauthorized();
        }
        if (mentorId == null && !StringUtils.hasText(mentorEmail)) {
            return ResponseEntity.ok(ApiResponse.success("OK", List.of()));
        }
        String normalizedEmail = StringUtils.hasText(mentorEmail) ? mentorEmail.trim().toLowerCase(Locale.ROOT) : "";

        Map<UUID, Set<String>> batchesByUser = new LinkedHashMap<>();
        Map<UUID, Set<UUID>> jobsByUser = new LinkedHashMap<>();
        Map<UUID, Integer> internCountByUser = new HashMap<>();
        Map<UUID, Long> taskCountByUser = new HashMap<>();

        // 1. From internships table (PM sync + Private JD sync)
        List<Map<String, Object>> internRows = jdbcTemplate.queryForList("""
                SELECT i.user_id, i.batch_id, i.job_id, COUNT(t.id) AS task_count
                FROM internships i
                LEFT JOIN internship_tasks t ON t.internship_id = i.id
                WHERE COALESCE(i.status, 'ACTIVE') IN ('ACTIVE', 'COMPLETED', 'CLOSED')
                  AND ((? IS NOT NULL AND i.mentor_id = ?)
                       OR (? <> '' AND LOWER(TRIM(COALESCE(i.mentor_email, ''))) = ?))
                GROUP BY i.id, i.user_id, i.batch_id, i.job_id
                """,
                mentorId, mentorId, normalizedEmail, normalizedEmail);

        for (Map<String, Object> r : internRows) {
            UUID uid = (UUID) r.get("user_id");
            if (uid == null) continue;
            batchesByUser.computeIfAbsent(uid, k -> new LinkedHashSet<>());
            jobsByUser.computeIfAbsent(uid, k -> new LinkedHashSet<>());
            Object b = r.get("batch_id");
            if (b != null && !b.toString().isBlank()) batchesByUser.get(uid).add(b.toString());
            Object j = r.get("job_id");
            if (j instanceof UUID jid) jobsByUser.get(uid).add(jid);
            internCountByUser.merge(uid, 1, Integer::sum);
            Object tc = r.get("task_count");
            if (tc instanceof Number n) taskCountByUser.merge(uid, n.longValue(), Long::sum);
        }

        // 2. From mentor_candidate_assignments table
        try {
            List<Map<String, Object>> assignRows = jdbcTemplate.queryForList("""
                    SELECT candidate_user_id, batch_id, job_id
                    FROM mentor_candidate_assignments
                    WHERE status = 'ACTIVE'
                      AND ((? IS NOT NULL AND mentor_id = ?)
                           OR (? <> '' AND LOWER(TRIM(COALESCE(mentor_email, ''))) = ?))
                    """,
                    mentorId, mentorId, normalizedEmail, normalizedEmail);
            for (Map<String, Object> r : assignRows) {
                UUID uid = (UUID) r.get("candidate_user_id");
                if (uid == null) continue;
                batchesByUser.computeIfAbsent(uid, k -> new LinkedHashSet<>());
                jobsByUser.computeIfAbsent(uid, k -> new LinkedHashSet<>());
                Object b = r.get("batch_id");
                if (b != null && !b.toString().isBlank()) batchesByUser.get(uid).add(b.toString());
                Object j = r.get("job_id");
                if (j instanceof UUID jid) jobsByUser.get(uid).add(jid);
            }
        } catch (Exception ignored) {
            // fallback if table not initialized in minimal test schema
        }

        if (batchesByUser.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("OK", List.of()));
        }

        Map<UUID, CandidateProfile> profiles = profileRepository.findAllById(batchesByUser.keySet()).stream()
                .collect(java.util.stream.Collectors.toMap(CandidateProfile::getUserId, p -> p, (a, b) -> a));

        List<MentorAssignedCandidateRow> result = new ArrayList<>();
        for (UUID uid : batchesByUser.keySet()) {
            CandidateProfile p = profiles.get(uid);
            result.add(new MentorAssignedCandidateRow(
                    uid,
                    p != null && StringUtils.hasText(p.getFullName()) ? p.getFullName() : (p != null ? p.getEmail() : uid.toString()),
                    p != null ? p.getEmail() : null,
                    p != null ? p.getClassCode() : null,
                    new ArrayList<>(batchesByUser.get(uid)),
                    new ArrayList<>(jobsByUser.getOrDefault(uid, Set.of())),
                    internCountByUser.getOrDefault(uid, 0),
                    taskCountByUser.getOrDefault(uid, 0L)
            ));
        }
        result.sort(Comparator.comparing(MentorAssignedCandidateRow::fullName, Comparator.nullsLast(String::compareToIgnoreCase)));
        return ResponseEntity.ok(ApiResponse.success("OK", result));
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
