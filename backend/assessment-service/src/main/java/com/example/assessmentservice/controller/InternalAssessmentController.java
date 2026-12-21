package com.example.assessmentservice.controller;

import com.example.assessmentservice.common.ApiResponse;
import com.example.assessmentservice.common.domain.Level;
import com.example.assessmentservice.dto.BadgeSummaryDto;
import com.example.assessmentservice.dto.SkillProfileResponse;
import com.example.assessmentservice.service.CompetencyQueryService;
import com.example.assessmentservice.entity.CandidateCompositeScore;
import com.example.assessmentservice.entity.Evaluation;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillMapping;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.repository.CandidateCompositeScoreRepository;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import com.example.assessmentservice.service.SkillProfileMapper;
import com.example.assessmentservice.service.SkillProfileService;
import com.example.assessmentservice.service.SkillRecomputeService;
import com.example.assessmentservice.skill.application.dto.ExternalRecordDto;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.swagger.v3.oas.annotations.Operation;
@RestController
@RequestMapping("/api/v1/profiles/internal")
@RequiredArgsConstructor
public class InternalAssessmentController {

    private final SkillRecomputeService skillRecomputeService;
    private final SkillProfileService skillProfileService;
    private final SkillRepository skillRepo;
    private final SkillMappingRepository mappingRepo;
    private final SkillScoreRepository scoreRepo;
    private final SkillEvidenceRepository evidenceRepo;
    private final CandidateCompositeScoreRepository compositeScoreRepo;
    private final SkillProfileMapper mapper;
    private final JdbcTemplate jdbcTemplate;

    private EvaluationRepository evaluationRepository;
    private EvaluationTemplateRepository evaluationTemplateRepository;
    private CompetencyQueryService competencyQueryService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEvaluationRepository(EvaluationRepository evaluationRepository) {
        this.evaluationRepository = evaluationRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEvaluationTemplateRepository(EvaluationTemplateRepository evaluationTemplateRepository) {
        this.evaluationTemplateRepository = evaluationTemplateRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setCompetencyQueryService(CompetencyQueryService competencyQueryService) {
        this.competencyQueryService = competencyQueryService;
    }

    @Value("${app.internal.service-token:}")
    private String internalServiceToken;

    public record SkillScoreSummaryItem(
            UUID skillId,
            String code,
            String name,
            Short verifiedScore,
            Short selfScore,
            String level
    ) {}

    public record UserAssessmentSummary(
            UUID userId,
            int overallScore,
            String level,
            List<SkillScoreSummaryItem> skills
    ) {}

    @Operation(summary = "Lấy pm source codes (nội bộ)")
    @GetMapping("/pm-source-codes")
    public ResponseEntity<ApiResponse<List<String>>> getPmSourceCodes(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        List<String> codes = mappingRepo.findBySource("PM").stream()
                .map(SkillMapping::getSourceCode)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách PM source codes thành công", codes));
    }

    @Operation(summary = "Tạo hoặc cập nhật tự đánh giá kỹ năng từ json (nội bộ)")
    @PutMapping("/{userId}/self-skills-json")
    public ResponseEntity<ApiResponse<Void>> upsertSelfSkillsFromJson(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @PathVariable UUID userId,
            @RequestBody(required = false) String rawJson) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        skillProfileService.upsertSelfSkillsFromJson(userId, rawJson);
        return ResponseEntity.ok(ApiResponse.success("Đã cập nhật kỹ năng tự khai", null));
    }

    @Operation(summary = "Lấy mới nhất Mentor nhận xét (nội bộ)")
    @GetMapping("/{userId}/latest-mentor-comment")
    public ResponseEntity<ApiResponse<String>> getLatestMentorComment(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @PathVariable UUID userId,
            @RequestParam(required = false) String batchId) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        String comment = null;
        if (batchId != null && !batchId.isBlank()) {
            List<String> byBatch = jdbcTemplate.queryForList(
                    "SELECT overall_comment FROM evaluations WHERE user_id = ? AND context = 'INTERNSHIP' AND status = 'SUBMITTED' AND batch_id = ? AND overall_comment IS NOT NULL AND TRIM(overall_comment) <> '' ORDER BY submitted_at DESC NULLS LAST, updated_at DESC LIMIT 1",
                    String.class, userId, batchId.trim());
            if (!byBatch.isEmpty()) {
                comment = byBatch.get(0);
            }
        }
        if (comment == null) {
            List<String> latest = jdbcTemplate.queryForList(
                    "SELECT overall_comment FROM evaluations WHERE user_id = ? AND context = 'INTERNSHIP' AND status = 'SUBMITTED' AND overall_comment IS NOT NULL AND TRIM(overall_comment) <> '' ORDER BY submitted_at DESC NULLS LAST, updated_at DESC LIMIT 1",
                    String.class, userId);
            if (!latest.isEmpty()) {
                comment = latest.get(0);
            }
        }
        return ResponseEntity.ok(ApiResponse.success("OK", comment));
    }

