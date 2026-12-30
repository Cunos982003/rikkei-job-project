package com.example.jobservice.job.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.company.dto.CompanyResponse;
import com.example.jobservice.company.service.CompanyService;
import com.example.jobservice.job.dto.*;
import com.example.jobservice.job.service.JobService;
import com.example.jobservice.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Tin tuyển dụng", description = "API quản lý tin tuyển dụng (JD) theo vị trí và kỹ năng yêu cầu")
public class JobController {

    private final JobService jobService;
    private final String internalServiceToken;
    private CompanyService companyService;

    @Autowired(required = false)
    public void setCompanyService(CompanyService companyService) {
        this.companyService = companyService;
    }

    public JobController(
            JobService jobService,
            @Value("${internal.service.token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.jobService = jobService;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken : "";
    }

    @PostMapping({ "/api/v1/jobs", "/jobs" })
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "Tạo mới tin tuyển dụng (Bản nháp)", description = "HR tạo bản nháp tin tuyển dụng cho công ty của mình.")
    public ResponseEntity<ApiResponse<JobResponse>> createJob(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateJobRequest request) {
        JobResponse response = jobService.createJob(principal, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Tạo mới tin tuyển dụng thành công", response));
    }

    @PutMapping({ "/api/v1/jobs/{id}", "/jobs/{id}" })
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "Cập nhật thông tin tin tuyển dụng", description = "HR chỉnh sửa thông tin JD. Nếu JD đang APPROVED sẽ chuyển sang PENDING.")
    public ResponseEntity<ApiResponse<JobResponse>> updateJob(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateJobRequest request) {
        JobResponse response = jobService.updateJob(id, principal, request);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật tin tuyển dụng thành công", response));
    }

