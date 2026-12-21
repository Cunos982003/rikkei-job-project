package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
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
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruitments/internal")
public class InternalRecruitmentErasureController {

    private final JdbcTemplate jdbcTemplate;
    private final String internalServiceToken;
    private InterviewRoomSignalingHandler signalingHandler;

    public InternalRecruitmentErasureController(
            JdbcTemplate jdbcTemplate,
            @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:${app.internal-service-token:}}}") String internalServiceToken) {
        this.jdbcTemplate = jdbcTemplate;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @Autowired(required = false)
    public void setSignalingHandler(InterviewRoomSignalingHandler signalingHandler) {
        this.signalingHandler = signalingHandler;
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

        jdbcTemplate.update(
                "UPDATE interview_schedules SET status = 'CANCELLED', updated_at = NOW() "
                        + "WHERE status = 'SCHEDULED' AND round_id IN ("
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

        if (signalingHandler != null && activeScheduleIds != null && !activeScheduleIds.isEmpty()) {
            List<UUID> scheduleIdsSnapshot = List.copyOf(activeScheduleIds);
            Runnable closeRooms = () -> {
                for (UUID scheduleId : scheduleIdsSnapshot) {
                    try {
                        signalingHandler.closeRoom(scheduleId, "GDPR_ERASURE");
                    } catch (Exception ignored) {
                    }
                }
            };
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                closeRooms.run();
                            }
                        });
            } else {
                closeRooms.run();
            }
        }
        return ResponseEntity.ok(ApiResponse.success("Đã xóa và ẩn danh dữ liệu tuyển dụng của người dùng", null));
    }

    private boolean isAuthorized(String providedToken) {
        return !internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && MessageDigest.isEqual(
                        providedToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.getBytes(StandardCharsets.UTF_8));
    }
}
