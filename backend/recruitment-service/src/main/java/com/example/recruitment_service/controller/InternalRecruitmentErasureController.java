package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.storage.CvSnapshotStorage;
import com.example.recruitment_service.websocket.InterviewRoomSignalingHandler;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruitments/internal")
public class InternalRecruitmentErasureController {

    private final JdbcTemplate jdbcTemplate;
    private final String internalServiceToken;
    private final Path recordingRoot;
    private InterviewRoomSignalingHandler signalingHandler;
    private CvSnapshotStorage cvSnapshotStorage;

    public InternalRecruitmentErasureController(
            JdbcTemplate jdbcTemplate,
            @Value("${app.integrations.internal-service-token:${app.internal-service-token:${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}}}") String internalServiceToken) {
        this(jdbcTemplate, internalServiceToken, "uploads/recruitments/recordings");
    }

    @Autowired
    public InternalRecruitmentErasureController(
            JdbcTemplate jdbcTemplate,
            @Value("${app.integrations.internal-service-token:${app.internal-service-token:${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}}}") String internalServiceToken,
            @Value("${app.interview.recording-directory:uploads/recruitments/recordings}") String recordingDir) {
        this.jdbcTemplate = jdbcTemplate;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
        this.recordingRoot = Path.of(recordingDir).toAbsolutePath().normalize();
    }

    @Autowired(required = false)
    public void setSignalingHandler(InterviewRoomSignalingHandler signalingHandler) {
        this.signalingHandler = signalingHandler;
    }

    @Autowired(required = false)
    public void setCvSnapshotStorage(CvSnapshotStorage cvSnapshotStorage) {
        this.cvSnapshotStorage = cvSnapshotStorage;
    }

    @Operation(summary = "Xóa và ẩn danh dữ liệu tuyển dụng theo GDPR (nội bộ)")
    @DeleteMapping("/{userId}/erasure")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> eraseUserRecruitmentData(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ", null));
        }

        List<UUID> activeScheduleIds = jdbcTemplate.queryForList(
                "SELECT s.id FROM interview_schedules s "
                        + "JOIN interview_rounds r ON r.id = s.round_id "
                        + "JOIN recruitments rec ON rec.id = r.recruitment_id "
                        + "WHERE rec.user_id = ? AND s.status = 'SCHEDULED'",
                UUID.class,
                userId);

        List<UUID> recruitmentIds = jdbcTemplate.queryForList(
                "SELECT id FROM recruitments WHERE user_id = ?",
                UUID.class,
                userId);
        List<UUID> allScheduleIds = jdbcTemplate.queryForList(
                "SELECT s.id FROM interview_schedules s "
                        + "JOIN interview_rounds r ON r.id = s.round_id "
                        + "JOIN recruitments rec ON rec.id = r.recruitment_id "
                        + "WHERE rec.user_id = ?",
                UUID.class,
                userId);
        List<String> recordingPaths = jdbcTemplate.queryForList(
                "SELECT s.recording_path FROM interview_schedules s "
                        + "JOIN interview_rounds r ON r.id = s.round_id "
                        + "JOIN recruitments rec ON rec.id = r.recruitment_id "
                        + "WHERE rec.user_id = ? AND s.recording_path IS NOT NULL",
                String.class,
                userId);