    @PutMapping({ "/api/v1/jobs/{id}/skills", "/jobs/{id}/skills" })
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "Cập nhật danh sách kỹ năng yêu cầu cho JD", description = "Thay thế toàn bộ kỹ năng của tin tuyển dụng.")
    public ResponseEntity<ApiResponse<JobResponse>> replaceSkills(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody List<@Valid JobSkillItem> skills) {
        JobResponse response = jobService.replaceSkills(id, principal, skills);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật danh sách kỹ năng thành công", response));
    }

    @PostMapping({ "/api/v1/jobs/{id}/submit", "/jobs/{id}/submit" })
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "Gửi duyệt tin tuyển dụng", description = "Chuyển trạng thái tin từ DRAFT/REJECTED sang PENDING để chờ duyệt.")
    public ResponseEntity<ApiResponse<JobResponse>> submitJob(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        JobResponse response = jobService.submitJob(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Gửi duyệt tin tuyển dụng thành công", response));
    }

    @PostMapping({ "/api/v1/jobs/{id}/close", "/jobs/{id}/close" })
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "Đóng tin tuyển dụng", description = "Đóng tin tuyển dụng. Không áp dụng cho tin đã đóng.")
    public ResponseEntity<ApiResponse<JobResponse>> closeJob(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        JobResponse response = jobService.closeJob(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Đóng tin tuyển dụng thành công", response));
    }

    @PostMapping({ "/api/v1/jobs/internal/{id}/close", "/jobs/internal/{id}/close" })
    @Operation(summary = "Đóng tin tuyển dụng nội bộ (Internal)", description = "Dùng cho evidence-service đóng JD vi phạm khi Admin xác nhận xử lý.")
    public ResponseEntity<ApiResponse<JobResponse>> closeJobInternal(
            @PathVariable("id") UUID id,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken,
            @RequestBody(required = false) Map<String, String> body) {
        boolean validToken = !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.getBytes(StandardCharsets.UTF_8));
        if (!validToken) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Token dịch vụ nội bộ không hợp lệ", (JobResponse) null));
        }
        String reason = body != null ? body.get("reason") : null;
        JobResponse response = jobService.forceCloseJobByViolation(id, reason);
        return ResponseEntity.ok(ApiResponse.success("Đã đóng tin tuyển dụng vi phạm", response));
    }

    @PostMapping({ "/api/v1/jobs/internal/companies/{id}/lock", "/jobs/internal/companies/{id}/lock" })
    @Operation(summary = "Khóa doanh nghiệp nội bộ (Internal)", description = "Dùng cho evidence-service khóa doanh nghiệp vi phạm khi Admin xác nhận xử lý.")
    public ResponseEntity<ApiResponse<CompanyResponse>> lockCompanyInternal(
            @PathVariable("id") UUID id,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken,
            @RequestBody(required = false) Map<String, String> body) {
        boolean validToken = !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.getBytes(StandardCharsets.UTF_8));
        if (!validToken) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Token dịch vụ nội bộ không hợp lệ", (CompanyResponse) null));
        }
        if (companyService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error(HttpStatus.SERVICE_UNAVAILABLE, "CompanyService chưa sẵn sàng", (CompanyResponse) null));
        }
        String reason = body != null && body.get("reason") != null && !body.get("reason").isBlank()
                ? body.get("reason").trim()
                : "Khóa doanh nghiệp do vi phạm";
        UUID actorId = null;
        if (body != null && body.get("actorId") != null && !body.get("actorId").isBlank()) {
            try {
                actorId = UUID.fromString(body.get("actorId").trim());
            } catch (IllegalArgumentException ignored) {
                actorId = null;
            }
        }
        UserPrincipal actor = new UserPrincipal(actorId, null, "ADMIN", "ADMIN", null, false, null);
        CompanyResponse response = companyService.lockCompany(id, reason, actor);
        return ResponseEntity.ok(ApiResponse.success("Đã khóa doanh nghiệp vi phạm", response));
    }

    @GetMapping({ "/api/v1/jobs/internal/{id:[0-9a-fA-F-]{36}}", "/jobs/internal/{id:[0-9a-fA-F-]{36}}" })
    @Operation(summary = "Lấy chi tiết tin tuyển dụng nội bộ (không ghi job_views, trả đủ hrEmails)")
    public ResponseEntity<ApiResponse<JobResponse>> getJobInternal(
            @PathVariable("id") UUID id,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isValidInternalToken(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Token dịch vụ nội bộ không hợp lệ", (JobResponse) null));
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy thông tin tin tuyển dụng nội bộ thành công", jobService.getJobInternal(id)));
    }

    @PostMapping({ "/api/v1/jobs/internal/companies/names", "/jobs/internal/companies/names" })
    @Operation(summary = "Lấy tên doanh nghiệp theo danh sách ID (nội bộ)")
    public ResponseEntity<ApiResponse<Map<UUID, String>>> getCompanyNamesInternal(
            @RequestBody(required = false) List<UUID> companyIds,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isValidInternalToken(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Token dịch vụ nội bộ không hợp lệ", null));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", jobService.getCompanyNamesBatch(companyIds)));
    }

    @PostMapping({ "/api/v1/jobs/internal/statuses", "/jobs/internal/statuses" })
    @Operation(summary = "Lấy trạng thái các tin tuyển dụng theo danh sách ID (nội bộ)")
    public ResponseEntity<ApiResponse<Map<UUID, String>>> getJobStatusesInternal(
            @RequestBody(required = false) List<UUID> jobIds,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isValidInternalToken(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Token dịch vụ nội bộ không hợp lệ", null));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", jobService.getJobStatusesBatch(jobIds)));
    }

    @GetMapping({ "/api/v1/jobs/internal/companies/{id}/status", "/jobs/internal/companies/{id}/status" })
    @Operation(summary = "Kiểm tra trạng thái doanh nghiệp (nội bộ)", description = "Dùng cho auth-service kiểm tra doanh nghiệp có đang bị khóa trước khi đăng nhập hoặc mở khóa HR.")
    public ResponseEntity<ApiResponse<CompanyResponse>> getCompanyStatusInternal(
            @PathVariable("id") UUID id,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isValidInternalToken(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Token dịch vụ nội bộ không hợp lệ", (CompanyResponse) null));
        }
        if (companyService == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error(HttpStatus.SERVICE_UNAVAILABLE, "CompanyService chưa sẵn sàng", (CompanyResponse) null));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", companyService.getCompanyById(id)));
    }

    @GetMapping({ "/api/v1/jobs/internal/companies/{id}/private-owners", "/jobs/internal/companies/{id}/private-owners" })
    @Operation(summary = "Danh sách chủ sở hữu HR của các JD nội bộ trong doanh nghiệp (nội bộ)")
    public ResponseEntity<ApiResponse<List<JobService.PrivateJobOwnerItem>>> getPrivateJobOwnersInternal(
            @PathVariable("id") UUID id,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isValidInternalToken(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Token dịch vụ nội bộ không hợp lệ", null));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", jobService.getPrivateJobOwnersByCompany(id)));
    }

    private boolean isValidInternalToken(String requestToken) {
        return !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.trim().getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping({ "/api/v1/companies/me/jobs", "/companies/me/jobs", "/api/v1/hr/jobs", "/hr/jobs" })
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "Danh sách tin tuyển dụng của công ty tôi", description = "HR xem danh sách các tin tuyển dụng của công ty mình có phân trang, tìm kiếm, lọc trạng thái, phạm vi PUBLIC/PRIVATE, cấp bậc, hình thức và sắp xếp.")
    public ResponseEntity<ApiResponse<PageResult<JobListItemResponse>>> listMyJobs(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "visibility", required = false) String visibility,
            @RequestParam(value = "level", required = false) String level,
            @RequestParam(value = "type", required = false) String type,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size) {
        PageResult<JobListItemResponse> response = jobService.listMyJobs(
                principal, status, visibility, level, type, q, sort, page, size);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tin tuyển dụng thành công", response));
    }

    @PutMapping({ "/api/v1/jobs/{id}/enrolled-candidates", "/jobs/{id}/enrolled-candidates" })
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "Cập nhật danh sách ứng viên ghi danh vào JD nội bộ (Private)")
    public ResponseEntity<ApiResponse<JobResponse>> updateEnrolledCandidates(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody Map<String, List<UUID>> body) {
        List<UUID> candidateIds = body != null ? body.getOrDefault("candidateIds", List.of()) : List.of();
        JobResponse response = jobService.updateEnrolledCandidates(id, principal, candidateIds);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật danh sách ứng viên thực tập nội bộ thành công", response));
    }

    @PostMapping({ "/api/v1/jobs/{id}/resync-ioc", "/jobs/{id}/resync-ioc" })
    @PreAuthorize("hasRole('HR')")
    @Operation(summary = "Đồng bộ lại ứng viên của JD nội bộ sang Recruitment & Profile IOC")
    public ResponseEntity<ApiResponse<JobResponse>> resyncPrivateJobIoc(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        JobResponse response = jobService.resyncPrivateJobIoc(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Đã chạy đồng bộ ứng viên IOC", response));
    }

    @GetMapping({ "/api/v1/jobs/{id}", "/jobs/{id}" })
    @Operation(summary = "Xem chi tiết tin tuyển dụng", description = "HR xem tin công ty mình, STAFF/ADMIN xem mọi tin, ứng viên chỉ xem được tin APPROVED.")
    public ResponseEntity<ApiResponse<JobResponse>> getJob(
            @PathVariable("id") UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        JobResponse response = jobService.getJob(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết tin tuyển dụng thành công", response));
    }

    @GetMapping({ "/api/v1/staff/jobs", "/staff/jobs" })
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Danh sách tin tuyển dụng cho Cán bộ", description = "Cán bộ xem danh sách tin tuyển dụng chờ duyệt hoặc theo trạng thái.")
    public ResponseEntity<ApiResponse<PageResult<JobResponse>>> listStaffJobs(
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "companyId", required = false) UUID companyId,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "10") int size) {
        PageResult<JobResponse> response = jobService.listStaffJobs(status, companyId, page, size);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách tin tuyển dụng thành công", response));
    }

    @PostMapping({ "/api/v1/staff/jobs/{id}/approve", "/staff/jobs/{id}/approve" })
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Phê duyệt tin tuyển dụng", description = "Cán bộ duyệt tin tuyển dụng PENDING sang APPROVED; với JD Nội bộ có thể cấu hình đợt IOC, Mentor và danh sách ứng viên.")
    public ResponseEntity<ApiResponse<JobResponse>> approveJob(
            @PathVariable("id") UUID id,
            @Valid @RequestBody(required = false) ApproveJobRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        JobResponse response = jobService.approveJob(id, request, principal);
        return ResponseEntity.ok(ApiResponse.success("Phê duyệt tin tuyển dụng thành công", response));
    }

    @PostMapping({ "/api/v1/staff/jobs/{id}/reject", "/staff/jobs/{id}/reject" })
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    @Operation(summary = "Từ chối tin tuyển dụng", description = "Cán bộ từ chối tin tuyển dụng kèm lý do.")
    public ResponseEntity<ApiResponse<JobResponse>> rejectJob(
            @PathVariable("id") UUID id,
            @RequestBody(required = false) Map<String, String> body,
            @AuthenticationPrincipal UserPrincipal principal) {
        String reason = body != null ? body.get("reason") : null;
        JobResponse response = jobService.rejectJob(id, reason, principal);
        return ResponseEntity.ok(ApiResponse.success("Từ chối tin tuyển dụng thành công", response));
    }
}
