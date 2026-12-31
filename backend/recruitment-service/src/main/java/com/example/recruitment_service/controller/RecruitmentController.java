package com.example.recruitment_service.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.data.domain.Page;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.recruitment_service.dto.ApiResponse;
import com.example.recruitment_service.dto.CreateInterviewRoundRequest;
import com.example.recruitment_service.dto.InterviewRoundSummary;
import com.example.recruitment_service.dto.PageResult;
import com.example.recruitment_service.dto.RecruitmentDetails;
import com.example.recruitment_service.dto.RecruitmentReviewDetails;
import com.example.recruitment_service.dto.RecruitmentStaffSummary;
import com.example.recruitment_service.dto.RecruitmentSummary;
import com.example.recruitment_service.dto.ApplyRequest;
import com.example.recruitment_service.dto.TransitionRequest;
import com.example.recruitment_service.dto.UpdateInterviewRoundRequest;
import com.example.recruitment_service.dto.WithdrawRequest;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.RecruitmentService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@Validated
@RequestMapping("/api/v1")
public class RecruitmentController {
    private final RecruitmentService recruitmentService;

    public RecruitmentController(RecruitmentService recruitmentService) {
        this.recruitmentService = recruitmentService;
    }

    @Operation(summary = "Ứng tuyển đơn ứng tuyển")
    @PostMapping({"/jobs/{id}/recruit", "/jobs/{id}/apply"})
    public ResponseEntity<ApiResponse<RecruitmentSummary>> recruit(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ApplyRequest request,
            @AuthenticationPrincipal UserPrincipal candidate,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        ApplyRequest safeRequest = request != null ? request : new ApplyRequest(null, null);
        String trustedUserId = candidate != null && candidate.id() != null ? candidate.id().toString() : null;
        String trustedUserRole = candidate != null ? candidate.role() : null;
        RecruitmentSummary summary = recruitmentService.recruit(id, safeRequest, candidate, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.status(201).body(ApiResponse.created("Nộp đơn ứng tuyển thành công", summary));
    }

    @Operation(summary = "Lấy danh sách đơn ứng tuyển")
    @GetMapping("/me/recruitments")
    public ResponseEntity<ApiResponse<List<RecruitmentSummary>>> list(
            @AuthenticationPrincipal UserPrincipal candidate,
            @RequestParam(required = false) RecruitmentStatus status) {
        List<RecruitmentSummary> result = recruitmentService.list(candidate, status);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách đơn ứng tuyển thành công", result));
    }

    @Operation(summary = "Lấy đơn ứng tuyển")
    @GetMapping("/me/recruitments/{id}")
    public ResponseEntity<ApiResponse<RecruitmentDetails>> get(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal candidate) {
        RecruitmentDetails details = recruitmentService.get(id, candidate);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết đơn ứng tuyển thành công", details));
    }

    @Operation(summary = "Lấy cho duyệt")
    @GetMapping({"/recruitments/{id}", "/applications/{id}"})
    public ResponseEntity<ApiResponse<RecruitmentReviewDetails>> getForReview(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String trustedUserId = principal != null && principal.id() != null ? principal.id().toString() : null;
        String trustedUserRole = principal != null ? principal.role() : null;
        RecruitmentReviewDetails details = recruitmentService.getReviewDetails(id, principal, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết đánh giá ứng viên thành công", details));
    }

    @Operation(summary = "Chuyển trạng thái đơn ứng tuyển")
    @PostMapping({"/recruitments/{id}/transition", "/applications/{id}/transition"})
    public ResponseEntity<ApiResponse<RecruitmentSummary>> transition(
            @PathVariable UUID id,
            @Valid @RequestBody TransitionRequest request,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        RecruitmentSummary summary = recruitmentService.transition(id, request, actor, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.ok(ApiResponse.success("Chuyển trạng thái tuyển dụng thành công", summary));
    }

    @Operation(summary = "Lấy danh sách vòng phỏng vấn của đơn ứng tuyển")
    @GetMapping({"/recruitments/{id}/rounds", "/applications/{id}/rounds"})
    public ResponseEntity<ApiResponse<List<InterviewRoundSummary>>> listRounds(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal) {
        List<InterviewRoundSummary> rounds = recruitmentService.listRoundsForReview(id, principal);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách vòng phỏng vấn thành công", rounds));
    }

    @Operation(summary = "Tạo mới vòng phỏng vấn")
    @PostMapping({"/recruitments/{id}/rounds", "/applications/{id}/rounds"})
    public ResponseEntity<ApiResponse<InterviewRoundSummary>> createRound(
            @PathVariable UUID id,
            @Valid @RequestBody CreateInterviewRoundRequest request,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        InterviewRoundSummary round = InterviewRoundSummary.from(
                recruitmentService.createRound(id, request, actor, authorization, trustedUserId, trustedUserRole));
        return ResponseEntity.status(201).body(ApiResponse.created("Tạo vòng phỏng vấn thành công", round));
    }

    @Operation(summary = "Cập nhật vòng phỏng vấn")
    @PutMapping({"/recruitments/{id}/rounds/{roundId}", "/applications/{id}/rounds/{roundId}"})
    public ResponseEntity<ApiResponse<InterviewRoundSummary>> updateRound(
            @PathVariable UUID id,
            @PathVariable UUID roundId,
            @Valid @RequestBody UpdateInterviewRoundRequest request,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        InterviewRoundSummary round = InterviewRoundSummary.from(
                recruitmentService.updateRound(id, roundId, request, actor, authorization, trustedUserId, trustedUserRole));
        return ResponseEntity.ok(ApiResponse.success("Cập nhật vòng phỏng vấn thành công", round));
    }

    @Operation(summary = "Xóa vòng phỏng vấn")
    @DeleteMapping({"/recruitments/{id}/rounds/{roundId}", "/applications/{id}/rounds/{roundId}"})
    public ResponseEntity<ApiResponse<Void>> deleteRound(
            @PathVariable UUID id,
            @PathVariable UUID roundId,
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String trustedUserId = actor != null && actor.id() != null ? actor.id().toString() : null;
        String trustedUserRole = actor != null ? actor.role() : null;
        recruitmentService.deleteRound(id, roundId, actor, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.ok(ApiResponse.success("Xóa vòng phỏng vấn thành công", null));
    }

    @Operation(summary = "Lấy danh sách cho Cán bộ")
    @GetMapping({"/staff/recruitments", "/staff/applications"})
    public ResponseEntity<ApiResponse<PageResult<RecruitmentStaffSummary>>> listForStaff(
            @RequestParam(required = false) String companyId,
            @RequestParam(required = false) String jobId,
            @RequestParam(required = false) RecruitmentStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page) {
        Page<RecruitmentStaffSummary> result = recruitmentService.listForStaff(companyId, jobId, status, page);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách đơn ứng tuyển cho cán bộ thành công", PageResult.from(result)));
    }

    @Operation(summary = "Rút đơn ứng tuyển")
    @PostMapping("/me/recruitments/{id}/withdraw")
    public ResponseEntity<ApiResponse<RecruitmentSummary>> withdraw(
            @PathVariable UUID id,
            @Valid @RequestBody WithdrawRequest request,
            @AuthenticationPrincipal UserPrincipal candidate) {
        RecruitmentSummary summary = recruitmentService.withdraw(id, request.reason(), candidate);
        return ResponseEntity.ok(ApiResponse.success("Rút đơn ứng tuyển thành công", summary));
    }

    @Operation(summary = "Lấy CV bản chụp CV")
    @GetMapping("/recruitments/{id}/cv-snapshot")
    public ResponseEntity<byte[]> getCvSnapshot(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        String trustedUserId = principal != null && principal.id() != null ? principal.id().toString() : null;
        String trustedUserRole = principal != null ? principal.role() : null;
        byte[] pdf = recruitmentService.getCvSnapshot(id, principal, authorization, trustedUserId, trustedUserRole);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"cv-" + id + ".pdf\"")
                .body(pdf);
    }
}
