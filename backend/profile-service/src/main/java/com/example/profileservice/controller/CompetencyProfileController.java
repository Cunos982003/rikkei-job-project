package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.dto.BadgeSummaryDto;
import com.example.profileservice.dto.CompetencyProfileResponse;
import com.example.profileservice.service.CompetencyQueryService;
import com.example.profileservice.service.ProfileVisibilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
public class CompetencyProfileController {

    private final CompetencyQueryService competencyQueryService;
    private final ProfileVisibilityService visibilityService;

    @GetMapping("/me/badges")
    public ResponseEntity<ApiResponse<List<BadgeSummaryDto>>> getMyBadges(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách huy hiệu thành công",
                competencyQueryService.getBadges(userId)));
    }

    @GetMapping("/{userId}/badges")
    public ResponseEntity<ApiResponse<List<BadgeSummaryDto>>> getUserBadges(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String requesterRole) {
        if (requesterId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        if (!visibilityService.canViewProfile(requesterId, userId, requesterRole)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách huy hiệu thành công",
                competencyQueryService.getBadges(userId)));
    }

    @GetMapping("/me/competency")
    public ResponseEntity<ApiResponse<CompetencyProfileResponse>> getMyCompetency(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy chỉ số năng lực tổng hợp thành công",
                competencyQueryService.getCompetency(userId)));
    }

    @GetMapping("/{userId}/competency")
    public ResponseEntity<ApiResponse<CompetencyProfileResponse>> getUserCompetency(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String requesterRole) {
        if (requesterId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        if (!visibilityService.canViewProfile(requesterId, userId, requesterRole)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy chỉ số năng lực tổng hợp thành công",
                competencyQueryService.getCompetency(userId)));
    }
}
