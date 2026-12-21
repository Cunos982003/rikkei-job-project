package com.example.assessmentservice.controller;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillMapping;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.service.AdminChangeLogService;
import com.example.assessmentservice.service.SkillRecomputeService;
import com.example.assessmentservice.skill.application.dto.ExternalRecordDto;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@Slf4j
@RestController
@RequestMapping("/api/v1/profiles/internal")
@RequiredArgsConstructor
public class InternalEvidenceController {

    private final SkillRecomputeService recomputeService;
    private final SkillRepository skillRepo;
    private final SkillMappingRepository mappingRepo;

    @Autowired(required = false)
    private SkillEvidenceRepository skillEvidenceRepository;

    @Autowired(required = false)
    private EvaluationRepository evaluationRepository;

    @Autowired(required = false)
    private AdminChangeLogService changeLogService;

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

    public record InternalEvidenceInfo(UUID evidenceId, UUID userId, String source, UUID mentorId) {}

    public record MentorResolveEvidenceRequest(
            UUID mentorId,
            String reason,
            Short score,
            String title,
            Boolean verified
    ) {}

    @Operation(summary = "Lấy bằng chứng thông tin (nội bộ)")
    @GetMapping("/evidences/{evidenceId}")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<InternalEvidenceInfo>> getEvidenceInfo(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @PathVariable UUID evidenceId) {
        if (!isAuthorizedInternalCall(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        if (skillEvidenceRepository == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error(HttpStatus.NOT_FOUND, "Không tìm thấy bằng chứng kỹ năng"));
        }
        SkillEvidence evidence = skillEvidenceRepository.findById(evidenceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bằng chứng kỹ năng"));
        UUID mentorId = resolveMentorIdForEvidence(evidence);
        return ResponseEntity.ok(ApiResponse.success(
                "OK",
                new InternalEvidenceInfo(evidence.getId(), evidence.getUserId(), evidence.getSource(), mentorId)
        ));
    }

    @Operation(summary = "Cập nhật Mentor resolve bằng chứng (nội bộ)")
    @PutMapping("/evidences/{evidenceId}/mentor-resolve")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> mentorResolveEvidence(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @PathVariable UUID evidenceId,
            @RequestBody MentorResolveEvidenceRequest request) {
        if (!isAuthorizedInternalCall(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        if (request == null || request.mentorId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu mentorId");
        }
        if (skillEvidenceRepository == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bằng chứng");
        }
        SkillEvidence evidence = skillEvidenceRepository.findByIdWithSkill(evidenceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bằng chứng"));

        if (!"MENTOR".equalsIgnoreCase(evidence.getSource())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Mentor chỉ được cập nhật bằng chứng có nguồn MENTOR");
        }
        UUID assignedMentorId = resolveMentorIdForEvidence(evidence);
        if (assignedMentorId == null) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Không xác định được Mentor phụ trách bằng chứng này, vui lòng chuyển Quản trị viên xử lý");
        }
        if (!assignedMentorId.equals(request.mentorId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không phải Mentor đã chấm bằng chứng này");
        }

        StringBuilder oldValues = new StringBuilder();
        StringBuilder newValues = new StringBuilder();

        if (request.score() != null && !request.score().equals(evidence.getScore())) {
            if (request.score() < 0 || request.score() > 100) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm phải nằm trong khoảng 0-100");
            }
            appendChange(oldValues, newValues, "score", evidence.getScore(), request.score());
            evidence.setScore(request.score());
        }
        if (request.title() != null && !request.title().isBlank() && !request.title().trim().equals(evidence.getTitle())) {
            appendChange(oldValues, newValues, "title", evidence.getTitle(), request.title().trim());
            evidence.setTitle(request.title().trim());
        }
        if (request.verified() != null && !request.verified().equals(evidence.isVerified())) {
            appendChange(oldValues, newValues, "verified", evidence.isVerified(), request.verified());
            evidence.setVerified(request.verified());
        }

        if (oldValues.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Không có thay đổi nào", Map.of("evidenceId", evidenceId.toString())));
        }

        SkillEvidence saved = skillEvidenceRepository.save(evidence);
        if (changeLogService != null) {
            String reason = request.reason() != null && request.reason().trim().length() >= 5
                    ? request.reason().trim()
                    : "Mentor cập nhật từ xử lý báo sai bằng chứng";
            changeLogService.logChangeWithReason("EVIDENCE", evidenceId, "mentor_resolve",
                    oldValues.toString(), newValues.toString(), reason, request.mentorId());
        }
        if (request.score() != null || request.verified() != null) {
            recomputeService.recomputeSkills(saved.getUserId(), List.of());
        }

        return ResponseEntity.ok(ApiResponse.success("Cập nhật bằng chứng bởi Mentor thành công",
                Map.of("evidenceId", saved.getId().toString(), "userId", saved.getUserId().toString())));
    }

    @Operation(summary = "Thêm LMS bằng chứng (nội bộ)")
    @PostMapping("/lms-evidence")
    public ResponseEntity<ApiResponse<Map<String, Object>>> addLmsEvidence(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @RequestBody LmsEvidenceRequest request) {
        if (!isAuthorizedInternalCall(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        log.info("Nhận bằng chứng LMS nội bộ cho userId={}, courseId={}, skillCode={}, score={}",
                request.getUserId(), request.getCourseId(), request.getSkillCode(), request.getScore());

        if (request == null || request.getUserId() == null || request.getCourseId() == null || request.getScore() == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Thiếu tham số bắt buộc"));
        }
        String cleanCourseId = request.getCourseId().trim();
        if (cleanCourseId.isEmpty() || cleanCourseId.length() > 50) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "courseId không hợp lệ (bắt buộc và tối đa 50 ký tự)"));
        }
        if (request.getScore() < 0 || request.getScore() > 100) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Điểm phải nằm trong khoảng 0-100"));
        }
        String rawCourseName = request.getCourseName() != null && !request.getCourseName().isBlank()
                ? request.getCourseName().trim()
                : cleanCourseId;
        String cleanCourseName = rawCourseName.length() > 200 ? rawCourseName.substring(0, 200) : rawCourseName;

        if (request.getSkillCode() != null && !request.getSkillCode().isBlank()) {
            String normalizedCode = canonicalizeSkillCode(request.getSkillCode());
            Optional<Skill> skillOpt = skillRepo.findByCode(normalizedCode);
            if (skillOpt.isEmpty() && !normalizedCode.equals(request.getSkillCode().trim())) {
                skillOpt = skillRepo.findByCode(request.getSkillCode().trim());
            }
            if (skillOpt.isEmpty()) {
                return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                        .body(ApiResponse.error(HttpStatus.UNPROCESSABLE_ENTITY,
                                "Không tìm thấy mã kỹ năng hợp lệ: " + normalizedCode));
            }
            Skill skill = skillOpt.get();
            List<SkillMapping> existing = mappingRepo.findBySourceAndSourceCode("LMS", cleanCourseId);
            boolean hasMapping = existing.stream().anyMatch(m -> m.getSkill().getId().equals(skill.getId()));
            if (!hasMapping) {
                SkillMapping newMap = SkillMapping.builder()
                        .source("LMS")
                        .sourceCode(cleanCourseId)
                        .skill(skill)
                        .weight(new BigDecimal("1.00"))
                        .build();
                try {
                    mappingRepo.save(newMap);
                } catch (DataIntegrityViolationException ex) {
                    log.debug("SkillMapping LMS {} -> {} đã được tạo đồng thời, bỏ qua trùng lặp", cleanCourseId, skill.getCode());
                }
            }
        }

        ExternalRecordDto record = new ExternalRecordDto(
                "LMS",
                cleanCourseId,
                cleanCourseName,
                request.getScore(),
                OffsetDateTime.now()
        );

        recomputeService.recomputeSkills(request.getUserId(), List.of(record));
        log.info("Đã kích hoạt recomputeSkills thành công cho userId={}", request.getUserId());

        Map<String, Object> data = Map.of(
                "userId", request.getUserId().toString(),
                "courseId", cleanCourseId
        );
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật bằng chứng LMS và tính toán lại điểm kỹ năng", data));
    }

    private UUID resolveMentorIdForEvidence(SkillEvidence evidence) {
        if ("MENTOR".equalsIgnoreCase(evidence.getSource())
                && evidence.getSourceRef() != null
                && !evidence.getSourceRef().isBlank()
                && evaluationRepository != null) {
            try {
                UUID evaluationId = UUID.fromString(evidence.getSourceRef().trim());
                return evaluationRepository.findById(evaluationId)
                        .map(e -> e.getMentorId())
                        .orElse(null);
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    private void appendChange(StringBuilder oldSb, StringBuilder newSb, String field, Object oldVal, Object newVal) {
        if (!oldSb.isEmpty()) {
            oldSb.append("; ");
            newSb.append("; ");
        }
        oldSb.append(field).append("=").append(oldVal);
        newSb.append(field).append("=").append(newVal);
    }

    private String canonicalizeSkillCode(String rawCode) {
        String normalized = rawCode == null ? "" : rawCode.trim().toUpperCase(java.util.Locale.ROOT);
        if ("JAVA".equals(normalized)) {
            return "JAVA_CORE";
        }
        return normalized;
    }

    private boolean isAuthorizedInternalCall(String providedToken) {
        if (internalServiceToken != null && !internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && MessageDigest.isEqual(
                        providedToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.trim().getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_INTERNAL_SERVICE".equals(a.getAuthority()));
    }
}
