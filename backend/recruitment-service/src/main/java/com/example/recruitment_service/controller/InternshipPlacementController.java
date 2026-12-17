package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.security.UserPrincipal;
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

@RestController
@RequestMapping("/api/v1")
public class InternshipPlacementController {

    private final InternshipPlacementService placementService;
    private InternshipBatchService batchService;

    public InternshipPlacementController(InternshipPlacementService placementService) {
        this.placementService = placementService;
    }

    @Autowired(required = false)
    public void setBatchService(InternshipBatchService batchService) {
        this.batchService = batchService;
    }

    @GetMapping("/staff/internship-batches")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<?>> getInternshipBatches() {
        if (batchService != null) {
            return ResponseEntity.ok(ApiResponse.success("OK", batchService.listAllBatches()));
        }
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getAvailableBatches()));
    }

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

    @PutMapping("/staff/internship-batches/{id}")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<InternshipBatchDto>> updateInternshipBatch(
            @PathVariable UUID id,
            @RequestBody UpdateBatchRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Cập nhật đợt thực tập IOC thành công",
                batchService.updateBatch(id, request)));
    }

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

    @GetMapping("/staff/internship-demands")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<InternshipDemandDto>>> getInternshipDemands() {
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getInternshipDemands()));
    }

    @GetMapping("/staff/internship-placements/history")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<InternshipPlacementService.PlacementHistoryItem>>> getPlacementHistory() {
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getPlacementHistory()));
    }

    @PostMapping("/staff/internship-placements")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<PlacementResponse>> createPlacement(
            @RequestBody PlaceInternRequest request,
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID actorId = actor != null ? actor.id() : null;
        return ResponseEntity.ok(ApiResponse.success("Ghép đợt thực tập thành công",
                placementService.placeIntern(request, actorId)));
    }

    @PostMapping("/staff/internship-placements/{id}/cancel")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<PlacementResponse>> cancelPlacement(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID actorId = actor != null ? actor.id() : null;
        return ResponseEntity.ok(ApiResponse.success("Đã hủy ghép thực tập",
                placementService.cancelPlacement(id, actorId)));
    }

    @PostMapping("/staff/internship-placements/{id}/complete")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<PlacementResponse>> completePlacement(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID actorId = actor != null ? actor.id() : null;
        return ResponseEntity.ok(ApiResponse.success("Đã đánh dấu hoàn thành thực tập",
                placementService.completePlacement(id, actorId)));
    }

    @GetMapping("/companies/me/interns")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<List<CompanyInternDto>>> getCompanyInterns(
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID companyId = actor != null ? actor.companyId() : null;
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getCompanyInterns(companyId)));
    }

    @GetMapping("/companies/me/interns/{userId}")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<InternshipPlacementService.CompanyInternDetailDto>> getCompanyInternDetail(
            @PathVariable UUID userId,
            @AuthenticationPrincipal UserPrincipal actor) {
        UUID companyId = actor != null ? actor.companyId() : null;
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getCompanyInternDetail(companyId, userId)));
    }
}
