package com.example.profileservice.controller;

import com.example.profileservice.common.ApiResponse;
import com.example.profileservice.common.domain.UserId;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.SkillEvidence;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.EvaluationRepository;
import com.example.profileservice.repository.SkillEvidenceRepository;
import com.example.profileservice.service.AdminChangeLogService;
import com.example.profileservice.service.SkillRecomputeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminProfileEvidenceController {

    private final CandidateProfileRepository candidateProfileRepository;
    private final SkillEvidenceRepository skillEvidenceRepository;
    private final AdminChangeLogService changeLogService;
    private SkillRecomputeService skillRecomputeService;
    private EvaluationRepository evaluationRepository;

    @Autowired(required = false)
    public void setSkillRecomputeService(SkillRecomputeService skillRecomputeService) {
        this.skillRecomputeService = skillRecomputeService;
    }

    @Autowired(required = false)
    public void setEvaluationRepository(EvaluationRepository evaluationRepository) {
        this.evaluationRepository = evaluationRepository;
    }

    // ========== PROFILE UPDATE ==========

    public record ProfileUpdateRequest(
            @NotBlank String reason,
            String fullName,
            String dob,
            String gender,
            String phone,
            String email,
            String address,
            String headline,
            String summary
    ) {}

    @PutMapping("/profiles/{userId}")
    @Transactional
    public ResponseEntity<ApiResponse<CandidateProfile>> updateProfile(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable UUID userId,
            @Valid @RequestBody ProfileUpdateRequest request) {

        requireAdmin(adminId, role);

        CandidateProfile profile = candidateProfileRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy hồ sơ ứng viên"));

        validateReason(request.reason);

        // Track changes for logging
        StringBuilder oldValues = new StringBuilder();
        StringBuilder newValues = new StringBuilder();

        if (request.fullName != null && !request.fullName.equals(profile.getFullName())) {
            appendChange(oldValues, newValues, "fullName", profile.getFullName(), request.fullName);
            profile.setFullName(request.fullName);
        }
        if (request.dob != null && !request.dob.equals(profile.getDob() != null ? profile.getDob().toString() : null)) {
            appendChange(oldValues, newValues, "dob", profile.getDob(), request.dob);
            profile.setDob(request.dob != null ? java.time.LocalDate.parse(request.dob) : null);
        }
        if (request.gender != null && !request.gender.equals(profile.getGender())) {
            appendChange(oldValues, newValues, "gender", profile.getGender(), request.gender);
            profile.setGender(request.gender);
        }
        if (request.phone != null && !request.phone.equals(profile.getPhone())) {
            appendChange(oldValues, newValues, "phone", profile.getPhone(), request.phone);
            profile.setPhone(request.phone);
        }
        if (request.email != null && !request.email.equals(profile.getEmail())) {
            appendChange(oldValues, newValues, "email", profile.getEmail(), request.email);
            profile.setEmail(request.email);
        }
        if (request.address != null && !request.address.equals(profile.getAddress())) {
            appendChange(oldValues, newValues, "address", profile.getAddress(), request.address);
            profile.setAddress(request.address);
        }
        if (request.headline != null && !request.headline.equals(profile.getHeadline())) {
            appendChange(oldValues, newValues, "headline", profile.getHeadline(), request.headline);
            profile.setHeadline(request.headline);
        }
        if (request.summary != null && !request.summary.equals(profile.getSummary())) {
            appendChange(oldValues, newValues, "summary", profile.getSummary(), request.summary);
            profile.setSummary(request.summary);
        }

        if (oldValues.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không có thay đổi nào");
        }

        CandidateProfile saved = candidateProfileRepository.save(profile);

        changeLogService.logChangeWithReason("PROFILE", userId, "update",
                oldValues.toString(), newValues.toString(), request.reason, adminId);

        return ResponseEntity.ok(ApiResponse.success("Cập nhật hồ sơ thành công", saved));
    }

    // ========== EVIDENCE UPDATE ==========

    public record EvidenceUpdateRequest(
            @NotBlank String reason,
            Short score,
            String title,
            Boolean verified
    ) {}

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

        return ResponseEntity.ok(ApiResponse.success("Cập nhật bằng chứng thành công", saved));
    }

    // ========== HELPERS ==========

    public record EvidenceMentorInfo(UUID evidenceId, String source, UUID mentorId) {}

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

    private void appendChange(StringBuilder oldValues, StringBuilder newValues, String field, Object oldVal, Object newVal) {
        if (oldValues.length() > 0) {
            oldValues.append("; ");
            newValues.append("; ");
        }
        oldValues.append(field).append("=").append(oldVal != null ? oldVal : "null");
        newValues.append(field).append("=").append(newVal != null ? newVal : "null");
    }
}