package com.example.jobservice.invitation.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.invitation.InvitationService;
import com.example.jobservice.invitation.dto.InvitationResponse;
import com.example.jobservice.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
public class CandidateInvitationController {
    private final InvitationService service;

    public CandidateInvitationController(InvitationService service) {
        this.service = service;
    }

    @Operation(summary = "Lấy thông tin has vai trò")
    @GetMapping("/api/v1/jobs/me/invitations")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<ApiResponse<List<InvitationResponse>>> myInvitations(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success("Lấy lời mời ứng tuyển của bạn thành công",
                service.myInvitations(principal)));
    }

    @Operation(summary = "Tạo mới / gửi has vai trò")
    @PostMapping("/api/v1/jobs/me/invitations/{id}/decline")
    @PreAuthorize("hasRole('CANDIDATE')")
    public ResponseEntity<ApiResponse<InvitationResponse>> decline(@PathVariable UUID id,
                                                                  @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success("Từ chối lời mời ứng tuyển thành công",
                service.decline(id, principal)));
    }
}

