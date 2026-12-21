package com.example.evidenceservice.controller;

import com.example.evidenceservice.common.ApiResponse;
import com.example.evidenceservice.common.PageData;
import com.example.evidenceservice.dto.CreateEvidenceReportRequest;
import com.example.evidenceservice.dto.CreateViolationReportRequest;
import com.example.evidenceservice.dto.ForwardToMentorRequest;
import com.example.evidenceservice.dto.ResolveReportRequest;
import com.example.evidenceservice.entity.EvidenceReport;
import com.example.evidenceservice.entity.ViolationReport;
import com.example.evidenceservice.service.AuthServiceClient;
import com.example.evidenceservice.service.EvidenceReportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequiredArgsConstructor
public class EvidenceReportController {

    private final EvidenceReportService reportService;
    private final AuthServiceClient authServiceClient;

    @Operation(summary = "Tạo mới bằng chứng báo cáo")
    @PostMapping("/reports")
    public ResponseEntity<ApiResponse<EvidenceReport>> createEvidenceReport(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody CreateEvidenceReportRequest request
    ) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        EvidenceReport created = reportService.createEvidenceReport(request, userId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Gửi báo sai bằng chứng thành công", created));
    }

    @Operation(summary = "Lấy danh sách bằng chứng báo cáo của tôi")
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

    @Operation(summary = "Lấy danh sách bằng chứng báo cáo")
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

    @Operation(summary = "Xử lý bằng chứng báo cáo")
    @PostMapping("/reports/{id}/resolve")
    public ResponseEntity<ApiResponse<EvidenceReport>> resolveEvidenceReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        if (adminId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        ResponseEntity<ApiResponse<EvidenceReport>> authError = requireRoles(userRole, "ADMIN");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Phê duyệt xử lý báo sai bằng chứng thành công",
                reportService.handleEvidenceReport(id, "RESOLVED", request, adminId)));
    }

    @Operation(summary = "Từ chối bằng chứng báo cáo")
    @PostMapping("/reports/{id}/reject")
    public ResponseEntity<ApiResponse<EvidenceReport>> rejectEvidenceReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        if (adminId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        ResponseEntity<ApiResponse<EvidenceReport>> authError = requireRoles(userRole, "ADMIN");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Từ chối yêu cầu báo sai bằng chứng thành công",
                reportService.handleEvidenceReport(id, "REJECTED", request, adminId)));
    }

    @Operation(summary = "Lấy danh sách khả dụng Mentor")
    @GetMapping("/reports/mentors")
    public ResponseEntity<ApiResponse<List<AuthServiceClient.UserSummary>>> listAvailableMentors(
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestParam(value = "q", required = false) String q
    ) {
        ResponseEntity<ApiResponse<List<AuthServiceClient.UserSummary>>> authError = requireRoles(userRole, "ADMIN", "STAFF");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách Mentor thành công",
                authServiceClient.listMentors(q)));
    }

    @Operation(summary = "Tạo mới / gửi forward tới Mentor")
    @PostMapping("/reports/{id}/forward-mentor")
    public ResponseEntity<ApiResponse<EvidenceReport>> forwardToMentor(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ForwardToMentorRequest request
    ) {
        if (adminId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        ResponseEntity<ApiResponse<EvidenceReport>> authError = requireRoles(userRole, "ADMIN");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Đã chuyển yêu cầu báo sai cho Mentor kiểm tra",
                reportService.forwardEvidenceReportToMentor(id, request, adminId)));
    }

    @Operation(summary = "Lấy danh sách Mentor bằng chứng báo cáo")
    @GetMapping("/reports/mentor")
    public ResponseEntity<ApiResponse<PageData<EvidenceReport>>> listMentorEvidenceReports(
            @RequestHeader(value = "X-User-Id", required = false) UUID mentorId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size
    ) {
        if (mentorId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        ResponseEntity<ApiResponse<PageData<EvidenceReport>>> authError = requireRoles(userRole, "MENTOR", "ADMIN");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách báo sai được giao thành công",
                reportService.listMentorEvidenceReports(mentorId, status, page, size)));
    }

    @Operation(summary = "Tạo mới / gửi Mentor resolve bằng chứng báo cáo")
    @PostMapping("/reports/{id}/mentor-resolve")
    public ResponseEntity<ApiResponse<EvidenceReport>> mentorResolveEvidenceReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID mentorId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        if (mentorId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        ResponseEntity<ApiResponse<EvidenceReport>> authError = requireRoles(userRole, "MENTOR");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Mentor đã xử lý báo sai bằng chứng thành công",
                reportService.handleMentorEvidenceReport(id, "RESOLVED", request, mentorId)));
    }

    @Operation(summary = "Tạo mới / gửi Mentor từ chối bằng chứng báo cáo")
    @PostMapping("/reports/{id}/mentor-reject")
    public ResponseEntity<ApiResponse<EvidenceReport>> mentorRejectEvidenceReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID mentorId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        if (mentorId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        ResponseEntity<ApiResponse<EvidenceReport>> authError = requireRoles(userRole, "MENTOR");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Mentor đã từ chối yêu cầu báo sai bằng chứng",
                reportService.handleMentorEvidenceReport(id, "REJECTED", request, mentorId)));
    }

    @Operation(summary = "Tạo mới vi phạm báo cáo")
    @PostMapping("/violations")
    public ResponseEntity<ApiResponse<ViolationReport>> createViolationReport(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody CreateViolationReportRequest request
    ) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        ViolationReport created = reportService.createViolationReport(request, userId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Gửi báo cáo vi phạm thành công", created));
    }

    @Operation(summary = "Lấy danh sách vi phạm báo cáo")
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

    @Operation(summary = "Xử lý vi phạm báo cáo")
    @PostMapping("/violations/{id}/resolve")
    public ResponseEntity<ApiResponse<ViolationReport>> resolveViolationReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        if (adminId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
        ResponseEntity<ApiResponse<ViolationReport>> authError = requireRoles(userRole, "ADMIN");
        if (authError != null) return authError;
        return ResponseEntity.ok(ApiResponse.success(
                "Xử lý báo cáo vi phạm thành công",
                reportService.handleViolationReport(id, "RESOLVED", request.reason(), Boolean.TRUE.equals(request.closeTarget()), adminId)));
    }

    @Operation(summary = "Tạo mới / gửi dismiss vi phạm báo cáo")
    @PostMapping("/violations/{id}/dismiss")
    public ResponseEntity<ApiResponse<ViolationReport>> dismissViolationReport(
            @PathVariable UUID id,
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @Valid @RequestBody ResolveReportRequest request
    ) {
        if (adminId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
        }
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
