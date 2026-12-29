package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.service.CandidateInternshipEligibilityService;
import com.example.recruitment_service.service.CandidateInternshipEligibilityService.ActiveInternshipInfo;
import com.example.recruitment_service.service.InternshipBatchService;
import com.example.recruitment_service.service.InternshipPlacementService;
import com.example.recruitment_service.service.RecruitmentService;
import com.example.recruitment_service.service.InternshipPlacementService.InternalIocEnrollRequest;
import com.example.recruitment_service.service.InternshipPlacementService.InternalIocEnrollResponse;
import com.example.recruitment_service.service.InternshipPlacementService.InternalIocUnenrollRequest;
import com.example.recruitment_service.service.InternshipPlacementService.InternalIocUnenrollResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/recruitments/internal")
public class InternalIocEnrollmentController {

    private final InternshipPlacementService placementService;
    private final String internalServiceToken;
    private InternshipBatchService batchService;
    private CandidateInternshipEligibilityService eligibilityService;
    private RecruitmentService recruitmentService;

    public InternalIocEnrollmentController(
            InternshipPlacementService placementService,
            @Value("${app.integrations.internal-service-token:${INTERNAL_SERVICE_TOKEN:}}") String internalServiceToken) {
        this.placementService = placementService;
        this.internalServiceToken = internalServiceToken != null ? internalServiceToken.trim() : "";
    }

    @Autowired(required = false)
    public void setBatchService(InternshipBatchService batchService) {
        this.batchService = batchService;
    }

    @Autowired(required = false)
    public void setEligibilityService(CandidateInternshipEligibilityService eligibilityService) {
        this.eligibilityService = eligibilityService;
    }

    @Autowired(required = false)
    public void setRecruitmentService(RecruitmentService recruitmentService) {
        this.recruitmentService = recruitmentService;
    }

    @Operation(summary = "Xử lý hàng loạt enroll IOC (nội bộ)")
    @PostMapping("/ioc-enroll")
    public ResponseEntity<ApiResponse<?>> bulkEnrollIoc(
            @RequestBody InternalIocEnrollRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        InternalIocEnrollResponse response = placementService.bulkEnrollInternalIoc(request);
        return ResponseEntity.ok(ApiResponse.success("Ghi danh thực tập nội bộ IOC thành công", response));
    }

    @Operation(summary = "Hủy ghi danh IOC (nội bộ)")
    @PostMapping("/ioc-unenroll")
    public ResponseEntity<ApiResponse<?>> unenrollIoc(
            @RequestBody InternalIocUnenrollRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        InternalIocUnenrollResponse response = placementService.unenrollInternalIoc(request);
        return ResponseEntity.ok(ApiResponse.success("Đã gỡ thực tập sinh khỏi đợt thực tập IOC", response));
    }

    @Operation(summary = "Giải phóng phân công thực tập IOC theo vòng đời (nội bộ)")
    @PostMapping("/ioc-placements/release")
    public ResponseEntity<ApiResponse<?>> releaseIocPlacements(
            @RequestBody InternshipPlacementService.ReleasePlacementsRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        int released = placementService.releasePlacements(request);
        return ResponseEntity.ok(ApiResponse.success("Đã giải phóng phân công thực tập IOC", java.util.Map.of("releasedCount", released)));
    }

    @Operation(summary = "Lấy ứng viên phân công thực tập IOC (nội bộ)")
    @GetMapping("/candidates/{userId}/placements")
    public ResponseEntity<ApiResponse<?>> getCandidatePlacements(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getCandidateActivePlacements(userId)));
    }

    @Operation(summary = "Lấy toàn bộ trạng thái phân công thực tập IOC của ứng viên (nội bộ)")
    @GetMapping("/candidates/{userId}/placement-statuses")
    public ResponseEntity<ApiResponse<?>> getCandidatePlacementStatuses(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getCandidatePlacementStatuses(userId)));
    }

    @Operation(summary = "Lấy IOC đợt thực tập IOC (nội bộ)")
    @GetMapping("/ioc-batches")
    public ResponseEntity<ApiResponse<?>> getIocBatches(
            @RequestParam(defaultValue = "false") boolean includeClosed,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        if (batchService != null) {
            return ResponseEntity.ok(ApiResponse.success("OK", batchService.listBatches(includeClosed)));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getAvailableBatches()));
    }

    @Operation(summary = "Lấy ứng viên đang hoạt động thực tập IOC (nội bộ)")
    @GetMapping("/candidates/{userId}/active-internship")
    public ResponseEntity<ApiResponse<?>> getCandidateActiveInternship(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        ActiveInternshipInfo info = eligibilityService != null
                ? eligibilityService.getActiveInternship(userId).orElse(ActiveInternshipInfo.none(userId))
                : ActiveInternshipInfo.none(userId);
        return ResponseEntity.ok(ApiResponse.success("OK", info));
    }

    public record ActiveInternshipBatchCheckRequest(List<UUID> userIds) {}

    @Operation(summary = "Kiểm tra ứng viên đang hoạt động thực tập IOC (nội bộ)")
    @PostMapping("/candidates/active-internships/check")
    public ResponseEntity<ApiResponse<?>> checkCandidatesActiveInternships(
            @RequestBody ActiveInternshipBatchCheckRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        List<UUID> ids = request != null && request.userIds() != null ? request.userIds() : List.of();
        List<ActiveInternshipInfo> active = eligibilityService != null
                ? eligibilityService.findActiveInternships(ids)
                : List.of();
        return ResponseEntity.ok(ApiResponse.success("OK", active));
    }

    public record JobClosedNotifyRequest(String jobTitle, String reason) {}

    @Operation(summary = "Thông báo tới ứng viên khi tin tuyển dụng đóng (nội bộ)")
    @PostMapping("/jobs/{jobId}/notify-closed")
    public ResponseEntity<ApiResponse<?>> notifyCandidatesJobClosed(
            @PathVariable UUID jobId,
            @RequestBody(required = false) JobClosedNotifyRequest request,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String requestToken) {
        if (!isAuthorized(requestToken)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Yêu cầu xác thực nội bộ"));
        }
        int notified = recruitmentService != null
                ? recruitmentService.notifyCandidatesJobClosed(
                        jobId,
                        request != null ? request.jobTitle() : null,
                        request != null ? request.reason() : null)
                : 0;
        return ResponseEntity.ok(ApiResponse.success("OK", java.util.Map.of("notifiedCount", notified)));
    }

    private boolean isAuthorized(String requestToken) {
        return !internalServiceToken.isBlank()
                && requestToken != null
                && MessageDigest.isEqual(
                        internalServiceToken.getBytes(StandardCharsets.UTF_8),
                        requestToken.trim().getBytes(StandardCharsets.UTF_8));
    }
}
