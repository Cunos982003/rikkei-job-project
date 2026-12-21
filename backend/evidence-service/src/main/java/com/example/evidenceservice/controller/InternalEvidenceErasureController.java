package com.example.evidenceservice.controller;

import com.example.evidenceservice.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/profiles/internal")
@RequiredArgsConstructor
public class InternalEvidenceErasureController {

    private final JdbcTemplate jdbcTemplate;

    @Value("${app.internal.service-token:${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}}")
    private String internalServiceToken;

    @Operation(summary = "Xóa erase người dùng bằng chứng dữ liệu (nội bộ)")
    @DeleteMapping("/{userId}/erasure")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> eraseUserEvidenceData(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        jdbcTemplate.update("DELETE FROM evidence_reports WHERE user_id = ?", userId);
        jdbcTemplate.update("UPDATE evidence_reports SET reporter_id = NULL WHERE reporter_id = ?", userId);
        jdbcTemplate.update(
                "UPDATE evidence_reports SET assigned_mentor_email = NULL WHERE assigned_mentor_id = ?",
                userId);
        jdbcTemplate.update("UPDATE violation_reports SET reporter_id = NULL WHERE reporter_id = ?", userId);
        jdbcTemplate.update(
                "UPDATE violation_reports SET target_label = 'Người dùng đã xóa' WHERE target_id = ?",
                userId);
        jdbcTemplate.update(
                "UPDATE intern_complaints SET violating_user_name = 'Người dùng đã xóa', violating_user_email = NULL WHERE violating_user_id = ?",
                userId);
        jdbcTemplate.update(
                "UPDATE intern_complaints SET replacement_user_name = 'Người dùng đã xóa', replacement_user_email = NULL WHERE replacement_user_id = ?",
                userId);
        jdbcTemplate.update(
                "UPDATE intern_complaints SET hr_name = 'Người dùng đã xóa' WHERE hr_user_id = ?",
                userId);
        jdbcTemplate.update(
                "UPDATE intern_complaints SET mentor_name = 'Người dùng đã xóa', mentor_email = NULL WHERE mentor_id = ?",
                userId);
        jdbcTemplate.update(
                "UPDATE intern_complaint_histories SET actor_name = 'Người dùng đã xóa' WHERE actor_id = ?",
                userId);
        jdbcTemplate.update(
                "UPDATE intern_complaint_histories SET replacement_user_name = 'Người dùng đã xóa' WHERE replacement_user_id = ?",
                userId);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa và ẩn danh dữ liệu bằng chứng của ứng viên", null));
    }

    private boolean isAuthorized(String providedToken) {
        if (internalServiceToken != null && !internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && MessageDigest.isEqual(
                        providedToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.trim().getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_INTERNAL_SERVICE".equals(a.getAuthority()));
    }
}
