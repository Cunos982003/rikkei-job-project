package com.example.ai_career_service.controller;

import com.example.ai_career_service.dto.chat.AiQuotaResponse;
import com.example.ai_career_service.dto.draft.AIDraftRequest;
import com.example.ai_career_service.dto.draft.AIDraftResponse;
import com.example.ai_career_service.service.AIDraftService;
import com.example.ai_career_service.service.AiUsageService;
import com.example.ai_career_service.utils.AuthenticatedCandidate;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequiredArgsConstructor
public class AIDraftController {

    private final AIDraftService service;
    private final AiUsageService aiUsageService;

    @Operation(summary = "Lấy bản nháp hạn mức sử dụng")
    @GetMapping({"/ai-drafts/quota", "/api/v1/ai-drafts/quota"})
    public AiQuotaResponse getDraftQuota(
            Principal principal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole) {
        return aiUsageService.getDraftQuota(
                AuthenticatedCandidate.requireUserId(principal, headerUserId, headerRole));
    }

    @Operation(summary = "Tạo mới bản nháp")
    @PostMapping({"/cvs/{id}/ai-write", "/api/v1/cvs/{id}/ai-write"})
    @ResponseStatus(HttpStatus.CREATED)
    public AIDraftResponse createDraft(
            Principal principal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable("id") UUID cvId,
            @Valid @RequestBody AIDraftRequest request) {
        return service.createDraft(
                AuthenticatedCandidate.requireUserId(principal, headerUserId, headerRole), cvId, request);
    }

    @Operation(summary = "Chấp nhận AI bản nháp")
    @PostMapping({"/ai-drafts/{id}/accept", "/api/v1/ai-drafts/{id}/accept"})
    public AIDraftResponse accept(
            Principal principal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable("id") UUID draftId) {
        return service.accept(
                AuthenticatedCandidate.requireUserId(principal, headerUserId, headerRole), draftId);
    }

    @Operation(summary = "Hủy bỏ AI bản nháp")
    @PostMapping({"/ai-drafts/{id}/discard", "/api/v1/ai-drafts/{id}/discard"})
    public AIDraftResponse discard(
            Principal principal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable("id") UUID draftId) {
        return service.discard(
                AuthenticatedCandidate.requireUserId(principal, headerUserId, headerRole), draftId);
    }

    @Operation(summary = "Lấy lịch sử")
    @GetMapping({"/cvs/{id}/ai-drafts", "/api/v1/cvs/{id}/ai-drafts"})
    public List<AIDraftResponse> getHistory(
            Principal principal,
            @RequestHeader(value = "X-User-Id", required = false) String headerUserId,
            @RequestHeader(value = "X-User-Role", required = false) String headerRole,
            @PathVariable("id") UUID cvId) {
        return service.getHistory(
                AuthenticatedCandidate.requireUserId(principal, headerUserId, headerRole), cvId);
    }
}
