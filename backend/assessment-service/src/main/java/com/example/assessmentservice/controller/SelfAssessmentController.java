package com.example.assessmentservice.controller;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.SelfAssessmentDto.SelfAssessmentSubmitResponse;
import com.example.assessmentservice.dto.SelfAssessmentDto.SelfAssessmentTemplateResponse;
import com.example.assessmentservice.dto.SelfAssessmentDto.SkillComparisonItem;
import com.example.assessmentservice.dto.SelfAssessmentDto.SubmitSelfAssessmentRequest;
import com.example.assessmentservice.service.SelfAssessmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping({"/api/v1/me", "/me"})
@RequiredArgsConstructor
@Tag(name = "Self-Assessment (DG-02)", description = "API ứng viên tự đánh giá và so sánh với kết quả đo")
public class SelfAssessmentController {

    private final SelfAssessmentService selfAssessmentService;

    @GetMapping("/self-assessment/template")
    @Operation(
            summary = "Lấy khung tiêu chí tự đánh giá",
            description = "Lấy khung tiêu chí của DG-01 theo vị trí mục tiêu (DT-01), chưa chọn thì dùng mẫu mặc định")
    public ResponseEntity<ApiResponse<SelfAssessmentTemplateResponse>> getTemplate(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader) {
        UUID userId = resolveCandidateUserId(userIdHeader, roleHeader);
        SelfAssessmentTemplateResponse response = selfAssessmentService.getSelfAssessmentTemplate(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy khung tiêu chí tự đánh giá thành công", response));
    }

    @PostMapping("/self-assessments")
    @Operation(
            summary = "Gửi bản tự đánh giá năng lực",
            description = "Lưu bản tự đánh giá (tối đa 1 lần mỗi 7 ngày, vi phạm trả 409) và cập nhật skill_scores.self_score")
    public ResponseEntity<ApiResponse<SelfAssessmentSubmitResponse>> submit(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader,
            @Valid @RequestBody SubmitSelfAssessmentRequest request) {
        UUID userId = resolveCandidateUserId(userIdHeader, roleHeader);
        SelfAssessmentSubmitResponse response = selfAssessmentService.submitSelfAssessment(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Gửi bản tự đánh giá thành công", response));
    }

    @GetMapping("/skill-comparison")
    @Operation(
            summary = "So sánh điểm tự đánh giá với kết quả đo",
            description = "Trả danh sách kỹ năng gồm measured, self, gap = self - measured, flag OVER|UNDER|MATCH|NO_DATA")
    public ResponseEntity<ApiResponse<List<SkillComparisonItem>>> getSkillComparison(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
            @RequestHeader(value = "X-User-Role", required = false) String roleHeader) {
        UUID userId = resolveCandidateUserId(userIdHeader, roleHeader);
        List<SkillComparisonItem> items = selfAssessmentService.getSkillComparison(userId);
        return ResponseEntity.ok(ApiResponse.success("Lấy kết quả so sánh năng lực thành công", items));
    }

    private UUID resolveCandidateUserId(String userIdHeader, String roleHeader) {
        UUID userId = resolveUserId(userIdHeader);
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String role = resolveRole(roleHeader);
        if (!role.isBlank() && !"CANDIDATE".equals(role)) {
            throw new AccessDeniedException("Chỉ ứng viên mới có quyền thực hiện tự đánh giá");
        }
        return userId;
    }

    private UUID resolveUserId(String userIdHeader) {
        if (userIdHeader != null && !userIdHeader.isBlank()) {
            try {
                return UUID.fromString(userIdHeader.trim());
            } catch (IllegalArgumentException ignored) {
            }
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getName() != null) {
            try {
                return UUID.fromString(auth.getName());
            } catch (IllegalArgumentException ignored) {
            }
        }
        return null;
    }

    private String resolveRole(String roleHeader) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getAuthorities() != null) {
            String authorityRole = auth.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .filter(a -> a != null && !a.isBlank() && !"ROLE_ANONYMOUS".equals(a))
                    .map(a -> a.trim().toUpperCase(Locale.ROOT).replace("ROLE_", ""))
                    .findFirst()
                    .orElse("");
            if (!authorityRole.isBlank()) {
                return authorityRole;
            }
        }
        if (roleHeader != null && !roleHeader.isBlank()) {
            return roleHeader.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
        }
        return "";
    }
}
