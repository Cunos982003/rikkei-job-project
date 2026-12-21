package com.example.recruitment_service.controller;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.HrJobApplicantsService;
import com.example.recruitment_service.service.HrJobApplicantsService.HrJobApplicantsPageResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/hr/jobs")
public class HrJobApplicantsController {

    private final HrJobApplicantsService applicantsService;

    public HrJobApplicantsController(HrJobApplicantsService applicantsService) {
        this.applicantsService = applicantsService;
    }

    @Operation(summary = "Lấy thông tin has any vai trò")
    @GetMapping("/{jobId}/applicants")
    @PreAuthorize("hasAnyRole('HR', 'STAFF', 'ADMIN')")
    public ResponseEntity<ApiResponse<HrJobApplicantsPageResponse>> listJobApplicants(
            @PathVariable UUID jobId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "ALL") String workPhase,
            @RequestParam(required = false) RecruitmentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        HrJobApplicantsPageResponse response = applicantsService.listJobApplicants(
                jobId,
                keyword,
                workPhase,
                status,
                page,
                size,
                actor,
                authorization,
                trustedUserId,
                trustedUserRole);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách ứng viên theo tin tuyển dụng thành công", response));
    }
}
