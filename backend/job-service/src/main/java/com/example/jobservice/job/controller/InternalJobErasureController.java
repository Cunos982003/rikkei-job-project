package com.example.jobservice.job.controller;

import com.example.jobservice.common.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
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
import java.util.UUID;

@RestController
@RequestMapping({"/api/v1/jobs/internal", "/jobs/internal"})
public class InternalJobErasureController {

    private final JdbcTemplate jdbcTemplate;
    private final String internalServiceToken;

    public InternalJobErasureController(
            JdbcTemplate jdbcTemplate,
            @Value("${app.integrations.internal-service-token:${app.internal-service-token:${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:${internal.service.token:}}}}}") String internalServiceToken) {
        this.jdbcTemplate = jdbcTemplate;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @Operation(summary = "Xóa và ẩn danh dữ liệu việc làm theo GDPR (nội bộ)")
    @DeleteMapping("/{userId}/erasure")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> eraseUserJobData(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ", null));
        }
        jdbcTemplate.update("DELETE FROM saved_jobs WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM match_scores WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM job_views WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM job_shortlists WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM job_invitations WHERE candidate_user_id = ?", userId);
        jdbcTemplate.update(
                "UPDATE job_enrolled_candidates SET candidate_name = 'Người dùng đã xóa', candidate_email = NULL, "
                        + "removed_at = CASE WHEN status = 'ACTIVE' THEN NOW() ELSE removed_at END, "
                        + "status = CASE WHEN status = 'ACTIVE' THEN 'REMOVED' ELSE status END "
                        + "WHERE user_id = ?",
                userId);
        jdbcTemplate.update(
                "UPDATE internal_internship_proposal_candidates SET candidate_name = 'Người dùng đã xóa', candidate_email = NULL WHERE user_id = ?",
                userId);
        jdbcTemplate.update(
                "UPDATE intern_disciplinary_restrictions SET active = FALSE WHERE user_id = ?",
                userId);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa và ẩn danh dữ liệu việc làm của người dùng", null));
    }

    private boolean isAuthorized(String providedToken) {
        return !internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && MessageDigest.isEqual(
                        providedToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.getBytes(StandardCharsets.UTF_8));
    }
}
