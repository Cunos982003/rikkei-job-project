package com.example.assessmentservice.service;

import com.example.assessmentservice.dto.SelfAssessmentDto.*;
import com.example.assessmentservice.dto.SelfSkillDto;
import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.SelfAssessment;
import com.example.assessmentservice.entity.SelfAssessmentScore;
import com.example.assessmentservice.entity.SelfAssessmentScoreId;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.exception.ConflictException;
import com.example.assessmentservice.exception.ResourceNotFoundException;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SelfAssessmentRepository;
import com.example.assessmentservice.repository.SelfAssessmentScoreRepository;
import com.example.assessmentservice.repository.SkillRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class SelfAssessmentService {

    public static final int COOLDOWN_DAYS = 7;
    private static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter MESSAGE_TIME_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final EvaluationTemplateRepository templateRepository;
    private final SkillRepository skillRepository;
    private final SelfAssessmentRepository selfAssessmentRepository;
    private final SelfAssessmentScoreRepository selfAssessmentScoreRepository;
    private final SkillProfileService skillProfileService;
    private final Clock clock;

    @Autowired
    public SelfAssessmentService(
            EvaluationTemplateRepository templateRepository,
            SkillRepository skillRepository,
            SelfAssessmentRepository selfAssessmentRepository,
            SelfAssessmentScoreRepository selfAssessmentScoreRepository,
            SkillProfileService skillProfileService) {
        this(
                templateRepository,
                skillRepository,
                selfAssessmentRepository,
                selfAssessmentScoreRepository,
                skillProfileService,
                Clock.systemUTC());
    }

    public SelfAssessmentService(
            EvaluationTemplateRepository templateRepository,
            SkillRepository skillRepository,
            SelfAssessmentRepository selfAssessmentRepository,
            SelfAssessmentScoreRepository selfAssessmentScoreRepository,
            SkillProfileService skillProfileService,
            Clock clock) {
        this.templateRepository = templateRepository;
        this.skillRepository = skillRepository;
        this.selfAssessmentRepository = selfAssessmentRepository;
        this.selfAssessmentScoreRepository = selfAssessmentScoreRepository;
        this.skillProfileService = skillProfileService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Transactional
    public SelfAssessmentSubmitResponse submitSelfAssessment(UUID userId, SubmitSelfAssessmentRequest request) {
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

        OffsetDateTime now = OffsetDateTime.now(clock);
        OffsetDateTime cooldownCutoff = now.minusDays(COOLDOWN_DAYS);
        selfAssessmentRepository.findTopByUserIdOrderBySubmittedAtDesc(userId).ifPresent(latest -> {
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
        List<SelfSkillDto> selfSkillDtos = new ArrayList<>(request.scores().size());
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
            selfSkillDtos.add(SelfSkillDto.builder()
                    .skillId(skill.getId())
                    .selfScore(input.score())
                    .build());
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

        // Cập nhật đồng thời skill_evidences (SELF) và skill_scores.self_score để recomputeSkills không làm mất dữ liệu
        skillProfileService.upsertSelfSkills(userId, selfSkillDtos);

        return new SelfAssessmentSubmitResponse(
                assessment.getId(),
                template.getId(),
                template.getName(),
                assessment.getSubmittedAt(),
                assessment.getSubmittedAt().plusDays(COOLDOWN_DAYS),
                scoreResponses);
    }
}
