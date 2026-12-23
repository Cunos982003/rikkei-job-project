package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.CandidateInternshipEligibilityService;
import com.example.recruitment_service.service.CandidateInternshipEligibilityService.ActiveInternshipInfo;
import com.example.recruitment_service.service.InternshipBatchService;
import com.example.recruitment_service.service.InternshipBatchService.CreateBatchRequest;
import com.example.recruitment_service.service.InternshipBatchService.InternshipBatchDto;
import com.example.recruitment_service.service.InternshipBatchService.UpdateBatchRequest;
import com.example.recruitment_service.service.InternshipBatchService.UpdateBatchStatusRequest;
import com.example.recruitment_service.service.InternshipPlacementService;
import com.example.recruitment_service.service.InternshipPlacementService.CompanyInternDto;
import com.example.recruitment_service.service.InternshipPlacementService.InternshipDemandDto;
import com.example.recruitment_service.service.InternshipPlacementService.PlaceInternRequest;
import com.example.recruitment_service.service.InternshipPlacementService.PlacementResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1")
public class InternshipPlacementController {

    private final InternshipPlacementService placementService;
    private InternshipBatchService batchService;
    private CandidateInternshipEligibilityService eligibilityService;

    public InternshipPlacementController(InternshipPlacementService placementService) {
        this.placementService = placementService;
    }

    @Autowired(required = false)
    public void setBatchService(InternshipBatchService batchService) {
        this.batchService = batchService;
    }

    @Autowired(required = false)
    public void setEligibilityService(CandidateInternshipEligibilityService eligibilityService) {
        this.eligibilityService = eligibilityService;
    }

    @Operation(summary = "Lấy thông tin has any vai trò")
    @GetMapping("/staff/internship-batches")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<?>> getInternshipBatches() {
        if (batchService != null) {
            return ResponseEntity.ok(ApiResponse.success("OK", batchService.listAllBatches()));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getAvailableBatches()));
    }

    @Operation(summary = "Tạo mới / gửi has any vai trò")
    @PostMapping("/staff/internship-batches")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<InternshipBatchDto>> createInternshipBatch(
            @RequestBody CreateBatchRequest request,
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID actorId = actor != null ? actor.id() : null;
        InternshipBatchDto created = batchService.createBatch(request, actorId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Tạo đợt thực tập IOC thành công", created));
    }

    @Operation(summary = "Cập nhật has any vai trò")
    @PutMapping("/staff/internship-batches/{id}")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<InternshipBatchDto>> updateInternshipBatch(
            @PathVariable UUID id,
            @RequestBody UpdateBatchRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Cập nhật đợt thực tập IOC thành công",
                batchService.updateBatch(id, request)));
    }

    @Operation(summary = "Cập nhật has any vai trò")
    @PatchMapping("/staff/internship-batches/{id}/status")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<InternshipBatchDto>> updateInternshipBatchStatus(
            @PathVariable UUID id,
            @RequestBody UpdateBatchStatusRequest request) {
        String status = request != null ? request.status() : null;
        return ResponseEntity.ok(ApiResponse.success(
                "Cập nhật trạng thái đợt thực tập IOC thành công",
                batchService.updateStatus(id, status)));
    }

    @Operation(summary = "Lấy thông tin has any vai trò")
    @GetMapping("/staff/internship-demands")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<InternshipDemandDto>>> getInternshipDemands() {
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getInternshipDemands()));
    }

    @Operation(summary = "Lấy thông tin has any vai trò")
    @GetMapping("/staff/internship-placements/history")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<InternshipPlacementService.PlacementHistoryItem>>> getPlacementHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "200") int size) {
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getPlacementHistory(page, size)));
    }

    @Operation(summary = "Tạo mới / gửi has any vai trò")
    @PostMapping("/staff/internship-placements")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<PlacementResponse>> createPlacement(
            @RequestBody PlaceInternRequest request,
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID actorId = actor != null ? actor.id() : null;
        return ResponseEntity.ok(ApiResponse.success("Ghép đợt thực tập thành công",
                placementService.placeIntern(request, actorId)));
    }

    @Operation(summary = "Tạo mới / gửi has any vai trò")
    @PostMapping("/staff/internship-placements/{id}/cancel")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<PlacementResponse>> cancelPlacement(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID actorId = actor != null ? actor.id() : null;
        return ResponseEntity.ok(ApiResponse.success("Đã hủy ghép thực tập",
                placementService.cancelPlacement(id, actorId)));
    }

    @Operation(summary = "Tạo mới / gửi has any vai trò")
    @PostMapping("/staff/internship-placements/{id}/complete")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<PlacementResponse>> completePlacement(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID actorId = actor != null ? actor.id() : null;
        return ResponseEntity.ok(ApiResponse.success("Đã đánh dấu hoàn thành thực tập",
                placementService.completePlacement(id, actorId)));
    }

    @Operation(summary = "Lấy thông tin has vai trò")
    @GetMapping("/companies/me/interns")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<List<CompanyInternDto>>> getCompanyInterns(
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID companyId = actor != null ? actor.companyId() : null;
        UUID hrUserId = actor != null ? actor.id() : null;
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getCompanyInterns(companyId, hrUserId)));
    }

    @Operation(summary = "Lấy thông tin has vai trò")
    @GetMapping("/companies/me/interns/{userId}")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<InternshipPlacementService.CompanyInternDetailDto>> getCompanyInternDetail(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID companyId = actor != null ? actor.companyId() : null;
        UUID hrUserId = actor != null ? actor.id() : null;
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getCompanyInternDetail(companyId, hrUserId, userId)));
    }

    @Operation(summary = "Lấy thông tin has vai trò")
    @GetMapping("/me/active-internship")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<ApiResponse<ActiveInternshipInfo>> getMyActiveInternship(
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID userId = actor != null ? actor.id() : null;
        ActiveInternshipInfo info = eligibilityService != null && userId != null
                ? eligibilityService.getActiveInternship(userId).orElse(ActiveInternshipInfo.none(userId))
                : ActiveInternshipInfo.none(userId);
        return ResponseEntity.ok(ApiResponse.success("OK", info));
    }

    public record CheckCandidatesActiveInternshipRequest(List<UUID> userIds) {}

    @Operation(summary = "Tạo mới / gửi has any vai trò")
    @PostMapping("/recruitments/candidates/active-internships/check")
    @PreAuthorize("hasAnyRole('HR', 'STAFF', 'MENTOR', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<ActiveInternshipInfo>>> checkCandidatesActiveInternships(
            @RequestBody CheckCandidatesActiveInternshipRequest request) {
        List<UUID> userIds = request != null && request.userIds() != null ? request.userIds() : List.of();
        List<ActiveInternshipInfo> active = eligibilityService != null
                ? eligibilityService.findActiveInternships(userIds)
                : List.of();
        return ResponseEntity.ok(ApiResponse.success("OK", active));
    }
}
