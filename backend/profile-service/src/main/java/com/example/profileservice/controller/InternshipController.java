package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.service.InternshipSyncService;
import com.example.profileservice.service.ProfileVisibilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
public class InternshipController {

    private final InternshipSyncService internshipSyncService;
    private final ProfileVisibilityService visibility;

    @GetMapping("/me/internships")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> syncAndGet(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        internshipSyncService.syncUserInternships(userId);
        List<Map<String, Object>> result = internshipSyncService.getInternshipsWithTasks(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thực tập thành công", result));
    }

    @GetMapping("/{userId}/internships")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getUserInternships(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId) {
        if (requesterId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        if (!visibility.canViewProfile(requesterId, userId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ"));
        }
        List<Map<String, Object>> result = internshipSyncService.getInternshipsWithTasks(userId);
        if (result.isEmpty() && requesterId.equals(userId)) {
            internshipSyncService.syncUserInternships(userId);
            result = internshipSyncService.getInternshipsWithTasks(userId);
        }
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách thực tập thành công", result));
    }
}
