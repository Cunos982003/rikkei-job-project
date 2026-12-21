package com.example.assessmentservice.controller;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.entity.ScoreWeight;
import com.example.assessmentservice.service.AdminScoreWeightService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/admin/score-weights")
@RequiredArgsConstructor
public class AdminScoreWeightController {

    private final AdminScoreWeightService adminScoreWeightService;

    public record WeightUpdateRequest(
            @NotBlank String source,
            @NotNull BigDecimal weight
    ) {}

    public record BulkWeightUpdateRequest(
            @Valid @NotNull List<WeightUpdateRequest> weights
    ) {}

    @Operation(summary = "Lấy tất cả trọng số")
    @GetMapping
    public ResponseEntity<ApiResponse<List<ScoreWeight>>> getAllWeights(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {

        requireAdmin(adminId, role);
        List<ScoreWeight> weights = adminScoreWeightService.getAllWeights();
        return ResponseEntity.ok(ApiResponse.success("Lấy trọng số thành công", weights));
    }

    @Operation(summary = "Cập nhật trọng số")
    @PutMapping
    public ResponseEntity<ApiResponse<List<ScoreWeight>>> updateWeights(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @Valid @RequestBody BulkWeightUpdateRequest request) {

        requireAdmin(adminId, role);
        List<AdminScoreWeightService.WeightUpdateRequest> serviceRequests = request.weights().stream()
                .map(w -> new AdminScoreWeightService.WeightUpdateRequest(w.source(), w.weight()))
                .toList();
        List<ScoreWeight> updated = adminScoreWeightService.updateWeights(serviceRequests, adminId);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật trọng số thành công", updated));
    }

    @Operation(summary = "Tạo mới / gửi initialize default trọng số")
    @PostMapping("/initialize")
    public ResponseEntity<ApiResponse<Void>> initializeDefaultWeights(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role) {

        requireAdmin(adminId, role);
        adminScoreWeightService.initializeDefaultWeights(adminId);
        return ResponseEntity.ok(ApiResponse.success("Khởi tạo trọng số mặc định thành công", null));
    }

    private void requireAdmin(UUID adminId, String role) {
        if (adminId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }
        String normalized = role == null ? "" : role.trim().toUpperCase().replace("ROLE_", "");
        if (!"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ ADMIN mới được quản lý trọng số");
        }
    }
}
