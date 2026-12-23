package com.example.profileservice.service;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.ExternalMockClient;
import com.example.profileservice.client.RecruitmentPlacementClient;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.ExternalRecord;
import com.example.profileservice.entity.ManualOverride;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ExternalRecordRepository;
import com.example.profileservice.repository.ManualOverrideRepository;
import com.example.profileservice.skill.application.dto.ExternalRecordDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class InternshipSyncService {

    private final JdbcTemplate jdbc;
    private final ExternalRecordRepository externalRecordRepo;
    private final CandidateProfileRepository candidateProfileRepo;
    private final ExternalMockClient mockClient;
    private final AssessmentServiceClient assessmentServiceClient;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private ManualOverrideRepository manualOverrideRepo;

    @Autowired(required = false)
    private RecruitmentPlacementClient recruitmentPlacementClient;

    @Transactional
    public void syncUserInternships(UUID userId) {
        if (userId == null) {
            return;
        }
        List<JsonNode> payloads = new ArrayList<>();
        CandidateProfile profile = candidateProfileRepo.findById(userId).orElse(null);
        String email = profile != null ? profile.getEmail() : null;
        String studentId = mockClient.resolveStudentId(userId, email);

        JsonNode freshRecords = null;
        try {
            freshRecords = mockClient.getPmInternships(studentId);
        } catch (RuntimeException ex) {
            log.warn("Failed to fetch live PM internships for user={} (studentId={}), falling back to cached records: {}",
                    userId, studentId, ex.getMessage());
        }
        if (freshRecords != null && freshRecords.isArray() && !freshRecords.isEmpty()) {
            for (JsonNode item : freshRecords) {
                String batchId = text(item, "batchId");
                if (batchId == null || batchId.isBlank()) {
                    batchId = "IOC";
                }
                String sourceKey = "PM_" + studentId + "_" + batchId;
                ExternalRecord record = externalRecordRepo.findBySourceAndSourceKey("PM", sourceKey)
                        .orElse(ExternalRecord.builder()
                                .userId(userId)
                                .source("PM")
                                .sourceKey(sourceKey)
                                .build());

                ObjectNode payloadNode = item.isObject()
                        ? ((ObjectNode) item).deepCopy()
                        : objectMapper.createObjectNode();

                if (record.getId() != null && manualOverrideRepo != null) {
                    List<ManualOverride> overrides = manualOverrideRepo.findByRecordId(record.getId());
                    for (ManualOverride ov : overrides) {
                        try {
                            payloadNode.put(ov.getField(), Double.parseDouble(ov.getValue()));
                        } catch (NumberFormatException ignored) {
                            payloadNode.put(ov.getField(), ov.getValue());
                        }
                    }
                }

                try {
                    record.setPayload(objectMapper.writeValueAsString(payloadNode));
                    record.setSyncedAt(OffsetDateTime.now());
                    externalRecordRepo.save(record);
                } catch (Exception ex) {
                    log.warn("Failed to persist PM external_record for user={}, batch={}: {}",
                            userId, batchId, ex.getMessage());
                }
                payloads.add(payloadNode);
            }
        } else {
            List<ExternalRecord> pmRecords = externalRecordRepo.findByUserIdAndSource(userId, "PM");
            if (pmRecords != null) {
                for (ExternalRecord record : pmRecords) {
                    if (record.getPayload() == null || record.getPayload().isBlank()) {
                        continue;
                    }
                    try {
                        payloads.add(objectMapper.readTree(record.getPayload()));
                    } catch (Exception ex) {
                        log.warn("Failed to parse PM external_record payload id={} for user={}: {}",
                                record.getId(), userId, ex.getMessage());
                    }
                }
            }
        }

        if (!payloads.isEmpty()) {
            syncFromPmPayloads(userId, payloads, true);
        }
        reconcilePlacementStatusesFromRecruitment(userId);
    }

    /**
     * Đối chiếu các bản ghi internships đang ACTIVE với trạng thái placement từ recruitment-service
     * để tự đồng bộ nếu lời gọi push before/afterCommit trước đó bị lỡ.
     */
    private void reconcilePlacementStatusesFromRecruitment(UUID userId) {
        if (userId == null || recruitmentPlacementClient == null) {
            return;
        }
        List<Map<String, Object>> activeRows = jdbc.queryForList(
                "SELECT id, job_id, batch_id FROM internships WHERE user_id = ? AND COALESCE(status, 'ACTIVE') = 'ACTIVE'",
                userId);
        if (activeRows.isEmpty()) {
            return;
        }
        List<RecruitmentPlacementClient.PlacementStatusItem> placements =
                recruitmentPlacementClient.getCandidatePlacementStatuses(userId);
        if (placements == null || placements.isEmpty()) {
            return;
        }

        for (Map<String, Object> row : activeRows) {
            UUID iid = (UUID) row.get("id");
            UUID rowJobId = (UUID) row.get("job_id");
            String rowBatch = row.get("batch_id") != null ? row.get("batch_id").toString().trim() : null;
            if (iid == null) continue;

            boolean hasPlacedMatch = placements.stream().anyMatch(p ->
                    "PLACED".equalsIgnoreCase(p.status()) && matchesPlacementRow(p, rowJobId, rowBatch));
            if (hasPlacedMatch) {
                continue;
            }

            boolean hasCompletedMatch = placements.stream().anyMatch(p ->
                    "COMPLETED".equalsIgnoreCase(p.status()) && matchesPlacementRow(p, rowJobId, rowBatch));
            if (hasCompletedMatch) {
                jdbc.update(
                        "UPDATE internships SET status = 'COMPLETED', removed_at = NULL WHERE id = ? AND COALESCE(status, 'ACTIVE') = 'ACTIVE'",
                        iid);
                deactivateMentorAssignments(userId, rowJobId, rowBatch);
            }
        }
    }

    private static boolean matchesPlacementRow(
            RecruitmentPlacementClient.PlacementStatusItem p,
            UUID rowJobId,
            String rowBatch) {
        if (p == null) return false;
        if (rowJobId != null && p.jobId() != null) {
            return rowJobId.equals(p.jobId());
        }
        return rowBatch != null && !rowBatch.isBlank()
                && p.batchId() != null && rowBatch.equalsIgnoreCase(p.batchId().trim());
    }

    private void deactivateMentorAssignments(UUID uid, UUID jobId, String batchId) {
        if (uid == null) return;
        try {
            if (jobId != null) {
                jdbc.update(
                        "UPDATE mentor_candidate_assignments SET status = 'INACTIVE', updated_at = CURRENT_TIMESTAMP WHERE candidate_user_id = ? AND job_id = ?",
                        uid, jobId);
            } else if (batchId != null && !batchId.isBlank()) {
                jdbc.update(
                        "UPDATE mentor_candidate_assignments SET status = 'INACTIVE', updated_at = CURRENT_TIMESTAMP WHERE candidate_user_id = ? AND batch_id = ?",
                        uid, batchId);
            }
        } catch (Exception ignored) {
        }
    }

    @Transactional
    public void syncFromPmPayloads(UUID userId, List<JsonNode> payloads, boolean recomputeSkills) {
        if (userId == null || payloads == null || payloads.isEmpty()) {
            return;
        }
        List<ExternalRecordDto> evidence = new ArrayList<>();
        List<String> pmSourceCodes = loadDistinctPmSourceCodes();

        for (JsonNode item : payloads) {
            if (item == null || item.isNull()) {
                continue;
            }
            String batchId = text(item, "batchId");
            if (batchId == null || batchId.isBlank()) {
                continue;
            }
            LocalDate startDate = parseLocalDate(text(item, "startDate"));
            LocalDate endDate = parseLocalDate(text(item, "endDate"));

            UUID internshipId = upsertInternship(userId, item, batchId, startDate, endDate);
            upsertTasks(internshipId, item.path("tasks"));

            String topic = text(item, "topicName");
            if (topic == null) {
                topic = batchId;
            }
            String group = text(item, "groupName");
            String role = group != null && !group.isBlank() ? "Thực tập sinh – " + group : "Thực tập sinh IOC";
            String description = text(item, "description");
            String techStack = text(item, "techStack");
            String repoUrl = text(item, "repoUrl");
            String demoUrl = text(item, "demoUrl");

            jdbc.update(
                    "INSERT INTO portfolio_projects(user_id,source,source_ref,name,role,description,tech_stack,repo_url,demo_url,start_date,end_date,visible,sort_order,internship_id) "
                            + "VALUES (?, 'IOC', ?, ?, ?, ?, ?, ?, ?, ?, ?, true, 0, ?) "
                            + "ON CONFLICT(user_id,source,source_ref) DO UPDATE SET "
                            + "name=EXCLUDED.name, role=EXCLUDED.role, description=EXCLUDED.description, tech_stack=EXCLUDED.tech_stack, "
                            + "repo_url=EXCLUDED.repo_url, demo_url=EXCLUDED.demo_url, "
                            + "start_date=COALESCE(EXCLUDED.start_date, portfolio_projects.start_date), "
                            + "end_date=COALESCE(EXCLUDED.end_date, portfolio_projects.end_date), "
                            + "visible = CASE WHEN EXISTS (SELECT 1 FROM internships i2 WHERE i2.id = EXCLUDED.internship_id AND COALESCE(i2.status, 'ACTIVE') = 'REMOVED') THEN false ELSE portfolio_projects.visible END, "
                            + "sort_order=EXCLUDED.sort_order, internship_id=EXCLUDED.internship_id",
                    userId, batchId, topic, role, description, techStack, repoUrl, demoUrl, startDate, endDate, internshipId);

            if (recomputeSkills && item.hasNonNull("finalScore")) {
                short score = normalizeScoreTo100(item.path("finalScore").doubleValue());
                String sourceCode = resolvePmSourceCode(item, pmSourceCodes);
                evidence.add(new ExternalRecordDto("PM", sourceCode, topic, score, OffsetDateTime.now()));
            }
        }

        if (recomputeSkills && !evidence.isEmpty()) {
            List<ExternalRecordDto> evidenceSnapshot = List.copyOf(evidence);
            Runnable triggerRecompute = () -> assessmentServiceClient.recomputeSkills(userId, evidenceSnapshot);
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                triggerRecompute.run();
                            }
                        });
            } else {
                triggerRecompute.run();
            }
        }
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getInternshipsWithTasks(UUID userId) {
        List<Map<String, Object>> result = jdbc.queryForList(
                "SELECT i.* FROM internships i WHERE i.user_id=? AND COALESCE(i.status, 'ACTIVE') <> 'REMOVED' ORDER BY i.start_date DESC NULLS LAST, i.batch_id",
                userId);
        if (result.isEmpty()) {
            return result;
        }
        List<UUID> ids = result.stream().map(r -> (UUID) r.get("id")).filter(Objects::nonNull).toList();
        Map<UUID, List<Map<String, Object>>> tasksMap = new HashMap<>();
        if (!ids.isEmpty()) {
            String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
            List<Map<String, Object>> taskRows = jdbc.queryForList(
                    "SELECT internship_id, id, title, accepted_score, accepted_at FROM internship_tasks WHERE internship_id IN ("
                            + placeholders + ") ORDER BY accepted_at",
                    ids.toArray());
            for (Map<String, Object> tr : taskRows) {
                Map<String, Object> normalized = new LinkedHashMap<>(tr);
                normalized.put("accepted_at", toIsoString(tr.get("accepted_at")));
                UUID iid = (UUID) tr.get("internship_id");
                if (iid != null) {
                    tasksMap.computeIfAbsent(iid, k -> new ArrayList<>()).add(normalized);
                }
            }
        }
        for (Map<String, Object> row : result) {
            UUID iid = (UUID) row.get("id");
            row.put("tasks", iid != null ? tasksMap.getOrDefault(iid, List.of()) : List.of());
        }
        return result;
    }

    /**
     * TT-03: Lấy chi tiết 1 đợt thực tập (tasks nghiệm thu, điểm trung bình, số task theo tuần, nhận xét mentor DG-01).
     */
    public Optional<Map<String, Object>> getInternshipDetail(UUID userId, UUID internshipId) {
        if (userId == null || internshipId == null) {
            return Optional.empty();
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT i.* FROM internships i WHERE i.id = ? AND i.user_id = ? AND COALESCE(i.status, 'ACTIVE') <> 'REMOVED'",
                internshipId, userId);
        if (rows.isEmpty()) {
            return Optional.empty();
        }

        Map<String, Object> detail = new LinkedHashMap<>(rows.get(0));
        List<Map<String, Object>> rawTasks = jdbc.queryForList(
                "SELECT id, title, accepted_score, accepted_at FROM internship_tasks WHERE internship_id = ? ORDER BY accepted_at ASC NULLS LAST, id ASC",
                internshipId);
        List<Map<String, Object>> tasks = new ArrayList<>(rawTasks.size());
        for (Map<String, Object> t : rawTasks) {
            Map<String, Object> copy = new LinkedHashMap<>(t);
            copy.put("accepted_at", toIsoString(t.get("accepted_at")));
            tasks.add(copy);
        }
        detail.put("tasks", tasks);
        detail.put("acceptedTasksCount", tasks.size());

        BigDecimal sum = BigDecimal.ZERO;
        int scoredCount = 0;
        for (Map<String, Object> t : tasks) {
            Object s = t.get("accepted_score");
            if (s instanceof BigDecimal bd) {
                sum = sum.add(bd);
                scoredCount++;
            } else if (s instanceof Number n) {
                sum = sum.add(BigDecimal.valueOf(n.doubleValue()));
                scoredCount++;
            }
        }
        BigDecimal averageScore = scoredCount > 0
                ? sum.divide(BigDecimal.valueOf(scoredCount), 2, RoundingMode.HALF_UP)
                : null;
        detail.put("averageScore", averageScore);

        LocalDate startDate = toLocalDate(detail.get("start_date"));
        detail.put("weeklyTasks", buildWeeklyTasks(startDate, tasks));

        String batchId = detail.get("batch_id") != null ? detail.get("batch_id").toString() : null;
        detail.put("mentorComment", loadMentorComment(userId, batchId));

        String dbStatus = detail.get("status") != null
                ? detail.get("status").toString().trim().toUpperCase(java.util.Locale.ROOT)
                : "ACTIVE";
        detail.put("internshipStatus", dbStatus);
        Object finalScore = detail.get("final_score");
        if ("COMPLETED".equals(dbStatus)) {
            detail.put("status", "Đã hoàn thành");
        } else if ("CLOSED".equals(dbStatus)) {
            detail.put("status", "Đã đóng");
        } else {
            detail.put("status", finalScore != null ? "Đã có điểm" : "Đang thực tập");
        }
        return Optional.of(detail);
    }

    /**
     * TT-03: Lấy danh sách thực tập IOC cho CV công khai (/p/{token}).
     */
    public Optional<List<Map<String, Object>>> getPublicInternshipsByToken(String publicToken) {
        if (publicToken == null || publicToken.isBlank()) {
            return Optional.empty();
        }
        List<UUID> userIds = jdbc.queryForList(
                """
                SELECT c.user_id
                FROM cvs c
                JOIN candidate_profiles p ON p.user_id = c.user_id
                WHERE c.public_token = ? AND c.is_public = true AND p.visibility = 'PUBLIC'
                LIMIT 1
                """,
                UUID.class, publicToken.trim());
        if (userIds.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(getInternshipsWithTasks(userIds.get(0)));
    }

    private String loadMentorComment(UUID userId, String batchId) {
        return assessmentServiceClient.getLatestMentorComment(userId, batchId);
    }

    private static List<Map<String, Object>> buildWeeklyTasks(LocalDate startDate, List<Map<String, Object>> tasks) {
        if (tasks.isEmpty()) {
            return List.of();
        }
        LocalDate anchor = startDate;
        if (anchor == null) {
            for (Map<String, Object> t : tasks) {
                LocalDate d = toLocalDate(t.get("accepted_at"));
                if (d != null && (anchor == null || d.isBefore(anchor))) {
                    anchor = d;
                }
            }
        }
        if (anchor == null) {
            Map<String, Object> single = new LinkedHashMap<>();
            single.put("week", "Tuần 1");
            single.put("weekIndex", 1);
            single.put("count", tasks.size());
            return List.of(single);
        }

        Map<Integer, Integer> counts = new TreeMap<>();
        int maxWeek = 1;
        for (Map<String, Object> t : tasks) {
            LocalDate d = toLocalDate(t.get("accepted_at"));
            int weekIdx = d != null ? Math.max(1, (int) (ChronoUnit.DAYS.between(anchor, d) / 7) + 1) : 1;
            counts.merge(weekIdx, 1, Integer::sum);
            if (weekIdx > maxWeek) {
                maxWeek = weekIdx;
            }
        }
        List<Map<String, Object>> weekly = new ArrayList<>();
        for (int w = 1; w <= maxWeek; w++) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("week", "Tuần " + w);
            item.put("weekIndex", w);
            item.put("count", counts.getOrDefault(w, 0));
            weekly.add(item);
        }
        return weekly;
    }

    private static String toIsoString(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Timestamp ts) return ts.toInstant().toString();
        if (raw instanceof OffsetDateTime odt) return odt.toInstant().toString();
        if (raw instanceof Instant inst) return inst.toString();
        String s = raw.toString().trim();
        if (s.length() >= 19 && s.charAt(10) == ' ') {
            return s.substring(0, 10) + "T" + s.substring(11) + "Z";
        }
        return s;
    }

    private static LocalDate toLocalDate(Object raw) {
        if (raw == null) return null;
        if (raw instanceof LocalDate ld) return ld;
        if (raw instanceof Date sqlDate) return sqlDate.toLocalDate();
        if (raw instanceof Timestamp ts) return ts.toInstant().atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate();
        if (raw instanceof OffsetDateTime odt) return odt.atZoneSameInstant(ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate();
        if (raw instanceof Instant inst) return inst.atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate();
        try {
            String s = raw.toString().trim();
            return s.length() >= 10 ? LocalDate.parse(s.substring(0, 10)) : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    public String resolvePmSourceCode(JsonNode item) {
        return resolvePmSourceCode(item, loadDistinctPmSourceCodes());
    }

    private String resolvePmSourceCode(JsonNode item, List<String> pmSourceCodes) {
        String topicCode = text(item, "topicCode");
        if (topicCode != null && !topicCode.isBlank() && pmSourceCodes.contains(topicCode)) {
            return topicCode;
        }
        String batchId = text(item, "batchId");
        if (batchId != null && !batchId.isBlank() && pmSourceCodes.contains(batchId)) {
            return batchId;
        }
        String searchable = ((text(item, "topicName") != null ? text(item, "topicName") : "") + " "
                + (text(item, "techStack") != null ? text(item, "techStack") : "") + " "
                + (text(item, "groupName") != null ? text(item, "groupName") : "")).toLowerCase(Locale.ROOT);

        String bestCode = null;
        int bestScore = 0;
        for (String code : pmSourceCodes) {
            String[] tokens = code.toLowerCase(Locale.ROOT).split("[_\\-]+");
            int matched = 0;
            for (String token : tokens) {
                if (token.length() >= 2 && searchable.contains(token)) {
                    matched++;
                }
            }
            if (matched > bestScore) {
                bestScore = matched;
                bestCode = code;
            }
        }
        if (bestCode != null) {
            return bestCode;
        }
        return batchId != null && !batchId.isBlank() ? batchId : "IOC";
    }

    public static short normalizeScoreTo100(double rawScore) {
        double scaled = rawScore <= 10.0 ? rawScore * 10.0 : rawScore;
        return (short) Math.min(100, Math.max(0, Math.round(scaled)));
    }

    private List<String> loadDistinctPmSourceCodes() {
        return assessmentServiceClient.getPmSourceCodes();
    }

    private UUID upsertInternship(UUID userId, JsonNode row, String batchId, LocalDate startDate, LocalDate endDate) {
        UUID internshipId = jdbc.queryForObject(
                "INSERT INTO internships(user_id,batch_id,batch_name,group_name,topic_name,mentor_email,start_date,end_date,final_score,synced_at) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,now()) "
                        + "ON CONFLICT(user_id,batch_id) DO UPDATE SET "
                        + "batch_name=EXCLUDED.batch_name, group_name=EXCLUDED.group_name, "
                        + "topic_name=EXCLUDED.topic_name, mentor_email=COALESCE(EXCLUDED.mentor_email, internships.mentor_email), "
                        + "start_date=COALESCE(EXCLUDED.start_date, internships.start_date), "
                        + "end_date=COALESCE(EXCLUDED.end_date, internships.end_date), "
                        + "final_score=COALESCE(EXCLUDED.final_score, internships.final_score), synced_at=now() RETURNING id",
                UUID.class,
                userId,
                batchId,
                text(row, "batchName"),
                text(row, "groupName"),
                text(row, "topicName"),
                text(row, "mentorEmail"),
                startDate,
                endDate,
                decimal(row, "finalScore"));
        UUID jobId = parseUuid(text(row, "jobId"));
        UUID mentorId = parseUuid(text(row, "mentorId"));
        if (internshipId != null && (jobId != null || mentorId != null)) {
            jdbc.update(
                    "UPDATE internships SET mentor_id = COALESCE(?, mentor_id), job_id = COALESCE(?, job_id) WHERE id = ?",
                    mentorId, jobId, internshipId);
        }
        return internshipId;
    }

    public record EnrollCandidateInput(UUID userId, String email, String fullName) {}

    public record EnrollPrivateJobInternshipsCommand(
            UUID jobId,
            String jobTitle,
            String companyName,
            String batchId,
            String batchName,
            String groupName,
            String topicName,
            UUID mentorId,
            String mentorEmail,
            LocalDate startDate,
            LocalDate endDate,
            UUID actorId,
            List<EnrollCandidateInput> candidates
    ) {}

    @Transactional
    public int enrollPrivateJobInternships(EnrollPrivateJobInternshipsCommand cmd) {
        if (cmd == null || cmd.batchId() == null || cmd.batchId().isBlank()
                || cmd.candidates() == null || cmd.candidates().isEmpty()) {
            return 0;
        }
        String batchId = cmd.batchId().trim();
        String batchName = cmd.batchName() != null && !cmd.batchName().isBlank() ? cmd.batchName().trim() : batchId;
        String groupName = cmd.groupName() != null && !cmd.groupName().isBlank() ? cmd.groupName().trim() : "Nhóm thực tập nội bộ";
        String topicName = cmd.topicName() != null && !cmd.topicName().isBlank()
                ? cmd.topicName().trim()
                : (cmd.jobTitle() != null && !cmd.jobTitle().isBlank() ? cmd.jobTitle().trim() : batchName);
        String mentorEmail = cmd.mentorEmail() != null ? cmd.mentorEmail().trim() : null;

        int synced = 0;
        for (EnrollCandidateInput cand : cmd.candidates()) {
            if (cand == null || cand.userId() == null) continue;
            UUID userId = cand.userId();

            List<UUID> existingIds;
            if (cmd.jobId() != null) {
                existingIds = jdbc.queryForList(
                        "SELECT id FROM internships WHERE user_id = ? AND job_id = ?",
                        UUID.class, userId, cmd.jobId());
                if (existingIds.isEmpty()) {
                    existingIds = jdbc.queryForList(
                            "SELECT id FROM internships WHERE user_id = ? AND batch_id = ? AND (job_id IS NULL OR status = 'REMOVED')",
                            UUID.class, userId, batchId);
                }
            } else {
                existingIds = jdbc.queryForList(
                        "SELECT id FROM internships WHERE user_id = ? AND batch_id = ?",
                        UUID.class, userId, batchId);
            }
            UUID internshipId;
            if (!existingIds.isEmpty()) {
                internshipId = existingIds.get(0);
                jdbc.update("""
                        UPDATE internships
                        SET batch_name = COALESCE(?, batch_name),
                            group_name = COALESCE(?, group_name),
                            topic_name = COALESCE(?, topic_name),
                            mentor_id = COALESCE(?, mentor_id),
                            mentor_email = COALESCE(?, mentor_email),
                            job_id = COALESCE(?, job_id),
                            job_title = COALESCE(?, job_title),
                            company_name = COALESCE(?, company_name),
                            start_date = COALESCE(?, start_date),
                            end_date = COALESCE(?, end_date),
                            source = 'PRIVATE_JD',
                            status = 'ACTIVE',
                            removed_at = NULL,
                            removal_reason = NULL,
                            synced_at = CURRENT_TIMESTAMP
                        WHERE id = ?
                        """,
                        batchName, groupName, topicName, cmd.mentorId(), mentorEmail,
                        cmd.jobId(), cmd.jobTitle(), cmd.companyName(),
                        cmd.startDate(), cmd.endDate(), internshipId);
            } else {
                internshipId = UUID.randomUUID();
                jdbc.update("""
                        INSERT INTO internships(
                            id, user_id, batch_id, batch_name, group_name, topic_name,
                            mentor_id, mentor_email, job_id, job_title, company_name,
                            source, start_date, end_date, synced_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PRIVATE_JD', ?, ?, CURRENT_TIMESTAMP)
                        """,
                        internshipId, userId, batchId, batchName, groupName, topicName,
                        cmd.mentorId(), mentorEmail, cmd.jobId(), cmd.jobTitle(), cmd.companyName(),
                        cmd.startDate(), cmd.endDate());
            }

            // Ensure Portfolio project (source = IOC) exists idempotently
            String role = "Thực tập sinh – " + groupName;
            Integer existingPortfolioByInternship = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM portfolio_projects WHERE user_id = ? AND source = 'IOC' AND internship_id = ?",
                    Integer.class, userId, internshipId);
            if (existingPortfolioByInternship != null && existingPortfolioByInternship > 0) {
                jdbc.update("""
                        UPDATE portfolio_projects
                        SET name = ?, role = ?, source_ref = ?, visible = true,
                            start_date = COALESCE(?, start_date), end_date = COALESCE(?, end_date)
                        WHERE user_id = ? AND source = 'IOC' AND internship_id = ?
                        """,
                        topicName, role, batchId, cmd.startDate(), cmd.endDate(), userId, internshipId);
            } else {
                Integer existingPortfolioByBatch = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM portfolio_projects WHERE user_id = ? AND source = 'IOC' AND source_ref = ?",
                        Integer.class, userId, batchId);
                if (existingPortfolioByBatch != null && existingPortfolioByBatch > 0) {
                    jdbc.update("""
                            UPDATE portfolio_projects
                            SET name = ?, role = ?, internship_id = ?, visible = true,
                                start_date = COALESCE(?, start_date), end_date = COALESCE(?, end_date)
                            WHERE user_id = ? AND source = 'IOC' AND source_ref = ?
                            """,
                            topicName, role, internshipId, cmd.startDate(), cmd.endDate(), userId, batchId);
                } else {
                    jdbc.update("""
                            INSERT INTO portfolio_projects(
                                id, user_id, source, source_ref, name, role, start_date, end_date, visible, sort_order, internship_id
                            ) VALUES (?, ?, 'IOC', ?, ?, ?, ?, ?, true, 0, ?)
                            """,
                            UUID.randomUUID(), userId, batchId, topicName, role, cmd.startDate(), cmd.endDate(), internshipId);
                }
            }

            // Upsert mentor_candidate_assignments & deactivate any previous mentor for the same assignment (X3-09)
            if (cmd.mentorId() != null) {
                boolean hasJob = cmd.jobId() != null;
                String jobClause = hasJob ? "job_id = ?" : "job_id IS NULL";

                List<Object> deactivateArgs = new ArrayList<>(List.of(userId, batchId));
                if (hasJob) deactivateArgs.add(cmd.jobId());
                deactivateArgs.add(cmd.mentorId());
                jdbc.update(
                        "UPDATE mentor_candidate_assignments SET status = 'INACTIVE', updated_at = CURRENT_TIMESTAMP "
                                + "WHERE candidate_user_id = ? AND batch_id = ? AND " + jobClause
                                + " AND mentor_id <> ? AND status = 'ACTIVE'",
                        deactivateArgs.toArray());

                List<Object> countArgs = new ArrayList<>(List.of(cmd.mentorId(), userId, batchId));
                if (hasJob) countArgs.add(cmd.jobId());
                Integer existingAssign = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM mentor_candidate_assignments "
                                + "WHERE mentor_id = ? AND candidate_user_id = ? AND batch_id = ? AND " + jobClause,
                        Integer.class,
                        countArgs.toArray());
                if (existingAssign != null && existingAssign > 0) {
                    List<Object> reactivateArgs = new ArrayList<>();
                    reactivateArgs.add(mentorEmail);
                    reactivateArgs.add(cmd.mentorId());
                    reactivateArgs.add(userId);
                    reactivateArgs.add(batchId);
                    if (hasJob) reactivateArgs.add(cmd.jobId());
                    jdbc.update(
                            "UPDATE mentor_candidate_assignments "
                                    + "SET status = 'ACTIVE', mentor_email = COALESCE(?, mentor_email), updated_at = CURRENT_TIMESTAMP "
                                    + "WHERE mentor_id = ? AND candidate_user_id = ? AND batch_id = ? AND " + jobClause,
                            reactivateArgs.toArray());
                } else {
                    jdbc.update("""
                            INSERT INTO mentor_candidate_assignments(
                                id, mentor_id, mentor_email, candidate_user_id, batch_id, job_id, source, status, assigned_by
                            ) VALUES (?, ?, ?, ?, ?, ?, 'PRIVATE_JD', 'ACTIVE', ?)
                            """,
                            UUID.randomUUID(), cmd.mentorId(), mentorEmail != null ? mentorEmail : "",
                            userId, batchId, cmd.jobId(), cmd.actorId());
                }
            }
            synced++;
        }
        return synced;
    }

    public record UnenrollPrivateJobInternshipCommand(
            UUID jobId,
            UUID userId,
            String batchId,
            String reason
    ) {}

    @Transactional
    public boolean unenrollPrivateJobInternship(UnenrollPrivateJobInternshipCommand cmd) {
        if (cmd == null || cmd.userId() == null) {
            return false;
        }
        UUID userId = cmd.userId();
        String batchId = cmd.batchId() != null ? cmd.batchId().trim() : null;
        String reason = cmd.reason() != null ? cmd.reason().trim() : "Đã gỡ khỏi đợt thực tập nội bộ theo quyết định xử lý vi phạm";

        List<UUID> internshipIds = new ArrayList<>();
        if (cmd.jobId() != null) {
            internshipIds.addAll(jdbc.queryForList(
                    "SELECT id FROM internships WHERE user_id = ? AND job_id = ?",
                    UUID.class, userId, cmd.jobId()));
        }
        if (internshipIds.isEmpty() && batchId != null && !batchId.isBlank()) {
            internshipIds.addAll(jdbc.queryForList(
                    "SELECT id FROM internships WHERE user_id = ? AND batch_id = ?",
                    UUID.class, userId, batchId));
        }

        boolean updated = false;
        for (UUID iid : internshipIds) {
            int count = jdbc.update("""
                    UPDATE internships
                    SET status = 'REMOVED',
                        removed_at = CURRENT_TIMESTAMP,
                        removal_reason = ?
                    WHERE id = ?
                    """, reason, iid);
            if (count > 0) {
                updated = true;
            }
            jdbc.update("""
                    UPDATE portfolio_projects
                    SET visible = false
                    WHERE user_id = ? AND source = 'IOC' AND internship_id = ?
                    """, userId, iid);
        }

        if (batchId != null && !batchId.isBlank()) {
            jdbc.update("""
                    UPDATE portfolio_projects
                    SET visible = false
                    WHERE user_id = ? AND source = 'IOC' AND source_ref = ?
                    """, userId, batchId);
        }

        try {
            if (cmd.jobId() != null) {
                jdbc.update("""
                        UPDATE mentor_candidate_assignments
                        SET status = 'INACTIVE', updated_at = CURRENT_TIMESTAMP
                        WHERE candidate_user_id = ? AND job_id = ?
                        """, userId, cmd.jobId());
            } else if (batchId != null && !batchId.isBlank()) {
                jdbc.update("""
                        UPDATE mentor_candidate_assignments
                        SET status = 'INACTIVE', updated_at = CURRENT_TIMESTAMP
                        WHERE candidate_user_id = ? AND batch_id = ?
                        """, userId, batchId);
            }
        } catch (Exception ignored) {
            // optional in minimal H2 test schemas
        }

        if (updated && assessmentServiceClient != null) {
            Runnable recompute = () -> assessmentServiceClient.recomputeSkills(userId, List.of());
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                recompute.run();
                            }
                        });
            } else {
                recompute.run();
            }
        }
        return updated;
    }

    public record UpdateInternshipStatusCommand(
            UUID jobId,
            String batchId,
            List<UUID> userIds,
            String targetStatus,
            UUID actorId,
            String reason
    ) {}

    @Transactional
    public int updateInternshipStatus(UpdateInternshipStatusCommand cmd) {
        if (cmd == null) {
            return 0;
        }
        String normalizedStatus = cmd.targetStatus() != null
                ? cmd.targetStatus().trim().toUpperCase(java.util.Locale.ROOT)
                : "";
        if (!Set.of("COMPLETED", "CLOSED", "REMOVED", "ACTIVE").contains(normalizedStatus)) {
            return 0;
        }
        String batchId = cmd.batchId() != null ? cmd.batchId().trim() : null;
        if (cmd.jobId() == null && (batchId == null || batchId.isBlank())
                && (cmd.userIds() == null || cmd.userIds().isEmpty())) {
            return 0;
        }

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (cmd.jobId() != null && batchId != null && !batchId.isBlank()) {
            where.append(" AND (job_id = ? OR (job_id IS NULL AND batch_id = ?))");
            params.add(cmd.jobId());
            params.add(batchId);
        } else if (cmd.jobId() != null) {
            where.append(" AND job_id = ?");
            params.add(cmd.jobId());
        } else if (batchId != null && !batchId.isBlank()) {
            where.append(" AND batch_id = ?");
            params.add(batchId);
        }
        if (cmd.userIds() != null && !cmd.userIds().isEmpty()) {
            List<UUID> distinct = cmd.userIds().stream().filter(Objects::nonNull).distinct().toList();
            if (!distinct.isEmpty()) {
                where.append(" AND user_id IN (")
                        .append(String.join(",", Collections.nCopies(distinct.size(), "?")))
                        .append(")");
                params.addAll(distinct);
            }
        }

        List<Map<String, Object>> targetRows = jdbc.queryForList(
                "SELECT id, user_id, batch_id FROM internships" + where, params.toArray());
        if (targetRows.isEmpty()) {
            return 0;
        }

        int updated = 0;
        Set<UUID> affectedUsersForRecompute = new LinkedHashSet<>();
        boolean isRemoved = "REMOVED".equals(normalizedStatus);
        String reason = cmd.reason() != null && !cmd.reason().isBlank() ? cmd.reason().trim() : null;

        for (Map<String, Object> row : targetRows) {
            UUID iid = (UUID) row.get("id");
            UUID uid = (UUID) row.get("user_id");
            String rowBatch = row.get("batch_id") != null ? row.get("batch_id").toString() : batchId;
            if (iid == null) continue;

            if (isRemoved) {
                updated += jdbc.update(
                        "UPDATE internships SET status = 'REMOVED', removed_at = CURRENT_TIMESTAMP, removal_reason = COALESCE(?, removal_reason) WHERE id = ?",
                        reason, iid);
                if (uid != null) {
                    jdbc.update("UPDATE portfolio_projects SET visible = false WHERE user_id = ? AND source = 'IOC' AND internship_id = ?", uid, iid);
                    if (rowBatch != null && !rowBatch.isBlank()) {
                        jdbc.update("UPDATE portfolio_projects SET visible = false WHERE user_id = ? AND source = 'IOC' AND source_ref = ?", uid, rowBatch);
                    }
                    affectedUsersForRecompute.add(uid);
                }
            } else {
                updated += jdbc.update(
                        "UPDATE internships SET status = ?, removed_at = NULL WHERE id = ? AND COALESCE(status, 'ACTIVE') <> 'REMOVED'",
                        normalizedStatus, iid);
            }

            if (uid != null && (isRemoved || "CLOSED".equals(normalizedStatus) || "COMPLETED".equals(normalizedStatus))) {
                deactivateMentorAssignments(uid, cmd.jobId(), rowBatch);
            }
        }

        if (isRemoved && !affectedUsersForRecompute.isEmpty() && assessmentServiceClient != null) {
            List<UUID> usersSnapshot = List.copyOf(affectedUsersForRecompute);
            Runnable trigger = () -> {
                for (UUID uid : usersSnapshot) {
                    assessmentServiceClient.recomputeSkills(uid, List.of());
                }
            };
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                trigger.run();
                            }
                        });
            } else {
                trigger.run();
            }
        }
        return updated;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private void upsertTasks(UUID internshipId, JsonNode tasks) {
        if (tasks == null || !tasks.isArray()) {
            return;
        }
        Set<String> current = new HashSet<>();
        for (JsonNode task : tasks) {
            String title = text(task, "title");
            if (title == null || title.isBlank()) {
                continue;
            }
            current.add(title);
            jdbc.update(
                    "INSERT INTO internship_tasks(internship_id,title,accepted_score,accepted_at) VALUES (?,?,?,?) "
                            + "ON CONFLICT(internship_id,title) DO UPDATE SET accepted_score=EXCLUDED.accepted_score, accepted_at=EXCLUDED.accepted_at",
                    internshipId, title, decimal(task, "acceptedScore"), instant(task, "acceptedAt"));
        }
        if (current.isEmpty()) {
            jdbc.update("DELETE FROM internship_tasks WHERE internship_id=?", internshipId);
        } else {
            jdbc.update("DELETE FROM internship_tasks WHERE internship_id=? AND title <> ALL (?)",
                    internshipId, current.toArray(String[]::new));
        }
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).isMissingNode() || node.path(field).isNull() ? null : node.path(field).asText();
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        return node.path(field).isNumber() ? node.path(field).decimalValue() : null;
    }

    private static OffsetDateTime instant(JsonNode node, String field) {
        String value = text(node, field);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static LocalDate parseLocalDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (Exception ignored) {
            return null;
        }
    }
}
