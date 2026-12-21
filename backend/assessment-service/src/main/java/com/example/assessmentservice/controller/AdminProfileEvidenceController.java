package com.example.assessmentservice.controller;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.service.AdminChangeLogService;
import com.example.assessmentservice.service.SkillRecomputeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminProfileEvidenceController {

    private final SkillEvidenceRepository skillEvidenceRepository;
    private final AdminChangeLogService changeLogService;
    private SkillRecomputeService skillRecomputeService;
    private EvaluationRepository evaluationRepository;
    private AssessmentNotificationClient notificationClient;

    @Autowired(required = false)
    public void setSkillRecomputeService(SkillRecomputeService skillRecomputeService) {
        this.skillRecomputeService = skillRecomputeService;
    }

    @Autowired(required = false)
    public void setEvaluationRepository(EvaluationRepository evaluationRepository) {
        this.evaluationRepository = evaluationRepository;
    }

    @Autowired(required = false)
    public void setNotificationClient(AssessmentNotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    public record EvidenceUpdateRequest(
            @NotBlank String reason,
            Short score,
            String title,
            Boolean verified
    ) {}

    @Operation(summary = "Cập nhật bằng chứng")
    @PutMapping("/evidences/{evidenceId}")
    @Transactional
    public ResponseEntity<ApiResponse<SkillEvidence>> updateEvidence(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID evidenceId,
            @Valid @RequestBody EvidenceUpdateRequest request) {

        requireAdmin(adminId, role);

        SkillEvidence evidence = skillEvidenceRepository.findByIdWithSkill(evidenceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bằng chứng"));

        validateReason(request.reason);

        StringBuilder oldValues = new StringBuilder();
        StringBuilder newValues = new StringBuilder();

        if (request.score != null && !request.score.equals(evidence.getScore())) {
            if (request.score < 0 || request.score > 100) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm phải nằm trong khoảng 0-100");
            }
            appendChange(oldValues, newValues, "score", evidence.getScore(), request.score);
            evidence.setScore(request.score);
        }
        if (request.title != null && !request.title.equals(evidence.getTitle())) {
            appendChange(oldValues, newValues, "title", evidence.getTitle(), request.title);
            evidence.setTitle(request.title);
        }
        if (request.verified != null && !request.verified.equals(evidence.isVerified())) {
            appendChange(oldValues, newValues, "verified", evidence.isVerified(), request.verified);
            evidence.setVerified(request.verified);
        }

        if (oldValues.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không có thay đổi nào");
        }

        SkillEvidence saved = skillEvidenceRepository.save(evidence);

        changeLogService.logChangeWithReason("EVIDENCE", evidenceId, "update",
                oldValues.toString(), newValues.toString(), request.reason, adminId);

        if (skillRecomputeService != null && (request.score != null || request.verified != null)) {
            skillRecomputeService.recomputeSkills(saved.getUserId(), List.of());
        }

        if (notificationClient != null && saved.getUserId() != null) {
            UUID targetUserId = saved.getUserId();
            String evidenceTitle = saved.getTitle() != null ? saved.getTitle() : "bằng chứng kỹ năng";
            String trimmedReason = request.reason().trim();
            Runnable send = () -> notificationClient.sendNotification(
                    targetUserId,
                    "CANDIDATE",
                    "PROFILE_REVIEWED",
                    "Quản trị viên đã cập nhật bằng chứng kỹ năng của bạn",
                    "Bằng chứng \"" + evidenceTitle + "\" của bạn vừa được Quản trị viên điều chỉnh. Lý do: " + trimmedReason,
                    "/profile/skills",
                    java.util.Map.of("kind", "ADMIN_EVIDENCE_UPDATED", "evidenceId", evidenceId.toString()),
                    null);
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCommit() {
                                send.run();
                            }
                        });
            } else {
                send.run();
            }
        }

        return ResponseEntity.ok(ApiResponse.success("Cập nhật bằng chứng thành công", saved));
    }

    public record EvidenceMentorInfo(UUID evidenceId, String source, UUID mentorId) {}

    @Operation(summary = "Lấy bằng chứng Mentor")
    @GetMapping("/evidences/{evidenceId}/mentor")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<EvidenceMentorInfo>> getEvidenceMentor(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID evidenceId) {
        requireAdmin(adminId, role);

        SkillEvidence evidence = skillEvidenceRepository.findById(evidenceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bằng chứng kỹ năng"));

        UUID mentorId = null;
        if ("MENTOR".equalsIgnoreCase(evidence.getSource())
                && evidence.getSourceRef() != null
                && !evidence.getSourceRef().isBlank()
                && evaluationRepository != null) {
            try {
                UUID evaluationId = UUID.fromString(evidence.getSourceRef().trim());
                mentorId = evaluationRepository.findById(evaluationId)
                        .map(ev -> ev.getMentorId())
                        .orElse(null);
            } catch (IllegalArgumentException ignored) {
                mentorId = null;
            }
        }

        return ResponseEntity.ok(ApiResponse.success(
                "OK",
                new EvidenceMentorInfo(evidence.getId(), evidence.getSource(), mentorId)
        ));
    }

    private void requireAdmin(UUID adminId, String role) {
        if (adminId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }

        String normalized = role == null ? "" : role.trim().toUpperCase().replace("ROLE_", "");
        if (!"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ ADMIN mới được thực hiện thao tác này");
        }
    }

    private void validateReason(String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do là bắt buộc");
        }
        if (reason.trim().length() < 5) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do phải có ít nhất 5 ký tự");
        }
        if (reason.trim().length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do không được vượt quá 1000 ký tự");
        }
    }

    private void appendChange(StringBuilder oldSb, StringBuilder newSb, String field, Object oldVal, Object newVal) {
        if (!oldSb.isEmpty()) {
            oldSb.append("; ");
            newSb.append("; ");
        }
        oldSb.append(field).append("=").append(oldVal);
        newSb.append(field).append("=").append(newVal);
    }
}