        jdbcTemplate.update(
                "UPDATE interview_schedules SET status = CASE WHEN status = 'SCHEDULED' THEN 'CANCELLED' ELSE status END, "
                        + "recording_path = NULL, recording_status = 'NONE', recording_size_bytes = NULL, updated_at = NOW() "
                        + "WHERE round_id IN ("
                        + "  SELECT r.id FROM interview_rounds r JOIN recruitments rec ON rec.id = r.recruitment_id WHERE rec.user_id = ?"
                        + ")",
                userId);
        jdbcTemplate.update(
                "UPDATE interview_slots SET status = 'CANCELLED' "
                        + "WHERE status IN ('OPEN', 'PICKED') AND round_id IN ("
                        + "  SELECT r.id FROM interview_rounds r JOIN recruitments rec ON rec.id = r.recruitment_id WHERE rec.user_id = ?"
                        + ")",
                userId);
        jdbcTemplate.update(
                "UPDATE offers SET status = 'DECLINED', decline_reason = 'GDPR_ERASURE', updated_at = NOW() "
                        + "WHERE status = 'SENT' AND application_id IN (SELECT id FROM recruitments WHERE user_id = ?)",
                userId);
        jdbcTemplate.update(
                "UPDATE recruitments SET candidate_email = NULL, cv_snapshot_url = NULL, cover_letter = NULL, updated_at = NOW() "
                        + "WHERE user_id = ?",
                userId);
        jdbcTemplate.update(
                "UPDATE internship_placements SET status = 'CANCELLED', updated_at = NOW() "
                        + "WHERE user_id = ? AND status = 'PLACED'",
                userId);
        jdbcTemplate.update("DELETE FROM shortlists WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM contact_grants WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM evaluation_links WHERE user_id = ?", userId);

        List<UUID> activeIdsSnapshot = activeScheduleIds != null ? List.copyOf(activeScheduleIds) : List.of();
        List<UUID> recIdsSnapshot = recruitmentIds != null ? List.copyOf(recruitmentIds) : List.of();
        List<UUID> allScheduleSnapshot = allScheduleIds != null ? List.copyOf(allScheduleIds) : List.of();
        List<String> recPathsSnapshot = recordingPaths != null ? List.copyOf(recordingPaths) : List.of();

        Runnable afterCommitCleanup = () -> {
            if (signalingHandler != null && !activeIdsSnapshot.isEmpty()) {
                for (UUID scheduleId : activeIdsSnapshot) {
                    try {
                        signalingHandler.closeRoom(scheduleId, "GDPR_ERASURE");
                    } catch (Exception ignored) {
                    }
                }
            }
            deletePhysicalFilesQuietly(recIdsSnapshot, allScheduleSnapshot, recPathsSnapshot);
        };
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            afterCommitCleanup.run();
                        }
                    });
        } else {
            afterCommitCleanup.run();
        }
        return ResponseEntity.ok(ApiResponse.success("Đã xóa và ẩn danh dữ liệu tuyển dụng của người dùng", null));
    }

    private void deletePhysicalFilesQuietly(
            List<UUID> recruitmentIds,
            List<UUID> scheduleIds,
            List<String> recordingPaths) {
        if (cvSnapshotStorage != null) {
            for (UUID recId : recruitmentIds) {
                try {
                    cvSnapshotStorage.delete(recId);
                } catch (Exception ignored) {
                }
            }
        }
        for (String rawPath : recordingPaths) {
            if (rawPath == null || rawPath.isBlank()) {
                continue;
            }
            try {
                Path candidate = Path.of(rawPath);
                Path resolved = candidate.isAbsolute()
                        ? candidate.normalize()
                        : recordingRoot.resolve(candidate).normalize();
                if (resolved.startsWith(recordingRoot)) {
                    Files.deleteIfExists(resolved);
                }
            } catch (Exception ignored) {
            }
        }
        for (UUID scheduleId : scheduleIds) {
            for (String ext : List.of(".mp4", ".webm")) {
                try {
                    Path mediaFile = recordingRoot.resolve(scheduleId + ext).normalize();
                    if (mediaFile.startsWith(recordingRoot)) {
                        Files.deleteIfExists(mediaFile);
                    }
                } catch (Exception ignored) {
                }
            }
            try {
                Path tmpDir = recordingRoot.resolve("tmp").resolve(scheduleId.toString()).normalize();
                if (tmpDir.startsWith(recordingRoot) && Files.exists(tmpDir)) {
                    try (var walk = Files.walk(tmpDir)) {
                        walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                            try {
                                Files.deleteIfExists(path);
                            } catch (Exception ignored) {
                            }
                        });
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    private boolean isAuthorized(String providedToken) {
        return !internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && MessageDigest.isEqual(
                        providedToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.getBytes(StandardCharsets.UTF_8));
    }
}
