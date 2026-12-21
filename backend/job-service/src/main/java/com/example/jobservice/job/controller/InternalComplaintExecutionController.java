package com.example.jobservice.job.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.job.service.ComplaintExecutionService;
import com.example.jobservice.job.service.ComplaintExecutionService.*;
import com.example.jobservice.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;

@RestController
@Tag(name = "Private JD Interns & Complaint Execution Facade", description = "API xem học viên JD nội bộ, hạn chế kỷ luật và facade thực thi khiếu nại")
public class InternalComplaintExecutionController {

    private final ComplaintExecutionService executionService;
    private final String internalServiceToken;

    public InternalComplaintExecutionController(
            ComplaintExecutionService executionService,
            @Value("${app.internal-service-token:${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}}") String internalServiceToken) {
        this.executionService = executionService;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @GetMapping("/api/v1/jobs/internal/{jobId}/enrollment-context/{candidateId}")
    @Operation(summary = "Xác thực ngữ cảnh ghi danh học viên cho evidence-service lúc tạo khiếu nại")
    public ResponseEntity<ApiResponse<EnrollmentContextDto>> getEnrollmentContext(
            @PathVariable UUID jobId,
            @PathVariable UUID candidateId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực dịch vụ nội bộ", (EnrollmentContextDto) null));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", executionService.getEnrollmentContext(jobId, candidateId)));
    }

    @PostMapping("/api/v1/jobs/internal/{jobId}/execute-complaint-action")
    @Operation(summary = "Facade thực thi nguyên tử (idempotent) phương án xử lý khiếu nại học viên")
    public ResponseEntity<ApiResponse<ExecuteComplaintActionResponse>> executeComplaintAction(
            @PathVariable UUID jobId,
            @RequestBody ExecuteComplaintActionRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực dịch vụ nội bộ", (ExecuteComplaintActionResponse) null));
        }
        ExecuteComplaintActionResponse response = executionService.executeComplaintAction(jobId, request);
        return ResponseEntity.ok(ApiResponse.success("Đã thực thi phương án xử lý khiếu nại", response));
    }

    @PostMapping({"/api/v1/jobs/internal/complaints/{complaintId}/compensate", "/jobs/internal/complaints/{complaintId}/compensate"})
    @Operation(summary = "Hoàn tác khiếu nại ở trạng thái lỗi thực thi (nội bộ)")
    public ResponseEntity<ApiResponse<java.util.Map<String, Object>>> compensateComplaintAction(
            @PathVariable UUID complaintId,
            @RequestBody(required = false) CompensateComplaintRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực dịch vụ nội bộ", null));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Đã hoàn tác khiếu nại",
                executionService.compensateComplaintAction(complaintId, request)));
    }

    @PostMapping({"/api/v1/jobs/internal/ioc-enrollments/release", "/jobs/internal/ioc-enrollments/release"})
    @Operation(summary = "Giải phóng học viên thực tập IOC khi đóng JD hoặc hoàn thành đợt (nội bộ)")
    public ResponseEntity<ApiResponse<java.util.Map<String, Object>>> releaseIocEnrollments(
            @RequestBody ReleaseIocEnrollmentsRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực dịch vụ nội bộ", null));
        }
        int released = executionService.releaseIocEnrollments(request);
        return ResponseEntity.ok(ApiResponse.success("Đã giải phóng học viên thực tập IOC", java.util.Map.of("releasedCount", released)));
    }

    @GetMapping({"/api/v1/jobs/{jobId}/enrolled-interns", "/jobs/{jobId}/enrolled-interns"})
    @PreAuthorize("hasAnyRole('HR', 'MENTOR', 'STAFF', 'ADMIN')")
    @Operation(summary = "Danh sách học viên tham gia JD nội bộ kèm kỹ năng và lịch đợt IOC")
    public ResponseEntity<ApiResponse<EnrolledInternsResponse>> getEnrolledInterns(
            @PathVariable UUID jobId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách học viên tham gia thực tập thành công",
                executionService.getEnrolledInternsDetail(jobId, principal)));
    }

    @GetMapping("/api/v1/staff/intern-restrictions")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Danh sách học viên đang bị đình chỉ/thu hồi quyền thực tập nội bộ")
    public ResponseEntity<ApiResponse<List<DisciplinaryRestrictionDto>>> listActiveRestrictions() {
        return ResponseEntity.ok(ApiResponse.success("OK", executionService.listActiveRestrictions()));
    }

    @PostMapping("/api/v1/staff/intern-restrictions/{id}/lift")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Gỡ bỏ hạn chế tham gia thực tập nội bộ cho học viên")
    public ResponseEntity<ApiResponse<DisciplinaryRestrictionDto>> liftRestriction(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal staff) {
        UUID staffId = staff != null ? staff.getId() : null;
        return ResponseEntity.ok(ApiResponse.success("Đã gỡ bỏ hạn chế thực tập nội bộ", executionService.liftRestriction(id, staffId)));
    }

    private boolean isAuthorized(String requestToken) {
        return !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
    }
}
