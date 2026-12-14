package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.skill.application.dto.ExternalRecordDto;
import com.example.profileservice.service.ProfileVisibilityService;
import com.example.profileservice.service.SkillRecomputeService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.*;
import java.time.LocalDate;
import java.util.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
public class InternshipController {
    private final JdbcTemplate jdbc;
    private final SkillRecomputeService recompute;
    private final ProfileVisibilityService visibility;
    private final RestClient pmClient;
    private final String studentId;
    private final CandidateProfileRepository profileRepository;

    public InternshipController(JdbcTemplate jdbc, SkillRecomputeService recompute, ProfileVisibilityService visibility,
            @Value("${integrations.pm.base-url:http://localhost:9000}") String pmBaseUrl,
            @Value("${integrations.pm.student-id:std-001}") String studentId,
            CandidateProfileRepository profileRepository) {
        this.jdbc = jdbc;
        this.recompute = recompute;
        this.visibility = visibility;
        this.pmClient = RestClient.builder().baseUrl(pmBaseUrl).build();
        this.studentId = studentId;
        this.profileRepository = profileRepository;
    }

    @GetMapping("/me/internships")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> syncAndGet(@RequestHeader(value = "X-User-Id", required = false) UUID userId,
                                                 @RequestHeader(value = "X-PM-Student-Id", required = false) String pmStudentId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        String externalId = pmStudentId == null || pmStudentId.isBlank() ? studentId : pmStudentId;
        JsonNode records;
        try {
            records = pmClient.get().uri("/pm/students/{id}/internships", externalId).retrieve().body(JsonNode.class);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(ApiResponse.error(HttpStatus.BAD_GATEWAY, "Không thể lấy dữ liệu thực tập từ lms-pm"));
        }
        if (records == null || !records.isArray()) {
            return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thực tập thành công", List.of()));
        }
        List<ExternalRecordDto> evidence = new ArrayList<>();
        for (JsonNode item : records) {
            String batchId = item.path("batchId").asText();
            UUID internshipId = upsertInternship(userId, item, batchId);
            upsertTasks(internshipId, item.path("tasks"));
            String topic = item.path("topicName").asText();
            String group = item.path("groupName").asText();
            String description = item.path("description").isMissingNode() ? null : item.path("description").asText();
            String techStack = item.path("techStack").isMissingNode() ? null : item.path("techStack").asText();
            String repoUrl = item.path("repoUrl").isMissingNode() ? null : item.path("repoUrl").asText();
            String demoUrl = item.path("demoUrl").isMissingNode() ? null : item.path("demoUrl").asText();
            LocalDate startDate = item.path("startDate").isMissingNode() || item.path("startDate").isNull() ? null : LocalDate.parse(item.path("startDate").asText());
            LocalDate endDate = item.path("endDate").isMissingNode() || item.path("endDate").isNull() ? null : LocalDate.parse(item.path("endDate").asText());

            jdbc.update("INSERT INTO portfolio_projects(user_id,source,source_ref,name,role,description,tech_stack,repo_url,demo_url,start_date,end_date,visible,sort_order,internship_id) " +
                    "VALUES (?, 'IOC', ?, ?, ?, ?, ?, ?, ?, ?, ?, true, 0, ?) " +
                    "ON CONFLICT(user_id,source,source_ref) DO UPDATE SET " +
                    "name=EXCLUDED.name, role=EXCLUDED.role, description=EXCLUDED.description, tech_stack=EXCLUDED.tech_stack, " +
                    "repo_url=EXCLUDED.repo_url, demo_url=EXCLUDED.demo_url, start_date=EXCLUDED.start_date, end_date=EXCLUDED.end_date, " +
                    "visible=EXCLUDED.visible, sort_order=EXCLUDED.sort_order, internship_id=EXCLUDED.internship_id",
                    userId, batchId, topic, "Thực tập sinh – " + group, description, techStack, repoUrl, demoUrl, startDate, endDate, internshipId);
            if (item.hasNonNull("finalScore")) {
                short score = (short) Math.min(100, Math.max(0, Math.round(item.path("finalScore").floatValue() * 10)));
                String normalizedTopic = topic.toLowerCase(Locale.ROOT);
                String code = normalizedTopic.contains("java") || normalizedTopic.contains("backend") || normalizedTopic.contains("thanh toán")
                        ? "JAVA_BACKEND" : "IOC_JAVA";
                evidence.add(new ExternalRecordDto("PM", code, topic, score, OffsetDateTime.now()));
            }
        }
        if (!evidence.isEmpty()) recompute.recomputeSkills(userId, evidence);
        List<Map<String, Object>> result = jdbc.queryForList(
                "SELECT i.* FROM internships i WHERE i.user_id=? ORDER BY i.start_date DESC NULLS LAST, i.batch_id",
                userId);
        if (!result.isEmpty()) {
            List<UUID> ids = result.stream().map(r -> (UUID) r.get("id")).filter(Objects::nonNull).toList();
            Map<UUID, List<Map<String, Object>>> tasksMap = new HashMap<>();
            if (!ids.isEmpty()) {
                String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
                List<Map<String, Object>> taskRows = jdbc.queryForList(
                        "SELECT internship_id, id, title, accepted_score, accepted_at FROM internship_tasks WHERE internship_id IN ("
                                + placeholders + ") ORDER BY accepted_at",
                        ids.toArray());
                for (Map<String, Object> tr : taskRows) {
                    UUID iid = (UUID) tr.get("internship_id");
                    if (iid != null) {
                        tasksMap.computeIfAbsent(iid, k -> new ArrayList<>()).add(tr);
                    }
                }
            }
            for (Map<String, Object> row : result) {
                UUID iid = (UUID) row.get("id");
                row.put("tasks", iid != null ? tasksMap.getOrDefault(iid, List.of()) : List.of());
            }
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thực tập thành công", result));
    }

    @GetMapping("/{userId}/internships")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getUserInternships(@PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId) {
        if (requesterId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        if (!visibility.canViewProfile(requesterId, userId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ"));
        }
        List<Map<String, Object>> result = jdbc.queryForList(
                "SELECT i.* FROM internships i WHERE i.user_id=? ORDER BY i.start_date DESC NULLS LAST, i.batch_id",
                userId);
        if (!result.isEmpty()) {
            List<UUID> ids = result.stream().map(r -> (UUID) r.get("id")).filter(Objects::nonNull).toList();
            Map<UUID, List<Map<String, Object>>> tasksMap = new HashMap<>();
            if (!ids.isEmpty()) {
                String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
                List<Map<String, Object>> taskRows = jdbc.queryForList(
                        "SELECT internship_id, id, title, accepted_score, accepted_at FROM internship_tasks WHERE internship_id IN ("
                                + placeholders + ") ORDER BY accepted_at",
                        ids.toArray());
                for (Map<String, Object> tr : taskRows) {
                    UUID iid = (UUID) tr.get("internship_id");
                    if (iid != null) {
                        tasksMap.computeIfAbsent(iid, k -> new ArrayList<>()).add(tr);
                    }
                }
            }
            for (Map<String, Object> row : result) {
                UUID iid = (UUID) row.get("id");
                row.put("tasks", iid != null ? tasksMap.getOrDefault(iid, List.of()) : List.of());
            }
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thực tập thành công", result));
    }

    /**
     * Internal endpoint: Get all candidates with their latest internship batch info for evaluation
     */
    @GetMapping("/internal/candidates-for-evaluation")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getCandidatesForEvaluation(
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        // Verify internal service token
        String expectedToken = System.getenv("INTERNAL_SERVICE_TOKEN");
        if (expectedToken == null || expectedToken.isBlank()) {
            expectedToken = "internal-service-token"; // default fallback
        }
        String providedToken = authHeader != null ? authHeader.replace("Bearer ", "") : "";
        if (!expectedToken.equals(providedToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Invalid internal service token"));
        }

        // Get all candidate profiles
        List<CandidateProfile> profiles = profileRepository.findAll();

        List<Map<String, Object>> result = new ArrayList<>();
        for (CandidateProfile profile : profiles) {
            // Get latest internship for this user
            List<Map<String, Object>> internships = jdbc.queryForList(
                    "SELECT i.batch_id, i.batch_name FROM internships i WHERE i.user_id=? ORDER BY i.start_date DESC NULLS LAST, i.batch_id LIMIT 1",
                    profile.getUserId());

            UUID batchId = null;
            String batchName = null;
            if (!internships.isEmpty()) {
                Map<String, Object> internship = internships.get(0);
                batchId = (UUID) internship.get("batch_id");
                batchName = (String) internship.get("batch_name");
            }

            Map<String, Object> candidate = new LinkedHashMap<>();
            candidate.put("userId", profile.getUserId().toString());
            candidate.put("fullName", profile.getFullName());
            candidate.put("email", profile.getEmail());
            candidate.put("program", profile.getProgram());
            candidate.put("batchId", batchId != null ? batchId.toString() : null);
            candidate.put("batchName", batchName);
            result.add(candidate);
        }

        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên cho đánh giá thành công", result));
    }

    /**
     * Internal endpoint: Get candidate's latest internship batch info by userId
     */
    @GetMapping("/internal/{userId}/internships/latest")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCandidateLatestInternship(
            @PathVariable UUID userId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        // Verify internal service token
        String expectedToken = System.getenv("INTERNAL_SERVICE_TOKEN");
        if (expectedToken == null || expectedToken.isBlank()) {
            expectedToken = "internal-service-token"; // default fallback
        }
        String providedToken = authHeader != null ? authHeader.replace("Bearer ", "") : "";
        if (!expectedToken.equals(providedToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Invalid internal service token"));
        }

        // Get latest internship for this user
        List<Map<String, Object>> internships = jdbc.queryForList(
                "SELECT i.batch_id, i.batch_name FROM internships i WHERE i.user_id=? ORDER BY i.start_date DESC NULLS LAST, i.batch_id LIMIT 1",
                userId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("userId", userId.toString());
        if (!internships.isEmpty()) {
            Map<String, Object> internship = internships.get(0);
            UUID batchId = (UUID) internship.get("batch_id");
            String batchName = (String) internship.get("batch_name");
            result.put("batchId", batchId != null ? batchId.toString() : null);
            result.put("batchName", batchName);
        } else {
            result.put("batchId", null);
            result.put("batchName", null);
        }

        return ResponseEntity.ok(ApiResponse.success("Lấy thông tin batch mới nhất thành công", result));
    }

    private UUID upsertInternship(UUID userId, JsonNode row, String batchId) {
        return jdbc.queryForObject("INSERT INTO internships(user_id,batch_id,batch_name,group_name,topic_name,mentor_email,start_date,end_date,final_score,synced_at) " +
                "VALUES (?,?,?,?,?,?,NULL,NULL,?,now()) ON CONFLICT(user_id,batch_id) DO UPDATE SET batch_name=EXCLUDED.batch_name, group_name=EXCLUDED.group_name, " +
                "topic_name=EXCLUDED.topic_name, mentor_email=EXCLUDED.mentor_email, final_score=EXCLUDED.final_score, synced_at=now() RETURNING id",
                UUID.class, userId, batchId, text(row,"batchName"), text(row,"groupName"), text(row,"topicName"), text(row,"mentorEmail"), decimal(row,"finalScore"));
    }

    private void upsertTasks(UUID internshipId, JsonNode tasks) {
        if (!tasks.isArray()) return;
        Set<String> current = new HashSet<>();
        for (JsonNode task : tasks) {
            String title = text(task,"title"); current.add(title);
            jdbc.update("INSERT INTO internship_tasks(internship_id,title,accepted_score,accepted_at) VALUES (?,?,?,?) " +
                    "ON CONFLICT(internship_id,title) DO UPDATE SET accepted_score=EXCLUDED.accepted_score, accepted_at=EXCLUDED.accepted_at",
                    internshipId, title, decimal(task,"acceptedScore"), instant(task,"acceptedAt"));
        }
        if (current.isEmpty()) jdbc.update("DELETE FROM internship_tasks WHERE internship_id=?", internshipId);
        else jdbc.update("DELETE FROM internship_tasks WHERE internship_id=? AND title <> ALL (?)", internshipId, current.toArray(String[]::new));
    }
    private static String text(JsonNode node, String field) { return node.path(field).isMissingNode() || node.path(field).isNull() ? null : node.path(field).asText(); }
    private static BigDecimal decimal(JsonNode node, String field) { return node.path(field).isNumber() ? node.path(field).decimalValue() : null; }
    private static OffsetDateTime instant(JsonNode node, String field) { String value=text(node,field); return value == null ? null : OffsetDateTime.parse(value); }
}
