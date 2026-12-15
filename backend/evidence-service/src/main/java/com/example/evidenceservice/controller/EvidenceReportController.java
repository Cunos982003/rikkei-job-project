package com.example.evidenceservice.controller;

import com.example.evidenceservice.common.ApiResponse;
import com.example.evidenceservice.common.PageData;
import com.example.evidenceservice.dto.CreateEvidenceReportRequest;
import com.example.evidenceservice.dto.CreateViolationReportRequest;
import com.example.evidenceservice.dto.ResolveReportRequest;
import com.example.evidenceservice.entity.EvidenceReport;
import com.example.evidenceservice.entity.ViolationReport;
import com.example.evidenceservice.service.EvidenceReportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class EvidenceReportController {

    private final EvidenceReportService reportService;

    @PostMapping("/reports")
    public ResponseEntity<ApiResponse<EvidenceReport>> createEvidenceReport(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody CreateEvidenceReportRequest request
    ) {
        if (userId == null && (userRole == null || userRole.isBlank())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        EvidenceReport created = reportService.createEvidenceReport(request, userId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Gửi báo sai bằng chứng thành công", created));
    }

    @GetMapping("/reports/me")
    public ResponseEntity<ApiResponse<PageData<EvidenceReport>>> listMyEvidenceReports(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size
    ) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy lịch sử báo sai của tôi thành công",
                reportService.listMyEvidenceReports(userId, page, size)));
    }

    @GetMapping("/reports")
    public ResponseEntity<ApiResponse<PageData<EvidenceReport>>> listEvidenceReports(
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "userId", required = false) UUID userId,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size
    ) {
        ResponseEntity<ApiResponse<PageData<EvidenceReport>>> authError = requireRoles(userRole, "ADMIN", "STAFF");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách báo sai bằng chứng thành công",
                reportService.listEvidenceReports(status, userId, page, size)));
    }

    @PostMapping("/reports/{id}/resolve")
    public ResponseEntity<ApiResponse<EvidenceReport>> resolveEvidenceReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        ResponseEntity<ApiResponse<EvidenceReport>> authError = requireRoles(userRole, "ADMIN");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Phê duyệt xử lý báo sai bằng chứng thành công",
                reportService.handleEvidenceReport(id, "RESOLVED", request, adminId)));
    }

    @PostMapping("/reports/{id}/reject")
    public ResponseEntity<ApiResponse<EvidenceReport>> rejectEvidenceReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        ResponseEntity<ApiResponse<EvidenceReport>> authError = requireRoles(userRole, "ADMIN");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Từ chối yêu cầu báo sai bằng chứng thành công",
                reportService.handleEvidenceReport(id, "REJECTED", request, adminId)));
    }

    @PostMapping("/violations")
    public ResponseEntity<ApiResponse<ViolationReport>> createViolationReport(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody CreateViolationReportRequest request
    ) {
        if (userId == null && (userRole == null || userRole.isBlank())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        ViolationReport created = reportService.createViolationReport(request, userId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Gửi báo cáo vi phạm thành công", created));
    }

    @GetMapping("/violations")
    public ResponseEntity<ApiResponse<PageData<ViolationReport>>> listViolationReports(
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "targetType", required = false) String targetType,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size
    ) {
        ResponseEntity<ApiResponse<PageData<ViolationReport>>> authError = requireRoles(userRole, "ADMIN", "STAFF");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách báo cáo vi phạm thành công",
                reportService.listViolationReports(status, targetType, page, size)));
    }

    @PostMapping("/violations/{id}/resolve")
    public ResponseEntity<ApiResponse<ViolationReport>> resolveViolationReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        ResponseEntity<ApiResponse<ViolationReport>> authError = requireRoles(userRole, "ADMIN");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Xử lý báo cáo vi phạm thành công",
                reportService.handleViolationReport(id, "RESOLVED", request.reason(), Boolean.TRUE.equals(request.closeTarget()), adminId)));
    }

    @PostMapping("/violations/{id}/dismiss")
    public ResponseEntity<ApiResponse<ViolationReport>> dismissViolationReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        ResponseEntity<ApiResponse<ViolationReport>> authError = requireRoles(userRole, "ADMIN");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Bỏ qua báo cáo vi phạm thành công",
                reportService.handleViolationReport(id, "DISMISSED", request.reason(), false, adminId)));
    }

    private <T> ResponseEntity<ApiResponse<T>> requireRoles(String userRole, String... allowedRoles) {
        if (userRole == null || userRole.isBlank()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        String normalized = userRole.trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring(5);
        }
        for (String allowed : allowedRoles) {
            if (allowed.equals(normalized)) {
                return null;
            }
        }
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này"));
    }
}
