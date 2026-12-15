package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.InternshipPlacementService;
import com.example.recruitment_service.service.InternshipPlacementService.CompanyInternDto;
import com.example.recruitment_service.service.InternshipPlacementService.InternshipDemandDto;
import com.example.recruitment_service.service.InternshipPlacementService.PlaceInternRequest;
import com.example.recruitment_service.service.InternshipPlacementService.PlacementResponse;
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

    public InternshipPlacementController(InternshipPlacementService placementService) {
        this.placementService = placementService;
    }

    @GetMapping("/staff/internship-batches")
    @PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<List<com.example.recruitment_service.integration.PmBatchClient.BatchItem>>> getInternshipBatches() {
        return ResponseEntity.ok(ApiResponse.success("OK", placementService.getAvailableBatches()));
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
