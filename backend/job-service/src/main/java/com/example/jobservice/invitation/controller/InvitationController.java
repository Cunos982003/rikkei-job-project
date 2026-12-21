package com.example.jobservice.invitation.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.invitation.InvitationService;
import com.example.jobservice.invitation.dto.InvitationRequest;
import com.example.jobservice.invitation.dto.InvitationResponse;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
public class InvitationController {
    private final InvitationService service;

    public InvitationController(InvitationService service) {
        this.service = service;
    }

    @Operation(summary = "Tạo mới / gửi has vai trò")
    @PostMapping("/api/v1/jobs/{jobId}/invitations/{userId}")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<InvitationResponse>> invite(@PathVariable UUID jobId,
                                                                  @PathVariable UUID userId,
                                                                  @RequestBody(required = false) InvitationRequest request,
                                                                  @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("Tạo lời mời ứng tuyển thành công",
                service.invite(jobId, userId, request, principal)));
    }

    @Operation(summary = "Lấy thông tin has vai trò")
    @GetMapping("/api/v1/jobs/{jobId}/invitations")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<List<InvitationResponse>>> invitations(@PathVariable UUID jobId,
                                                                              @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách lời mời thành công",
                service.listInvitations(jobId, principal)));
    }
}

