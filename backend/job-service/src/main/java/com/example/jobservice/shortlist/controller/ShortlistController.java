package com.example.jobservice.shortlist.controller;

import com.example.jobservice.common.ApiResponse;
import com.example.jobservice.security.UserPrincipal;
import com.example.jobservice.shortlist.ShortlistService;
import com.example.jobservice.shortlist.dto.ShortlistItem;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
public class ShortlistController {
    private final ShortlistService service;

    public ShortlistController(ShortlistService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/jobs/{jobId}/shortlist/{userId}")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<Void>> shortlist(@PathVariable UUID jobId, @PathVariable UUID userId,
                                                       @AuthenticationPrincipal UserPrincipal principal) {
        service.shortlist(jobId, userId, principal);
        return ResponseEntity.ok(ApiResponse.success("Đã thêm ứng viên vào danh sách quan tâm", null));
    }

    @DeleteMapping("/api/v1/jobs/{jobId}/shortlist/{userId}")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<Void>> unshortlist(@PathVariable UUID jobId, @PathVariable UUID userId,
                                                         @AuthenticationPrincipal UserPrincipal principal) {
        service.unshortlist(jobId, userId, principal);
        return ResponseEntity.ok(ApiResponse.success("Đã bỏ ứng viên khỏi danh sách quan tâm", null));
    }

    @GetMapping("/api/v1/jobs/{jobId}/shortlist")
    @PreAuthorize("hasRole('HR')")
    public ResponseEntity<ApiResponse<List<ShortlistItem>>> listShortlist(@PathVariable UUID jobId,
                                                                          @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách quan tâm thành công",
                service.listShortlist(jobId, principal)));
    }
}

