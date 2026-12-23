package com.example.evidenceservice.controller;

import com.example.evidenceservice.common.ApiResponse;
import com.example.evidenceservice.common.PageData;
import com.example.evidenceservice.dto.InternComplaintDtos.*;
import com.example.evidenceservice.service.InternComplaintService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequiredArgsConstructor
public class InternComplaintController {

        private final InternComplaintService complaintService;

        @Operation(summary = "Tạo mới khiếu nại")
        @PostMapping("/api/v1/hr/intern-complaints")
        public ResponseEntity<ApiResponse<InternComplaintResponse>> createComplaint(
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestHeader(value = "X-Company-Id", required = false) UUID companyId,
                        @RequestHeader(value = "X-User-Email", required = false) String userEmail,
                        @Valid @RequestBody CreateInternComplaintRequest request) {
                ResponseEntity<ApiResponse<InternComplaintResponse>> authErr = requireRoles(userId, userRole, "HR");
                if (authErr != null)
                        return authErr;
                InternComplaintResponse created = complaintService.createComplaint(userId, companyId, userEmail,
                                request);
                return ResponseEntity.status(HttpStatus.CREATED)
                                .body(ApiResponse.created("Gửi đơn khiếu nại học viên vi phạm thành công", created));
        }

        @Operation(summary = "Lấy danh sách HR khiếu nại")
        @GetMapping("/api/v1/hr/intern-complaints")
        public ResponseEntity<ApiResponse<PageData<InternComplaintResponse>>> listHrComplaints(
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestHeader(value = "X-Company-Id", required = false) UUID companyId,
                        @RequestParam(required = false) String status,
                        @RequestParam(required = false) UUID jobId,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "50") int size) {
                ResponseEntity<ApiResponse<PageData<InternComplaintResponse>>> authErr = requireRoles(userId, userRole,
                                "HR");
                if (authErr != null)
                        return authErr;
                return ResponseEntity.ok(ApiResponse.success(
                                "Lấy danh sách khiếu nại học viên thành công",
                                complaintService.listForHr(userId, companyId, status, jobId, page, size)));
        }

        @Operation(summary = "Lấy danh sách Cán bộ khiếu nại")
        @GetMapping("/api/v1/staff/intern-complaints")
        public ResponseEntity<ApiResponse<PageData<InternComplaintResponse>>> listStaffComplaints(
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestParam(required = false) String status,
                        @RequestParam(required = false) UUID companyId,
                        @RequestParam(required = false) UUID jobId,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "50") int size) {
                ResponseEntity<ApiResponse<PageData<InternComplaintResponse>>> authErr = requireRoles(userId, userRole,
                                "STAFF", "ADMIN");
                if (authErr != null)
                        return authErr;
                return ResponseEntity.ok(ApiResponse.success(
                                "Lấy danh sách khiếu nại học viên thành công",
                                complaintService.listForStaff(status, companyId, jobId, page, size)));
        }

        @Operation(summary = "Tạo mới / gửi Cán bộ duyệt step1")
        @PostMapping("/api/v1/staff/intern-complaints/{id}/review")
        public ResponseEntity<ApiResponse<InternComplaintResponse>> staffReviewStep1(
                        @PathVariable UUID id,
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestHeader(value = "X-User-Email", required = false) String userEmail,
                        @Valid @RequestBody StaffStep1ReviewRequest request) {
                ResponseEntity<ApiResponse<InternComplaintResponse>> authErr = requireRoles(userId, userRole, "STAFF",
                                "ADMIN");
                if (authErr != null)
                        return authErr;
                return ResponseEntity.ok(ApiResponse.success(
                                "Cập nhật kết quả duyệt đơn khiếu nại thành công",
                                complaintService.staffReviewStep1(id, userId, userRole, userEmail, request)));
        }

        @Operation(summary = "Tạo mới / gửi Cán bộ resolution decision")
        @PostMapping("/api/v1/staff/intern-complaints/{id}/resolution-decision")
        public ResponseEntity<ApiResponse<InternComplaintResponse>> staffResolutionDecision(
                        @PathVariable UUID id,
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestHeader(value = "X-User-Email", required = false) String userEmail,
                        @Valid @RequestBody StaffStep2DecisionRequest request) {
                ResponseEntity<ApiResponse<InternComplaintResponse>> authErr = requireRoles(userId, userRole, "STAFF",
                                "ADMIN");
                if (authErr != null)
                        return authErr;
                return ResponseEntity.ok(ApiResponse.success(
                                "Xử lý quyết định phê duyệt phương án thành công",
                                complaintService.staffResolutionDecision(id, userId, userRole, userEmail, request)));
        }

        @Operation(summary = "Tạo mới / gửi retry execution")
        @PostMapping("/api/v1/staff/intern-complaints/{id}/retry-execution")
        public ResponseEntity<ApiResponse<InternComplaintResponse>> retryExecution(
                        @PathVariable UUID id,
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestHeader(value = "X-User-Email", required = false) String userEmail) {
                ResponseEntity<ApiResponse<InternComplaintResponse>> authErr = requireRoles(userId, userRole, "STAFF",
                                "ADMIN");
                if (authErr != null)
                        return authErr;
                return ResponseEntity.ok(ApiResponse.success(
                                "Đã thực hiện thử thực thi lại phương án xử lý",
                                complaintService.retryExecution(id, userId, userRole, userEmail)));
        }

        @Operation(summary = "Lấy danh sách Mentor khiếu nại")
        @GetMapping("/api/v1/mentor/intern-complaints")
        public ResponseEntity<ApiResponse<PageData<InternComplaintResponse>>> listMentorComplaints(
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestParam(required = false) String status,
                        @RequestParam(defaultValue = "0") int page,
                        @RequestParam(defaultValue = "50") int size) {
                ResponseEntity<ApiResponse<PageData<InternComplaintResponse>>> authErr = requireRoles(userId, userRole,
                                "MENTOR");
                if (authErr != null)
                        return authErr;
                return ResponseEntity.ok(ApiResponse.success(
                                "Lấy danh sách khiếu nại học viên được phân công thành công",
                                complaintService.listForMentor(userId, status, page, size)));
        }

        @Operation(summary = "Tạo mới / gửi Mentor propose resolution")
        @PostMapping("/api/v1/mentor/intern-complaints/{id}/propose-resolution")
        public ResponseEntity<ApiResponse<InternComplaintResponse>> mentorProposeResolution(
                        @PathVariable UUID id,
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestHeader(value = "X-User-Email", required = false) String userEmail,
                        @Valid @RequestBody MentorResolutionRequest request) {
                ResponseEntity<ApiResponse<InternComplaintResponse>> authErr = requireRoles(userId, userRole, "MENTOR");
                if (authErr != null)
                        return authErr;
                return ResponseEntity.ok(ApiResponse.success(
                                "Đã gửi phương án xử lý lên Cán bộ vận hành phê duyệt",
                                complaintService.mentorProposeResolution(id, userId, userEmail, request)));
        }

        @Operation(summary = "Hủy khiếu nại")
        @PostMapping("/api/v1/intern-complaints/{id}/cancel")
        public ResponseEntity<ApiResponse<InternComplaintResponse>> cancelComplaint(
                        @PathVariable UUID id,
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestHeader(value = "X-Company-Id", required = false) UUID companyId,
                        @RequestHeader(value = "X-User-Email", required = false) String userEmail,
                        @Valid @RequestBody(required = false) CancelComplaintRequest request) {
                ResponseEntity<ApiResponse<InternComplaintResponse>> authErr = requireRoles(userId, userRole, "HR",
                                "STAFF", "ADMIN");
                if (authErr != null)
                        return authErr;
                String reason = request != null ? request.reason() : null;
                return ResponseEntity.ok(ApiResponse.success(
                                "Đã hủy đơn khiếu nại",
                                complaintService.cancelComplaint(id, userId, userRole, companyId, userEmail, reason)));
        }

        @Operation(summary = "Lấy chi tiết")
        @GetMapping("/api/v1/intern-complaints/{id}")
        public ResponseEntity<ApiResponse<InternComplaintResponse>> getDetail(
                        @PathVariable UUID id,
                        @RequestHeader(value = "X-User-Id", required = false) UUID userId,
                        @RequestHeader(value = "X-User-Role", required = false) String userRole,
                        @RequestHeader(value = "X-Company-Id", required = false) UUID companyId) {
                ResponseEntity<ApiResponse<InternComplaintResponse>> authErr = requireRoles(userId, userRole, "HR",
                                "MENTOR", "STAFF", "ADMIN");
                if (authErr != null)
                        return authErr;
                return ResponseEntity.ok(ApiResponse.success(
                                "Lấy chi tiết đơn khiếu nại thành công",
                                complaintService.getDetail(id, userId, userRole, companyId)));
        }

        private <T> ResponseEntity<ApiResponse<T>> requireRoles(UUID userId, String roleHeader,
                        String... allowedRoles) {
                if (userId == null || roleHeader == null || roleHeader.isBlank()) {
                        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                                        .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực tài khoản"));
                }
                String normalized = roleHeader.trim().toUpperCase(Locale.ROOT);
                if (normalized.startsWith("ROLE_")) {
                        normalized = normalized.substring(5);
                }
                for (String allowed : allowedRoles) {
                        if (allowed.equalsIgnoreCase(normalized)) {
                                return null;
                        }
                }
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                                .body(ApiResponse.error(HttpStatus.FORBIDDEN,
                                                "Bạn không có quyền thực hiện thao tác này"));
        }
}