    @Operation(summary = "Tính lại người dùng kỹ năng (nội bộ)")
    @PostMapping("/{userId}/recompute")
    public ResponseEntity<ApiResponse<Void>> recomputeUserSkills(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @PathVariable UUID userId,
            @RequestBody(required = false) List<ExternalRecordDto> records) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        skillRecomputeService.recomputeSkills(userId, records != null ? records : List.of());
        return ResponseEntity.ok(ApiResponse.success("Đã tính toán lại điểm kỹ năng", null));
    }

    @Operation(summary = "Lấy người dùng kỹ năng nội bộ")
    @GetMapping("/{userId}/skills")
    public ResponseEntity<ApiResponse<List<SkillProfileResponse>>> getUserSkillsInternal(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @PathVariable UUID userId) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        List<SkillScore> scores = scoreRepo.findByUserId(userId);
        if (scores == null || scores.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Lấy kỹ năng ứng viên thành công", List.of()));
        }
        Set<UUID> skillIds = scores.stream()
                .map(SkillScore::getSkillId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Skill> skillMap = skillRepo.findAllById(skillIds).stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity(), (a, b) -> a));
        Map<UUID, List<SkillEvidence>> evidencesBySkill = evidenceRepo.findByUserId(userId).stream()
                .filter(e -> e.getSkill() != null && e.getSkill().getId() != null)
                .collect(Collectors.groupingBy(e -> e.getSkill().getId()));
        List<SkillProfileResponse> result = scores.stream()
                .map(score -> {
                    Skill skill = skillMap.get(score.getSkillId());
                    if (skill == null) {
                        return null;
                    }
                    List<SkillEvidence> evidences = evidencesBySkill.getOrDefault(skill.getId(), List.of());
                    return mapper.toDto(skill, score, evidences);
                })
                .filter(Objects::nonNull)
                .toList();
        return ResponseEntity.ok(ApiResponse.success("Lấy kỹ năng ứng viên thành công", result));
    }

    @Operation(summary = "Lấy huy hiệu ứng viên (nội bộ)")
    @GetMapping("/{userId}/badges")
    public ResponseEntity<ApiResponse<List<BadgeSummaryDto>>> getUserBadgesInternal(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @PathVariable UUID userId) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        List<BadgeSummaryDto> badges = competencyQueryService != null
                ? competencyQueryService.getBadges(userId)
                : List.of();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách huy hiệu thành công", badges));
    }

    @Operation(summary = "Lấy hàng loạt người dùng bài đánh giá (nội bộ)")
    @PostMapping("/skills/batch")
    public ResponseEntity<ApiResponse<Map<UUID, UserAssessmentSummary>>> getBatchUserAssessments(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @RequestBody(required = false) List<UUID> userIds) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        if (userIds == null || userIds.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Lấy dữ liệu đánh giá thành công", Map.of()));
        }

        List<UUID> distinctIds = userIds.stream().filter(Objects::nonNull).distinct().limit(200).toList();
        Map<UUID, Skill> skillMap = skillRepo.findAll().stream()
                .collect(Collectors.toMap(Skill::getId, Function.identity(), (a, b) -> a));
        Map<UUID, List<SkillScore>> scoresByUser = scoreRepo.findByUserIdIn(distinctIds).stream()
                .collect(Collectors.groupingBy(SkillScore::getUserId));
        Map<UUID, CandidateCompositeScore> compositeByUser = compositeScoreRepo.findByUserIdIn(distinctIds).stream()
                .collect(Collectors.toMap(CandidateCompositeScore::getUserId, Function.identity(), (a, b) -> a));

        Map<UUID, UserAssessmentSummary> response = new LinkedHashMap<>();
        for (UUID uid : distinctIds) {
            List<SkillScore> userScores = scoresByUser.getOrDefault(uid, List.of());
            List<SkillScoreSummaryItem> skillItems = new ArrayList<>(userScores.size());
            double totalScore = 0;
            int scoredCount = 0;

            for (SkillScore ss : userScores) {
                Skill skill = skillMap.get(ss.getSkillId());
                if (skill == null) {
                    continue;
                }
                Short eff = ss.getVerifiedScore();
                if (eff != null) {
                    totalScore += eff.intValue();
                    scoredCount++;
                }
                skillItems.add(new SkillScoreSummaryItem(
                        skill.getId(),
                        skill.getCode(),
                        skill.getName(),
                        ss.getVerifiedScore(),
                        ss.getSelfScore(),
                        ss.getLevel() != null ? ss.getLevel().label() : null
                ));
            }

            int overall = scoredCount > 0 ? (int) Math.round(totalScore / scoredCount) : 0;
            CandidateCompositeScore composite = compositeByUser.get(uid);
            if (composite != null && composite.getOverallScore() != null) {
                overall = composite.getOverallScore();
            }
            String level = (composite != null && composite.getLevel() != null)
                    ? composite.getLevel()
                    : Level.fromScore((short) overall).name();

            response.put(uid, new UserAssessmentSummary(uid, overall, level, skillItems));
        }

        return ResponseEntity.ok(ApiResponse.success("Lấy dữ liệu đánh giá thành công", response));
    }

    public record EnsureEvaluationLinkRequest(
            UUID userId,
            String batchId,
            UUID mentorId,
            UUID evaluationId
    ) {}

    public record EnsureEvaluationLinkResponse(
            UUID evaluationId,
            String status,
            boolean readOnly,
            String periodLabel
    ) {}

    @Operation(summary = "Tạo mới / gửi ensure phiếu đánh giá cho liên kết (nội bộ)")
    @PostMapping("/evaluations/ensure-for-link")
    public ResponseEntity<ApiResponse<EnsureEvaluationLinkResponse>> ensureEvaluationForLink(
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken,
            @RequestBody EnsureEvaluationLinkRequest request) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        if (request == null || request.userId() == null || request.mentorId() == null
                || request.batchId() == null || request.batchId().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error(HttpStatus.BAD_REQUEST, "Thiếu userId, mentorId hoặc batchId"));
        }
        if (evaluationRepository == null || evaluationTemplateRepository == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error(HttpStatus.SERVICE_UNAVAILABLE, "Evaluation repositories unavailable"));
        }

        String cleanBatchId = request.batchId().trim();
        Optional<Evaluation> existing = Optional.empty();
        if (request.evaluationId() != null) {
            existing = evaluationRepository.findById(request.evaluationId());
        }
        if (existing.isEmpty()) {
            existing = evaluationRepository.findFirstByMentorIdAndUserIdAndContextAndBatchIdOrderByUpdatedAtDesc(
                    request.mentorId(), request.userId(), Evaluation.CONTEXT_INTERNSHIP, cleanBatchId);
        }

        Evaluation eval = existing.orElseGet(() -> {
            List<EvaluationTemplate> activeTemplates = evaluationTemplateRepository.findAllActiveWithCriteriaOrderByNameAsc();
            EvaluationTemplate template = activeTemplates.stream()
                    .filter(t -> Evaluation.CONTEXT_INTERNSHIP.equalsIgnoreCase(t.getContext()))
                    .findFirst()
                    .orElseGet(() -> activeTemplates.stream().findFirst().orElseThrow(
                            () -> new IllegalStateException("Chưa có mẫu đánh giá nào đang hoạt động")
                    ));
            Evaluation draft = Evaluation.builder()
                    .template(template)
                    .userId(request.userId())
                    .mentorId(request.mentorId())
                    .context(Evaluation.CONTEXT_INTERNSHIP)
                    .batchId(cleanBatchId)
                    .periodLabel("Đợt " + cleanBatchId)
                    .status(Evaluation.STATUS_DRAFT)
                    .build();
            return evaluationRepository.save(draft);
        });

        boolean readOnly = Evaluation.STATUS_SUBMITTED.equalsIgnoreCase(eval.getStatus());
        return ResponseEntity.ok(ApiResponse.success("OK", new EnsureEvaluationLinkResponse(
                eval.getId(),
                eval.getStatus(),
                readOnly,
                eval.getPeriodLabel()
        )));
    }

    @Operation(summary = "Xóa erase người dùng bài đánh giá dữ liệu (nội bộ)")
    @DeleteMapping("/{userId}/erasure")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<ApiResponse<Void>> eraseUserAssessmentData(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Internal-Service-Token", required = false) String serviceToken) {
        if (!isAuthorized(serviceToken)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(ApiResponse.error(HttpStatus.FORBIDDEN, "Không có quyền gọi API nội bộ"));
        }
        jdbcTemplate.update("DELETE FROM skill_evidences WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM skill_scores WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM candidate_composite_scores WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM self_assessment_scores WHERE assessment_id IN (SELECT id FROM self_assessments WHERE user_id = ?)", userId);
        jdbcTemplate.update("DELETE FROM self_assessments WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM profile_badges WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM score_adjustments WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM evaluation_scores WHERE evaluation_id IN (SELECT id FROM evaluations WHERE user_id = ?)", userId);
        jdbcTemplate.update("DELETE FROM evaluation_jd_skill_scores WHERE evaluation_id IN (SELECT id FROM evaluations WHERE user_id = ?)", userId);
        jdbcTemplate.update("DELETE FROM evaluations WHERE user_id = ?", userId);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa dữ liệu năng lực của ứng viên", null));
    }

    private boolean isAuthorized(String providedToken) {
        if (internalServiceToken != null && !internalServiceToken.isBlank()
                && providedToken != null && !providedToken.isBlank()
                && MessageDigest.isEqual(
                        providedToken.trim().getBytes(StandardCharsets.UTF_8),
                        internalServiceToken.trim().getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_INTERNAL_SERVICE".equals(a.getAuthority()));
    }
}
