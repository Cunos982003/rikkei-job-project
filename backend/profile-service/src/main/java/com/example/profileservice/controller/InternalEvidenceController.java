package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.skill.application.dto.ExternalRecordDto;
import com.example.profileservice.entity.Skill;
import com.example.profileservice.entity.SkillMapping;
import com.example.profileservice.repository.SkillMappingRepository;
import com.example.profileservice.repository.SkillRepository;
import com.example.profileservice.service.SkillRecomputeService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/profiles/internal")
@RequiredArgsConstructor
public class InternalEvidenceController {

    private final SkillRecomputeService recomputeService;
    private final SkillRepository skillRepo;
    private final SkillMappingRepository mappingRepo;

    @Value("${app.internal.service-token:}")
    private String internalServiceToken;

    @Data
    public static class LmsEvidenceRequest {
        private UUID userId;
        private String skillCode;
        private String courseId;
        private String courseName;
        private Short score;
    }

    @PostMapping("/lms-evidence")
    public ResponseEntity<ApiResponse<Map<String, Object>>> addLmsEvidence(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @RequestHeader(value = "X-User-Role", required = false) String userRole,
            @RequestBody LmsEvidenceRequest request) {
        if (!isAuthorizedInternalCall(serviceToken, userRole)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        log.info("Nhận bằng chứng LMS nội bộ cho userId={}, courseId={}, skillCode={}, score={}",
                request.getUserId(), request.getCourseId(), request.getSkillCode(), request.getScore());

        if (request.getUserId() == null || request.getCourseId() == null || request.getScore() == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Thiếu tham số bắt buộc"));
        }

        // 1. Tìm kỹ năng theo skillCode và đảm bảo ánh xạ SkillMapping tồn tại
        if (request.getSkillCode() != null && !request.getSkillCode().isBlank()) {
            Optional<Skill> skillOpt = skillRepo.findByCode(request.getSkillCode());
            if (skillOpt.isPresent()) {
                Skill skill = skillOpt.get();
                List<SkillMapping> existing = mappingRepo.findBySourceAndSourceCode("LMS", request.getCourseId());
                boolean hasMapping = existing.stream().anyMatch(m -> m.getSkill().getId().equals(skill.getId()));
                if (!hasMapping) {
                    SkillMapping newMap = SkillMapping.builder()
                            .source("LMS")
                            .sourceCode(request.getCourseId())
                            .skill(skill)
                            .weight(new BigDecimal("1.00"))
                            .build();
                    mappingRepo.save(newMap);
                }
            }
        }

        // 2. Tạo ExternalRecordDto và chạy recomputeSkills
        ExternalRecordDto record = new ExternalRecordDto(
                "LMS",
                request.getCourseId(),
                request.getCourseName() != null ? request.getCourseName() : request.getCourseId(),
                request.getScore(),
                OffsetDateTime.now()
        );

        recomputeService.recomputeSkills(request.getUserId(), List.of(record));
        log.info("Đã kích hoạt recomputeSkills thành công cho userId={}", request.getUserId());

        Map<String, Object> data = Map.of(
                "userId", request.getUserId().toString(),
                "courseId", request.getCourseId()
        );
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật bằng chứng LMS và tính toán lại điểm kỹ năng", data));
    }

    private boolean isAuthorizedInternalCall(String providedToken, String userRole) {
        if (internalServiceToken != null && !internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && MessageDigest.isEqual(
                        providedToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.trim().getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        if (userRole != null && !userRole.isBlank()) {
            String normalized = userRole.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
            if ("ADMIN".equals(normalized) || "STAFF".equals(normalized)) {
                return true;
            }
            return false;
        }
        return internalServiceToken == null || internalServiceToken.isBlank();
    }
}

