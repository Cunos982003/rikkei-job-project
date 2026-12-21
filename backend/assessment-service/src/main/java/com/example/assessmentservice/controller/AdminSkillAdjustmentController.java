package com.example.assessmentservice.controller;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.client.JobMatchStaleClient;
import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.dto.ScoreAdjustmentDto;
import com.example.assessmentservice.entity.CandidateCompositeScore;
import com.example.assessmentservice.entity.ScoreAdjustment;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.repository.CandidateCompositeScoreRepository;
import com.example.assessmentservice.repository.ScoreAdjustmentRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import com.example.assessmentservice.service.AdminChangeLogService;
import com.example.assessmentservice.service.CompositeScoreService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminSkillAdjustmentController {

    private final SkillRepository skillRepo;
    private final SkillScoreRepository scoreRepo;
    private final ScoreAdjustmentRepository adjustmentRepo;
    private final CandidateCompositeScoreRepository compositeScoreRepo;
    private final AdminChangeLogService changeLogService;
    private final CompositeScoreService compositeScoreService;

    private JobMatchStaleClient jobMatchStaleClient;
    private AssessmentNotificationClient notificationClient;

    @Autowired(required = false)
    public void setJobMatchStaleClient(JobMatchStaleClient jobMatchStaleClient) {
        this.jobMatchStaleClient = jobMatchStaleClient;
    }

    @Autowired(required = false)
    public void setNotificationClient(AssessmentNotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    public record UpdateSkillScoreRequest(
            Short score,
            String reason
    ) {}

    public record RemoveSkillScoreRequest(
            String reason
    ) {}

    @Operation(summary = "Cập nhật adjust kỹ năng điểm số")
    @PutMapping("/{id}/skills/{skillId}/score")
    @Transactional
    public ResponseEntity<ApiResponse<ScoreAdjustmentDto>> adjustSkillScore(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable("id") UUID userId,
            @PathVariable("skillId") UUID skillId,
            @RequestBody(required = false) UpdateSkillScoreRequest request) {

        requireAdmin(adminId, role);

        if (request == null || request.score() == null || request.score() < 0 || request.score() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm kỹ năng phải trong khoảng từ 0 đến 100");
        }
        String trimmedReason = validateReason(request.reason());

        Skill skill = skillRepo.findById(skillId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy kỹ năng"));

        Short oldScore = scoreRepo.findByUserIdAndSkillId(userId, skillId)
                .map(SkillScore::getVerifiedScore)
                .orElse(null);

        OffsetDateTime now = OffsetDateTime.now();
        adjustmentRepo.findByUserIdAndSkillIdAndRemovedAtIsNull(userId, skillId)
                .ifPresent(previous -> {
                    previous.setRemovedAt(now);
                    adjustmentRepo.saveAndFlush(previous);
                });

        ScoreAdjustment created = ScoreAdjustment.builder()
                .userId(userId)
                .skillId(skillId)
                .oldScore(oldScore)
                .newScore(request.score())
                .reason(trimmedReason)
                .adminId(adminId)
                .createdAt(now)
                .build();
        ScoreAdjustment saved = adjustmentRepo.saveAndFlush(created);

        changeLogService.logChangeWithReason(
                "SCORE_ADJUSTMENT",
                saved.getId(),
                skill.getCode() + ".verified_score",
                oldScore != null ? String.valueOf(oldScore) : null,
                String.valueOf(saved.getNewScore()),
                trimmedReason,
                adminId
        );

        CandidateCompositeScore composite = compositeScoreService.recomputeComposite(userId);
        if (jobMatchStaleClient != null) {
            runAfterCommit(() -> jobMatchStaleClient.markStaleForUser(userId));
        }

        if (notificationClient != null) {
            String skillName = skill.getName() != null ? skill.getName() : skill.getCode();
            Short newScoreVal = saved.getNewScore();
            UUID adjId = saved.getId();
            notifySkillAdjustedAfterCommit(
                    userId,
                    "Điểm kỹ năng của bạn vừa được Quản trị viên điều chỉnh",
                    "Quản trị viên đã điều chỉnh điểm xác thực kỹ năng \"" + skillName + "\" thành "
                            + newScoreVal + "/100. Lý do: " + trimmedReason,
                    "SKILL_SCORE_ADJUSTED",
                    "skill-adj:" + adjId);
        }

        return ResponseEntity.ok(ApiResponse.success(
                "Chỉnh sửa điểm kỹ năng thành công",
                toDto(saved, skill, composite)
        ));
    }

    @Operation(summary = "Xóa kỹ năng điểm số điều chỉnh điểm")
    @DeleteMapping("/{id}/skills/{skillId}/score")
    @Transactional
    public ResponseEntity<ApiResponse<ScoreAdjustmentDto>> removeSkillScoreAdjustment(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable("id") UUID userId,
            @PathVariable("skillId") UUID skillId,
            @RequestParam(value = "reason", required = false) String reasonParam,
            @RequestBody(required = false) RemoveSkillScoreRequest request) {

        requireAdmin(adminId, role);

        String rawReason = (request != null && request.reason() != null) ? request.reason() : reasonParam;
        String trimmedReason = validateReason(rawReason);

        Skill skill = skillRepo.findById(skillId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy kỹ năng"));

        ScoreAdjustment active = adjustmentRepo.findByUserIdAndSkillIdAndRemovedAtIsNull(userId, skillId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Không có điểm chỉnh tay nào đang áp dụng cho kỹ năng này"));

        OffsetDateTime now = OffsetDateTime.now();
        active.setRemovedAt(now);
        ScoreAdjustment saved = adjustmentRepo.saveAndFlush(active);

        CandidateCompositeScore composite = compositeScoreService.recomputeComposite(userId);
        Short restoredScore = scoreRepo.findByUserIdAndSkillId(userId, skillId)
                .map(SkillScore::getVerifiedScore)
                .orElse(null);

        changeLogService.logChangeWithReason(
                "SCORE_ADJUSTMENT",
                saved.getId(),
                skill.getCode() + ".removed_at",
                String.valueOf(saved.getNewScore()),
                restoredScore != null ? String.valueOf(restoredScore) : null,
                trimmedReason,
                adminId
        );

        if (jobMatchStaleClient != null) {
            runAfterCommit(() -> jobMatchStaleClient.markStaleForUser(userId));
        }

        if (notificationClient != null) {
            String skillName = skill.getName() != null ? skill.getName() : skill.getCode();
            UUID adjId = saved.getId();
            notifySkillAdjustedAfterCommit(
                    userId,
                    "Điểm chỉnh tay kỹ năng đã được gỡ bỏ",
                    "Quản trị viên đã gỡ bỏ điểm chỉnh tay kỹ năng \"" + skillName
                            + "\" và tính lại từ bằng chứng"
                            + (restoredScore != null ? " (điểm mới: " + restoredScore + "/100)" : "")
                            + ". Lý do: " + trimmedReason,
                    "SKILL_SCORE_ADJUSTMENT_REMOVED",
                    "skill-adj-rm:" + adjId);
        }

        return ResponseEntity.ok(ApiResponse.success(
                "Đã gỡ bỏ điểm chỉnh tay và tính lại từ bằng chứng",
                toDto(saved, skill, composite)
        ));
    }

    private void notifySkillAdjustedAfterCommit(UUID userId, String title, String body, String kind, String idemKey) {
        runAfterCommit(() -> notificationClient.sendNotification(
                userId,
                "CANDIDATE",
                "PROFILE_REVIEWED",
                title,
                body,
                "/profile/skills",
                Map.of("kind", kind),
                idemKey));
    }

    private void runAfterCommit(Runnable action) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            action.run();
                        }
                    });
        } else {
            action.run();
        }
    }

    @Operation(summary = "Lấy điều chỉnh điểm")
    @GetMapping("/{id}/skills/adjustments")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<ScoreAdjustmentDto>>> getAdjustments(
            @RequestHeader(value = "X-User-Id", required = false) UUID adminId,
            @RequestHeader(value = "X-User-Role", required = false) String role,
            @PathVariable("id") UUID userId) {

        requireAdmin(adminId, role);

        Map<UUID, Skill> skillsById = skillRepo.findAll().stream()
                .collect(Collectors.toMap(Skill::getId, s -> s, (a, b) -> a));
        CandidateCompositeScore composite = compositeScoreRepo.findById(userId).orElse(null);

        List<ScoreAdjustmentDto> items = adjustmentRepo.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(adj -> toDto(adj, skillsById.get(adj.getSkillId()), composite))
                .toList();

        return ResponseEntity.ok(ApiResponse.success("Lấy lịch sử chỉnh sửa điểm thành công", items));
    }

    private void requireAdmin(UUID adminId, String role) {
        if (adminId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thiếu header X-User-Id");
        }
        String normalized = role == null ? "" : role.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
        if (!"ADMIN".equals(normalized)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ ADMIN mới được thực hiện thao tác này");
        }
    }

    private String validateReason(String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do chỉnh sửa điểm là bắt buộc");
        }
        String trimmed = reason.trim();
        if (trimmed.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Lý do không được vượt quá 1000 ký tự");
        }
        return trimmed;
    }

    private ScoreAdjustmentDto toDto(ScoreAdjustment adj, Skill skill, CandidateCompositeScore composite) {
        return new ScoreAdjustmentDto(
                adj.getId(),
                adj.getUserId(),
                adj.getSkillId(),
                skill != null ? skill.getCode() : null,
                skill != null ? skill.getName() : null,
                adj.getOldScore(),
                adj.getNewScore(),
                adj.getReason(),
                adj.getAdminId(),
                adj.getCreatedAt(),
                adj.getRemovedAt(),
                adj.getRemovedAt() == null,
                composite != null ? composite.getOverallScore() : null,
                composite != null ? composite.getLevel() : null
        );
    }
}
