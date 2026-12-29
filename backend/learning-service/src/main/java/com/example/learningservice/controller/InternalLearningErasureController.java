package com.example.learningservice.controller;

import com.example.learningservice.model.dto.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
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
@RequestMapping("/api/v1/learning/internal")
@RequiredArgsConstructor
public class InternalLearningErasureController {

    private final JdbcTemplate jdbcTemplate;

    @Value("${app.internal.service-token:${app.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}}")
    private String internalServiceToken;

    @Operation(summary = "Xóa dữ liệu học tập theo GDPR (nội bộ)")
    @DeleteMapping("/{userId}/erasure")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> eraseUserLearningData(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ", null));
        }
        jdbcTemplate.update(
                "DELETE FROM learning_path_steps WHERE path_id IN (SELECT id FROM learning_paths WHERE user_id = ?)",
                userId);
        jdbcTemplate.update("DELETE FROM learning_paths WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM gap_results WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM enrollments WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM candidate_targets WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM candidate_profiles WHERE user_id = ?", userId);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa dữ liệu học tập của người dùng", null));
    }

    private boolean isAuthorized(String providedToken) {
        return internalServiceToken != null && !internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && MessageDigest.isEqual(
                        providedToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.trim().getBytes(StandardCharsets.UTF_8));
    }
}
