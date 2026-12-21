package com.example.assessmentservice.service;

import com.example.assessmentservice.client.LearningTargetClient;
import com.example.assessmentservice.client.LearningTargetClient.CandidateTargetSummary;
import com.example.assessmentservice.common.domain.Level;
import com.example.assessmentservice.common.domain.Score;
import com.example.assessmentservice.dto.SelfAssessmentDto.*;
import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.SelfAssessment;
import com.example.assessmentservice.entity.SelfAssessmentScore;
import com.example.assessmentservice.entity.SelfAssessmentScoreId;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.exception.ConflictException;
import com.example.assessmentservice.exception.ResourceNotFoundException;
import com.example.assessmentservice.metrics.AssessmentMetrics;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SelfAssessmentRepository;
import com.example.assessmentservice.repository.SelfAssessmentScoreRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class SelfAssessmentService {

    public static final int COOLDOWN_DAYS = 7;
    public static final int COMPARISON_THRESHOLD = 15;
    private static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter MESSAGE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final EvaluationTemplateRepository templateRepository;
    private final SkillRepository skillRepository;
    private final SelfAssessmentRepository selfAssessmentRepository;
    private final SelfAssessmentScoreRepository selfAssessmentScoreRepository;
    private final SkillScoreRepository skillScoreRepository;
    private final SkillEvidenceRepository skillEvidenceRepository;
    private final LearningTargetClient learningTargetClient;
    private final AssessmentMetrics assessmentMetrics;
    private final Clock clock;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    private volatile Boolean isPostgresDb;

    @Autowired
    public SelfAssessmentService(
            EvaluationTemplateRepository templateRepository,
            SkillRepository skillRepository,
            SelfAssessmentRepository selfAssessmentRepository,
            SelfAssessmentScoreRepository selfAssessmentScoreRepository,
            SkillScoreRepository skillScoreRepository,
            SkillEvidenceRepository skillEvidenceRepository,
            @Autowired(required = false) LearningTargetClient learningTargetClient,
            @Autowired(required = false) AssessmentMetrics assessmentMetrics) {
        this(
                templateRepository,
                skillRepository,
                selfAssessmentRepository,
                selfAssessmentScoreRepository,
                skillScoreRepository,
                skillEvidenceRepository,
                learningTargetClient,
                assessmentMetrics,
                Clock.systemUTC());
    }

    public SelfAssessmentService(
            EvaluationTemplateRepository templateRepository,
            SkillRepository skillRepository,
            SelfAssessmentRepository selfAssessmentRepository,
            SelfAssessmentScoreRepository selfAssessmentScoreRepository,
            SkillScoreRepository skillScoreRepository,
            SkillEvidenceRepository skillEvidenceRepository,
            LearningTargetClient learningTargetClient,
            AssessmentMetrics assessmentMetrics,
            Clock clock) {
        this.templateRepository = templateRepository;
        this.skillRepository = skillRepository;
        this.selfAssessmentRepository = selfAssessmentRepository;
        this.selfAssessmentScoreRepository = selfAssessmentScoreRepository;
        this.skillScoreRepository = skillScoreRepository;
        this.skillEvidenceRepository = skillEvidenceRepository;
        this.learningTargetClient = learningTargetClient;
        this.assessmentMetrics = assessmentMetrics;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Transactional
    public SelfAssessmentSubmitResponse submitSelfAssessment(UUID userId, SubmitSelfAssessmentRequest request) {
        if (assessmentMetrics != null) {
            return assessmentMetrics.record(AssessmentMetrics.OperationType.SELF_ASSESSMENT,
                    () -> doSubmitSelfAssessment(userId, request));
        }
        return doSubmitSelfAssessment(userId, request);
    }

    private SelfAssessmentSubmitResponse doSubmitSelfAssessment(UUID userId, SubmitSelfAssessmentRequest request) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        if (request == null || request.templateId() == null) {
            throw new IllegalArgumentException("Mã khung tự đánh giá không được để trống");
        }
        if (request.scores() == null || request.scores().isEmpty()) {
            throw new IllegalArgumentException("Danh sách điểm tự đánh giá không được để trống");
        }

        EvaluationTemplate template = templateRepository.findWithCriteriaById(request.templateId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khung tự đánh giá"));
        if (Boolean.FALSE.equals(template.getActive())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khung tự đánh giá hiện không hoạt động");
        }
        List<EvaluationCriteria> criteria = template.getCriteria();
        if (criteria == null || criteria.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khung tự đánh giá chưa có tiêu chí kỹ năng nào");
        }

        acquireUserCooldownLock(userId);
        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime cooldownCutoff = now.minusDays(COOLDOWN_DAYS);
        selfAssessmentRepository.findLatestForUpdate(userId).ifPresent(latest -> {
            if (latest.getSubmittedAt() != null && latest.getSubmittedAt().isAfter(cooldownCutoff)) {
                OffsetDateTime nextAllowedAt = latest.getSubmittedAt().plusDays(COOLDOWN_DAYS);
                String formattedNext = nextAllowedAt.atZoneSameInstant(DISPLAY_ZONE).format(MESSAGE_TIME_FORMATTER);
                throw new ConflictException(
                        "Bạn chỉ được gửi tự đánh giá tối đa 1 lần mỗi 7 ngày. Vui lòng thử lại sau " + formattedNext);
            }
        });

        Map<UUID, Skill> templateSkillsById = new HashMap<>();
        for (EvaluationCriteria criterion : criteria) {
            if (criterion.getSkill() != null && criterion.getSkill().getId() != null) {
                templateSkillsById.put(criterion.getSkill().getId(), criterion.getSkill());
            }
        }

        Set<UUID> seenSkillIds = new HashSet<>();
        List<SelfAssessmentScoreInput> validatedInputs = new ArrayList<>(request.scores().size());
        Map<UUID, Skill> resolvedSkills = new HashMap<>();

        for (SelfAssessmentScoreInput input : request.scores()) {
            if (input == null || input.skillId() == null) {
                throw new IllegalArgumentException("Mã kỹ năng không được để trống");
            }
            if (!seenSkillIds.add(input.skillId())) {
                throw new IllegalArgumentException("Danh sách kỹ năng tự đánh giá không được trùng lặp");
            }
            if (input.score() == null || input.score() < 0 || input.score() > 100) {
                throw new IllegalArgumentException("Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100");
            }
            if (!templateSkillsById.containsKey(input.skillId())) {
                throw new IllegalArgumentException("Kỹ năng không thuộc khung tự đánh giá đã chọn: " + input.skillId());
            }
            Skill skill = skillRepository.findById(input.skillId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy kỹ năng: " + input.skillId()));

            resolvedSkills.put(skill.getId(), skill);
            validatedInputs.add(input);
        }

        SelfAssessment assessment = SelfAssessment.builder()
                .userId(userId)
                .template(template)
                .submittedAt(now)
                .build();
        assessment = selfAssessmentRepository.saveAndFlush(assessment);

        List<SelfAssessmentScore> scoreEntities = new ArrayList<>(validatedInputs.size());
        List<SelfAssessmentScoreResponse> scoreResponses = new ArrayList<>(validatedInputs.size());
        for (SelfAssessmentScoreInput input : validatedInputs) {
            Skill skill = resolvedSkills.get(input.skillId());
            String normalizedNote = (input.note() != null && !input.note().isBlank()) ? input.note().trim() : null;

            SelfAssessmentScore scoreEntity = SelfAssessmentScore.builder()
                    .id(new SelfAssessmentScoreId(assessment.getId(), skill.getId()))
                    .assessment(assessment)
                    .skill(skill)
                    .score(input.score().shortValue())
                    .note(normalizedNote)
                    .build();
            scoreEntities.add(scoreEntity);
            scoreResponses.add(new SelfAssessmentScoreResponse(
                    skill.getId(),
                    skill.getName(),
                    input.score(),
                    normalizedNote));
        }

        selfAssessmentScoreRepository.saveAll(scoreEntities);

        // Cập nhật đồng thời skill_evidences (SELF) và skill_scores.self_score, giữ nguyên verified_score hiện có
        for (SelfAssessmentScoreInput input : validatedInputs) {
            Skill skill = resolvedSkills.get(input.skillId());
            SkillEvidence evidence = skillEvidenceRepository
                    .findByUserIdAndSkillIdAndSourceAndSourceRef(
                            userId, skill.getId(), "SELF", "SELF_" + skill.getCode())
                    .orElseGet(() -> SkillEvidence.builder()
                            .userId(userId)
                            .skill(skill)
                            .source("SELF")
                            .sourceRef("SELF_" + skill.getCode())
                            .title("Self-reported " + skill.getName())
                            .verified(false)
                            .build());
            evidence.updateScore(Score.of(input.score().shortValue()));
            skillEvidenceRepository.save(evidence);

            SkillScore skillScore = skillScoreRepository.findByUserIdAndSkillId(userId, skill.getId())
                    .orElseGet(() -> SkillScore.builder()
                            .userId(userId)
                            .skillId(skill.getId())
                            .verifiedScore(null)
                            .level(Level.fromScore((Short) null).label())
                            .build());
            skillScore.setSelfScore(input.score().shortValue());
            if (skillScore.getLevel() == null) {
                skillScore.setLevel(Level.fromScore(skillScore.getVerifiedScore()).label());
            }
            skillScore.setUpdatedAt(now);
            skillScoreRepository.save(skillScore);
        }

        return new SelfAssessmentSubmitResponse(
                assessment.getId(),
                template.getId(),
                template.getName(),
                assessment.getSubmittedAt(),
                assessment.getSubmittedAt().plusDays(COOLDOWN_DAYS),
                scoreResponses);
    }

    @Transactional(readOnly = true)
    public SelfAssessmentTemplateResponse getSelfAssessmentTemplate(UUID userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }

        List<EvaluationTemplate> activeTemplates = templateRepository.findAllActiveWithCriteriaOrderByNameAsc().stream()
                .filter(t -> t.getCriteria() != null && !t.getCriteria().isEmpty())
                .toList();
        if (activeTemplates.isEmpty()) {
            throw new ResourceNotFoundException("Hiện chưa có khung tiêu chí tự đánh giá nào khả dụng");
        }

        CandidateTargetSummary target = learningTargetClient != null
                ? learningTargetClient.getCurrentTarget(userId).orElse(null)
                : null;

        EvaluationTemplate selected = selectTemplateForTarget(activeTemplates, target);

        List<SelfAssessmentTemplateSkillDto> skills = selected.getCriteria().stream()
                .filter(c -> c.getSkill() != null && c.getSkill().getId() != null)
                .sorted(Comparator.comparing(
                        c -> c.getCreatedAt() != null ? c.getCreatedAt() : OffsetDateTime.MIN))
                .map(c -> new SelfAssessmentTemplateSkillDto(
                        c.getSkill().getId(),
                        c.getSkill().getName(),
                        c.getDescription()))
                .toList();

        return new SelfAssessmentTemplateResponse(selected.getId(), selected.getName(), skills);
    }

    @Transactional(readOnly = true)
    public List<SkillComparisonItem> getSkillComparison(UUID userId) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }

        List<SkillScore> skillScores = skillScoreRepository != null
                ? skillScoreRepository.findByUserId(userId)
                : List.of();

        Optional<SelfAssessment> latestAssessment = selfAssessmentRepository.findTopByUserIdOrderBySubmittedAtDesc(userId);
        List<SelfAssessmentScore> latestScores = latestAssessment
                .map(a -> selfAssessmentScoreRepository.findWithSkillByAssessmentId(a.getId()))
                .orElse(List.of());

        Set<UUID> scoreSkillIds = new HashSet<>();
        for (SkillScore score : skillScores) {
            if (score.getSkillId() != null) {
                scoreSkillIds.add(score.getSkillId());
            }
        }
        Map<UUID, Skill> skillsById = new HashMap<>();
        if (!scoreSkillIds.isEmpty()) {
            for (Skill skill : skillRepository.findAllById(scoreSkillIds)) {
                skillsById.put(skill.getId(), skill);
            }
        }

        Map<UUID, ComparisonAccumulator> merged = new LinkedHashMap<>();
        for (SkillScore score : skillScores) {
            if (score.getSkillId() == null) {
                continue;
            }
            Skill skill = skillsById.get(score.getSkillId());
            String skillName = skill != null ? skill.getName() : score.getSkillId().toString();
            Integer measured = score.getVerifiedScore() != null ? score.getVerifiedScore().intValue() : null;
            Integer self = score.getSelfScore() != null ? score.getSelfScore().intValue() : null;
            merged.put(score.getSkillId(), new ComparisonAccumulator(score.getSkillId(), skillName, measured, self, null));
        }

        for (SelfAssessmentScore latest : latestScores) {
            if (latest.getSkill() == null || latest.getSkill().getId() == null) {
                continue;
            }
            UUID skillId = latest.getSkill().getId();
            String skillName = latest.getSkill().getName();
            Integer latestSelf = latest.getScore() != null ? latest.getScore().intValue() : null;
            ComparisonAccumulator existing = merged.get(skillId);
            if (existing == null) {
                merged.put(skillId, new ComparisonAccumulator(skillId, skillName, null, latestSelf, latest.getNote()));
            } else {
                Integer effectiveSelf = existing.self != null ? existing.self : latestSelf;
                merged.put(skillId, new ComparisonAccumulator(
                        skillId,
                        existing.skillName,
                        existing.measured,
                        effectiveSelf,
                        latest.getNote()));
            }
        }

        return merged.values().stream()
                .map(acc -> toComparisonItem(acc))
                .sorted(Comparator.comparing(SkillComparisonItem::skillName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private SkillComparisonItem toComparisonItem(ComparisonAccumulator acc) {
        if (acc.measured == null || acc.self == null) {
            return new SkillComparisonItem(
                    acc.skillId,
                    acc.skillName,
                    acc.measured,
                    acc.self,
                    null,
                    ComparisonFlag.NO_DATA,
                    acc.note);
        }
        int gap = acc.self - acc.measured;
        ComparisonFlag flag;
        if (gap > COMPARISON_THRESHOLD) {
            flag = ComparisonFlag.OVER;
        } else if (gap < -COMPARISON_THRESHOLD) {
            flag = ComparisonFlag.UNDER;
        } else {
            flag = ComparisonFlag.MATCH;
        }
        return new SkillComparisonItem(
                acc.skillId,
                acc.skillName,
                acc.measured,
                acc.self,
                gap,
                flag,
                acc.note);
    }

    private EvaluationTemplate selectTemplateForTarget(
            List<EvaluationTemplate> activeTemplates,
            CandidateTargetSummary target) {
        if (target != null && target.targetName() != null && !target.targetName().isBlank()) {
            String normTarget = target.targetName().trim().toLowerCase(Locale.ROOT);

            // 1. Khớp trực tiếp theo position của template
            Optional<EvaluationTemplate> directMatch = activeTemplates.stream()
                    .filter(t -> t.getPosition() != null && !t.getPosition().isBlank())
                    .filter(t -> {
                        String normPos = t.getPosition().trim().toLowerCase(Locale.ROOT);
                        return normTarget.contains(normPos) || normPos.contains(normTarget);
                    })
                    .findFirst();
            if (directMatch.isPresent()) {
                return directMatch.get();
            }

            // 2. Khớp theo từ khóa miền kỹ năng (hỗ trợ cả POSITION và JOB title)
            List<String> keywords = extractKeywords(normTarget);
            if (!keywords.isEmpty()) {
                Optional<EvaluationTemplate> keywordMatch = activeTemplates.stream()
                        .filter(t -> matchesAnyKeyword(t, keywords))
                        .findFirst();
                if (keywordMatch.isPresent()) {
                    return keywordMatch.get();
                }
            }
        }

        // 3. Fallback về mẫu mặc định (ưu tiên mẫu chung position IS NULL -> "Phỏng vấn kỹ thuật chung" -> mẫu đầu tiên)
        return activeTemplates.stream()
                .filter(t -> t.getPosition() == null || t.getPosition().isBlank())
                .min(Comparator.comparingInt(t -> t.getName() != null && t.getName().toLowerCase(Locale.ROOT).contains("chung") ? 0 : 1))
                .orElse(activeTemplates.get(0));
    }

    private List<String> extractKeywords(String normTarget) {
        if (normTarget.contains("frontend") || normTarget.contains("react")
                || normTarget.contains("mobile") || normTarget.contains("flutter")
                || normTarget.contains("typescript")) {
            return List.of("frontend", "mobile", "react");
        }
        if (normTarget.contains("java") || normTarget.contains("spring") || normTarget.contains("backend")) {
            return List.of("java", "backend");
        }
        if (normTarget.contains("fullstack")) {
            return List.of("fullstack", "java");
        }
        if (normTarget.contains("test") || normTarget.contains("qa")) {
            return List.of("test", "qa");
        }
        return List.of();
    }

    private boolean matchesAnyKeyword(EvaluationTemplate template, List<String> keywords) {
        String pos = template.getPosition() != null ? template.getPosition().toLowerCase(Locale.ROOT) : "";
        String name = template.getName() != null ? template.getName().toLowerCase(Locale.ROOT) : "";
        for (String kw : keywords) {
            if (pos.contains(kw) || name.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private void acquireUserCooldownLock(UUID userId) {
        if (jdbcTemplate == null || userId == null || !isPostgres()) {
            return;
        }
        String lockKey = "self_assessment:" + userId;
        jdbcTemplate.execute((Connection conn) -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))")) {
                ps.setString(1, lockKey);
                ps.execute();
            }
            return null;
        });
    }

    private boolean isPostgres() {
        Boolean cached = isPostgresDb;
        if (cached != null) {
            return cached;
        }
        boolean pg = false;
        if (jdbcTemplate != null) {
            DataSource ds = jdbcTemplate.getDataSource();
            if (ds != null) {
                try (Connection conn = ds.getConnection()) {
                    String product = conn.getMetaData().getDatabaseProductName();
                    pg = product != null && product.toLowerCase(Locale.ROOT).contains("postgresql");
                } catch (Exception ignored) {
                    pg = false;
                }
            }
        }
        isPostgresDb = pg;
        return pg;
    }

    private record ComparisonAccumulator(
            UUID skillId,
            String skillName,
            Integer measured,
            Integer self,
            String note
    ) {
    }
}
