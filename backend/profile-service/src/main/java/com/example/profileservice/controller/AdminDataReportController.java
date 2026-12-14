package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.api.PageData;
import com.example.profileservice.dto.DataReportAdminResponse;
import com.example.profileservice.entity.DataReport;
import com.example.profileservice.service.AdminDataReportService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class AdminDataReportController {

    private final AdminDataReportService adminDataReportService;

    public record DataReportCreateRequest(
            @NotNull UUID evidenceId,
            @NotBlank String content
    ) {}

    public record DataReportUpdateRequest(
            @NotBlank String status,
            String resolution
    ) {}

    // Candidate endpoint - list my data reports & resolutions
    @GetMapping("/api/v1/me/data-reports")
    public ResponseEntity<ApiResponse<List<DataReportAdminResponse>>> getMyReports(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {

        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }

        List<DataReportAdminResponse> reports = adminDataReportService.getMyReports(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách báo cáo của tôi thành công", reports));
    }

    // Candidate endpoint - report evidence issue
    @PostMapping("/api/v1/me/data-reports")
    public ResponseEntity<ApiResponse<DataReportAdminResponse>> createReport(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @Valid @RequestBody DataReportCreateRequest request) {

        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }

        DataReportAdminResponse report = adminDataReportService.createReport(userId, request.evidenceId(), request.content());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("Gửi báo cáo thành công", report));
    }

    // Admin endpoints
    @GetMapping("/api/v1/admin/data-reports")
    public ResponseEntity<ApiResponse<PageData<DataReportAdminResponse>>> getReports(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {

        requireAdmin(adminId, role);

        if (page < 1) page = 1;
        if (size < 1 || size > 100) size = 20;

        Pageable pageable = PageRequest.of(page - 1, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<DataReportAdminResponse> result = adminDataReportService.getReports(status, pageable);

        PageData<DataReportAdminResponse> pageData = PageData.from(result);

        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách báo cáo thành công", pageData));
    }

    @GetMapping("/api/v1/admin/data-reports/user/{userId}")
    public ResponseEntity<ApiResponse<List<DataReportAdminResponse>>> getReportsByUser(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID userId) {

        requireAdmin(adminId, role);
        List<DataReportAdminResponse> reports = adminDataReportService.getReportsByUser(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy báo cáo theo ứng viên thành công", reports));
    }

    @PutMapping("/api/v1/admin/data-reports/{reportId}")
    public ResponseEntity<ApiResponse<DataReportAdminResponse>> updateReportStatus(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID reportId,
            @Valid @RequestBody DataReportUpdateRequest request) {

        requireAdmin(adminId, role);
        DataReportAdminResponse report = adminDataReportService.updateReportStatus(reportId, request.status(), request.resolution(), adminId);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật trạng thái báo cáo thành công", report));
    }

    private void requireAdmin(UUID adminId, String role) {
        if (adminId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }
        String normalized = role == null ? "" : role.trim().toUpperCase().replace("ROLE_", "");
        if (!"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ ADMIN mới được quản lý báo cáo");
        }
    }
}