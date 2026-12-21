package com.example.assessmentservice.controller;

import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.BadgeSummaryDto;
import com.example.assessmentservice.dto.CompetencyProfileResponse;
import com.example.assessmentservice.dto.MentorEvaluationDto;
import com.example.assessmentservice.service.CompetencyQueryService;
import com.example.assessmentservice.service.MentorEvaluationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping("/api/v1/profiles")
@RequiredArgsConstructor
public class CompetencyProfileController {

    private final CompetencyQueryService competencyQueryService;
    private final MentorEvaluationService mentorEvaluationService;
    private final ProfileServiceClient profileServiceClient;

    @Operation(summary = "Lấy huy hiệu của tôi")
    @GetMapping("/me/badges")
    public ResponseEntity<ApiResponse<List<BadgeSummaryDto>>> getMyBadges(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách huy hiệu thành công",
                competencyQueryService.getBadges(effectiveUserId)));
    }

    @Operation(summary = "Lấy người dùng huy hiệu")
    @GetMapping("/{userId}/badges")
    public ResponseEntity<ApiResponse<List<BadgeSummaryDto>>> getUserBadges(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String requesterRole) {
        UUID effectiveRequesterId = resolveUserId(requesterId);
        if (effectiveRequesterId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        if (!profileServiceClient.canViewProfile(effectiveRequesterId, userId, requesterRole)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách huy hiệu thành công",
                competencyQueryService.getBadges(userId)));
    }

    @Operation(summary = "Lấy năng lực tổng hợp của tôi")
    @GetMapping("/me/competency")
    public ResponseEntity<ApiResponse<CompetencyProfileResponse>> getMyCompetency(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        UUID effectiveUserId = resolveUserId(userId);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy chỉ số năng lực tổng hợp thành công",
                competencyQueryService.getCompetency(effectiveUserId)));
    }

    @Operation(summary = "Lấy người dùng năng lực tổng hợp")
    @GetMapping("/{userId}/competency")
    public ResponseEntity<ApiResponse<CompetencyProfileResponse>> getUserCompetency(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterId,
            @RequestHeader(value = "X-User-Role", required = false) String requesterRole) {
        UUID effectiveRequesterId = resolveUserId(requesterId);
        if (effectiveRequesterId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        if (!profileServiceClient.canViewProfile(effectiveRequesterId, userId, requesterRole)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ"));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy chỉ số năng lực tổng hợp thành công",
                competencyQueryService.getCompetency(userId)));
    }

    @Operation(summary = "Lấy ứng viên phiếu đánh giá")
    @GetMapping("/{userId}/evaluations")
    public ResponseEntity<ApiResponse<List<MentorEvaluationDto.EvaluationDetailResponse>>> getCandidateEvaluations(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-User-Id", required = false) UUID requesterIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String requesterRoleHeader,
            @RequestHeader(value = "X-User-Email", required = false) String requesterEmailHeader) {
        UUID requesterId = resolveUserId(requesterIdHeader);
        if (requesterId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        String requesterRole = resolveUserRole(requesterRoleHeader);
        List<MentorEvaluationDto.EvaluationDetailResponse> evaluations = mentorEvaluationService
                .getProfileEvaluations(userId, requesterId, requesterRole, requesterEmailHeader);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách đánh giá thành công", evaluations));
    }

    @Operation(summary = "Lấy phiếu đánh giá của tôi")
    @GetMapping("/me/evaluations")
    public ResponseEntity<ApiResponse<List<MentorEvaluationDto.EvaluationDetailResponse>>> getMyEvaluations(
            @RequestHeader(value = "X-User-Id", required = false) UUID userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader) {
        UUID effectiveUserId = resolveUserId(userIdHeader);
        if (effectiveUserId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập"));
        }
        String role = resolveUserRole(roleHeader);
        List<MentorEvaluationDto.EvaluationDetailResponse> evaluations = mentorEvaluationService
                .getProfileEvaluations(effectiveUserId, effectiveUserId, role);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách đánh giá thành công", evaluations));
    }

    private UUID resolveUserId(UUID headerUserId) {
        if (headerUserId != null) {
            return headerUserId;
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getName() != null) {
            try {
                return UUID.fromString(auth.getName());
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private String resolveUserRole(String roleHeader) {
        if (roleHeader != null && !roleHeader.isBlank()) {
            return roleHeader.trim();
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities() != null) {
            return auth.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .findFirst()
                    .orElse("");
        }
        return "";
    }
}
