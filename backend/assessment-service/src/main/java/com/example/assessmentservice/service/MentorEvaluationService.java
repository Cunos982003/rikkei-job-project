package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.client.AuthClient;
import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.client.ProfileServiceClient.CandidateSummary;
import com.example.assessmentservice.dto.AuthUserDto;
import com.example.assessmentservice.dto.EvaluationCriteriaDto;
import com.example.assessmentservice.dto.EvaluationTemplateDto;
import com.example.assessmentservice.dto.MentorEvaluationDto.*;
import com.example.assessmentservice.entity.*;
import com.example.assessmentservice.exception.ConflictException;
import com.example.assessmentservice.exception.ResourceNotFoundException;
import com.example.assessmentservice.metrics.AssessmentMetrics;
import com.example.assessmentservice.repository.*;
import com.example.assessmentservice.security.JwtTokenProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
public class MentorEvaluationService {

    private static final String SOURCE_MENTOR = "MENTOR";

    private final EvaluationTemplateRepository templateRepository;
    private final EvaluationCriteriaRepository criteriaRepository;
    private final EvaluationRepository evaluationRepository;
    private final ProfileServiceClient profileServiceClient;
    private final SkillEvidenceRepository skillEvidenceRepository;
    private final SkillRecomputeService skillRecomputeService;

    @Autowired(required = false)
    private AuthClient authClient;

    @Autowired(required = false)
    private JwtTokenProvider jwtTokenProvider;

    @Autowired(required = false)
    private SkillRepository skillRepository;

    @Autowired(required = false)
    private EvaluationScoreRepository scoreRepository;

    @Autowired(required = false)
    private AssessmentNotificationClient notificationClient;

    @Autowired(required = false)
    private AssessmentMetrics assessmentMetrics;

    public void setAssessmentMetrics(AssessmentMetrics assessmentMetrics) {
        this.assessmentMetrics = assessmentMetrics;
    }

    @Value("${app.internal.service-token:local-internal-token}")
    private String internalServiceToken;

    public MentorEvaluationService(
            EvaluationTemplateRepository templateRepository,
            EvaluationCriteriaRepository criteriaRepository,
            EvaluationRepository evaluationRepository,
            ProfileServiceClient profileServiceClient,
            SkillEvidenceRepository skillEvidenceRepository,
            SkillRecomputeService skillRecomputeService) {
        this.templateRepository = templateRepository;
        this.criteriaRepository = criteriaRepository;
        this.evaluationRepository = evaluationRepository;
        this.profileServiceClient = profileServiceClient;
        this.skillEvidenceRepository = skillEvidenceRepository;
        this.skillRecomputeService = skillRecomputeService;
    }

    @Transactional(readOnly = true)
    public List<EvaluationTemplateDto> getTemplates(String position, String context) {
        String normalizedContext = normalizeOptionalContext(context);
        String normalizedPosition = (position != null && !position.isBlank())
                ? position.trim().toLowerCase(Locale.ROOT)
                : null;

        return templateRepository.findAllActiveWithCriteriaOrderByNameAsc().stream()
                .filter(t -> normalizedContext == null || normalizedContext.equalsIgnoreCase(t.getContext()))
                .filter(t -> normalizedPosition == null
                        || t.getPosition() == null
                        || t.getPosition().toLowerCase(Locale.ROOT).contains(normalizedPosition))
                .map(EvaluationTemplateDto::from)
                .toList();
    }

    @Transactional
    public EvaluationDetailResponse createEvaluation(UUID mentorId, CreateEvaluationRequest request) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String context = normalizeRequiredContext(request.context());

        EvaluationTemplate template = templateRepository.findWithCriteriaById(request.templateId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy mẫu phiếu đánh giá"));

        Optional<Evaluation> existingOpt = Boolean.TRUE.equals(request.allowDuplicate())
                ? Optional.empty()
                : findExistingEvaluationForTarget(mentorId, request, context);
        if (existingOpt.isPresent()) {
            Evaluation existing = existingOpt.get();
            if (Evaluation.STATUS_SUBMITTED.equals(existing.getStatus())) {
                throw new ConflictException("Phiếu đánh giá cho ứng viên này đã được gửi trước đó");
            }
            if (request.periodLabel() != null && !request.periodLabel().isBlank()) {
                existing.setPeriodLabel(request.periodLabel().trim());
            }
            if (request.overallComment() != null) {
                existing.setOverallComment(request.overallComment());
            }
            if (request.scores() != null && !request.scores().isEmpty()) {
                EvaluationTemplate existingTemplate = templateRepository.findWithCriteriaById(existing.getTemplate().getId())
                        .orElse(existing.getTemplate());
                applyScores(existing, existingTemplate, request.scores());
            }
            existing = evaluationRepository.save(existing);
            return toDetailResponse(existing, resolveMentorNames(List.of(mentorId)));
        }

        Evaluation evaluation = Evaluation.builder()
                .template(template)
                .userId(request.userId())
                .mentorId(mentorId)
                .context(context)
                .batchId(request.batchId())
                .periodLabel(request.periodLabel() != null && !request.periodLabel().isBlank()
                        ? request.periodLabel().trim()
                        : null)
                .interviewRoundId(request.interviewRoundId())
                .status(Evaluation.STATUS_DRAFT)
                .overallComment(request.overallComment())
                .build();

        evaluation = evaluationRepository.save(evaluation);

        if (request.scores() != null && !request.scores().isEmpty()) {
            applyScores(evaluation, template, request.scores());
            evaluation = evaluationRepository.save(evaluation);
        }

        return toDetailResponse(evaluation, resolveMentorNames(List.of(mentorId)));
    }

    @Transactional
    public EvaluationDetailResponse updateEvaluation(UUID mentorId, UUID evaluationId, UpdateEvaluationRequest request) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }

        Evaluation evaluation = evaluationRepository.findDetailedById(evaluationId)
                .filter(e -> mentorId.equals(e.getMentorId()))
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu đánh giá"));

        if (Evaluation.STATUS_SUBMITTED.equals(evaluation.getStatus())) {
            throw new ConflictException("Phiếu đánh giá đã gửi (SUBMITTED), không thể chỉnh sửa");
        }

        if (request.templateId() != null
                && (evaluation.getTemplate() == null || !request.templateId().equals(evaluation.getTemplate().getId()))) {
            EvaluationTemplate nextTemplate = templateRepository.findWithCriteriaById(request.templateId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy mẫu phiếu đánh giá"));
            if (Boolean.FALSE.equals(nextTemplate.getActive())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mẫu phiếu đánh giá đã bị vô hiệu hóa");
            }
            evaluation.setTemplate(nextTemplate);
            evaluation.getScores().clear();
            evaluation = evaluationRepository.saveAndFlush(evaluation);
        }

        if (request.periodLabel() != null && !request.periodLabel().isBlank()) {
            evaluation.setPeriodLabel(request.periodLabel().trim());
        }

        if (request.overallComment() != null) {
            evaluation.setOverallComment(request.overallComment());
        }

        if (request.scores() != null) {
            EvaluationTemplate template = templateRepository.findWithCriteriaById(evaluation.getTemplate().getId())
                    .orElse(evaluation.getTemplate());
            applyScores(evaluation, template, request.scores());
        }

        evaluation = evaluationRepository.save(evaluation);
        return toDetailResponse(evaluation, resolveMentorNames(List.of(mentorId)));
    }

    @Transactional
    public EvaluationDetailResponse submitEvaluation(UUID mentorId, UUID evaluationId) {
        if (assessmentMetrics != null) {
            return assessmentMetrics.record(AssessmentMetrics.OperationType.MENTOR_EVALUATION,
                    () -> doSubmitEvaluation(mentorId, evaluationId));
        }
        return doSubmitEvaluation(mentorId, evaluationId);
    }

    private EvaluationDetailResponse doSubmitEvaluation(UUID mentorId, UUID evaluationId) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }

        Evaluation evaluation = evaluationRepository.findDetailedById(evaluationId)
                .filter(e -> mentorId.equals(e.getMentorId()))
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu đánh giá"));

        if (Evaluation.STATUS_SUBMITTED.equals(evaluation.getStatus())) {
            throw new ConflictException("Phiếu đánh giá đã được gửi trước đó");
        }

        EvaluationTemplate template = templateRepository.findWithCriteriaById(evaluation.getTemplate().getId())
                .orElse(evaluation.getTemplate());
        List<EvaluationCriteria> templateCriteria = template.getCriteria();
        if (templateCriteria == null || templateCriteria.isEmpty()) {
            templateCriteria = criteriaRepository.findByTemplateIdOrderByCreatedAtAsc(template.getId());
        }

        if (templateCriteria.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mẫu phiếu chưa có tiêu chí đánh giá nào");
        }

        Map<UUID, EvaluationScore> scoreByCriterionId = evaluation.getScores().stream()
                .filter(s -> s.getCriterion() != null && s.getCriterion().getId() != null)
                .collect(Collectors.toMap(
                        s -> s.getCriterion().getId(),
                        Function.identity(),
                        (a, b) -> a));

        List<String> missingCriteria = new ArrayList<>();
        for (EvaluationCriteria criterion : templateCriteria) {
            EvaluationScore existingScore = scoreByCriterionId.get(criterion.getId());
            if (existingScore == null || existingScore.getScore() == null) {
                String label = criterion.getSkill() != null ? criterion.getSkill().getName() : criterion.getId().toString();
                missingCriteria.add(label);
            } else if (existingScore.getScore() < 0 || existingScore.getScore() > 100) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm mỗi tiêu chí phải nằm trong khoảng 0-100");
            }
        }

        if (!missingCriteria.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Vui lòng chấm điểm đầy đủ các tiêu chí trước khi gửi: " + String.join(", ", missingCriteria));
        }

        OffsetDateTime submittedAt = OffsetDateTime.now();
        evaluation.setStatus(Evaluation.STATUS_SUBMITTED);
        evaluation.setSubmittedAt(submittedAt);
        evaluation = evaluationRepository.save(evaluation);

        final UUID candidateUserId = evaluation.getUserId();
        String sourceRef = evaluation.getId().toString();
        String evidenceTitle = buildEvidenceTitle(template.getName());

        for (EvaluationScore evalScore : evaluation.getScores()) {
            Skill skill = evalScore.getCriterion().getSkill();
            if (skill == null || skill.getId() == null) {
                continue;
            }
            SkillEvidence evidence = skillEvidenceRepository
                    .findByUserIdAndSkillIdAndSourceAndSourceRef(
                            candidateUserId,
                            skill.getId(),
                            SOURCE_MENTOR,
                            sourceRef)
                    .orElseGet(() -> SkillEvidence.builder()
                            .userId(candidateUserId)
                            .skill(skill)
                            .source(SOURCE_MENTOR)
                            .sourceRef(sourceRef)
                            .build());

            evidence.setTitle(evidenceTitle);
            evidence.setScore(evalScore.getScore());
            evidence.setRecordedAt(submittedAt);
            evidence.setVerified(true);
            skillEvidenceRepository.save(evidence);
        }

        skillRecomputeService.recomputeSkills(evaluation.getUserId(), List.of());

        Map<UUID, String> mentorNames = resolveMentorNames(List.of(mentorId));
        if (notificationClient != null) {
            try {
                notificationClient.sendMentorEvaluationSubmitted(
                        evaluation.getUserId(),
                        evaluation.getId(),
                        mentorNames.getOrDefault(mentorId, "Mentor"),
                        template.getName(),
                        evaluation.getPeriodLabel(),
                        computeWeightedAverageScore(evaluation),
                        evaluation.getContext());
            } catch (Exception ex) {
                log.warn("Failed to notify candidate {} for submitted evaluation {}: {}",
                        evaluation.getUserId(), evaluation.getId(), ex.getMessage());
            }
        }

        return toDetailResponse(evaluation, mentorNames);
    }

    @Transactional
    public EvaluationTemplateDto createTemplate(UUID mentorId, CreateTemplateRequest request) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String cleanName = request.name() != null ? request.name().trim() : "";
        if (cleanName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên mẫu phiếu là bắt buộc");
        }
        if (cleanName.length() > 200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tên mẫu phiếu không được vượt quá 200 ký tự");
        }
        String context = (request.context() == null || request.context().isBlank())
                ? Evaluation.CONTEXT_INTERNSHIP
                : normalizeRequiredContext(request.context());

        OffsetDateTime now = OffsetDateTime.now();
        EvaluationTemplate template = EvaluationTemplate.builder()
                .name(cleanName)
                .description(request.description() != null && !request.description().isBlank()
                        ? request.description().trim()
                        : null)
                .position(request.position() != null && !request.position().isBlank()
                        ? request.position().trim()
                        : null)
                .context(context)
                .active(true)
                .createdAt(now)
                .updatedAt(now)
                .createdBy(mentorId)
                .build();

        EvaluationTemplate saved = templateRepository.save(template);
        return EvaluationTemplateDto.from(saved);
    }

    @Transactional
    public EvaluationCriteriaDto addCriterionToTemplate(
            UUID mentorId,
            UUID templateId,
            AddCriterionRequest request) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        EvaluationTemplate template = templateRepository.findWithCriteriaById(templateId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy mẫu phiếu đánh giá"));

        if (skillRepository == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Skill repository chưa sẵn sàng");
        }

        Skill skill = resolveOrCreateSkill(request);
        if (criteriaRepository.existsByTemplateIdAndSkillId(templateId, skill.getId())) {
            throw new ConflictException("Kỹ năng \"" + skill.getName() + "\" đã có trong mẫu phiếu này");
        }

        BigDecimal weight = request.weight() != null ? request.weight() : BigDecimal.valueOf(20);
        if (weight.compareTo(BigDecimal.ZERO) <= 0 || weight.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trọng số tiêu chí phải lớn hơn 0 và tối đa 100");
        }
        short minScore = request.minScore() != null ? request.minScore() : 0;
        if (minScore < 0 || minScore > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm tối thiểu phải từ 0 đến 100");
        }

        EvaluationCriteria criteria = EvaluationCriteria.builder()
                .template(template)
                .skill(skill)
                .category(request.category() != null && !request.category().isBlank()
                        ? request.category().trim()
                        : inferCategoryFromGroup(skill.getGroup()))
                .description(request.description() != null && !request.description().isBlank()
                        ? request.description().trim()
                        : null)
                .weight(weight)
                .minScore(minScore)
                .required(request.required() != null ? request.required() : true)
                .createdAt(OffsetDateTime.now())
                .build();

        EvaluationCriteria saved = criteriaRepository.save(criteria);
        template.setUpdatedAt(OffsetDateTime.now());
        templateRepository.save(template);
        return EvaluationCriteriaDto.from(saved);
    }

    @Transactional
    public void deleteCriterionFromTemplate(UUID mentorId, UUID templateId, UUID criterionId) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        EvaluationCriteria criteria = criteriaRepository.findById(criterionId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tiêu chí đánh giá"));
        if (criteria.getTemplate() == null || !templateId.equals(criteria.getTemplate().getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tiêu chí không thuộc mẫu phiếu này");
        }
        if (scoreRepository != null && scoreRepository.existsByCriterionId(criterionId)) {
            throw new ConflictException("Tiêu chí đã được chấm điểm trong phiếu đánh giá nên không thể xóa");
        }
        criteriaRepository.delete(criteria);
    }

    private Skill resolveOrCreateSkill(AddCriterionRequest request) {
        if (request.skillId() != null) {
            Skill skill = skillRepository.findById(request.skillId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy kỹ năng"));
            if (Boolean.FALSE.equals(skill.getActive())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kỹ năng này đã bị vô hiệu hóa");
            }
            return skill;
        }
        String rawName = request.skillName() != null ? request.skillName().trim() : "";
        if (rawName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn kỹ năng hoặc nhập tên tiêu chí");
        }
        if (rawName.length() > 100) {
            rawName = rawName.substring(0, 100).trim();
        }
        final String targetName = rawName;
        Optional<Skill> existingByName = skillRepository.findByActiveTrue().stream()
                .filter(s -> s.getName() != null && s.getName().trim().equalsIgnoreCase(targetName))
                .findFirst();
        if (existingByName.isPresent()) {
            return existingByName.get();
        }

        String code = generateUniqueSkillCode(targetName);
        String group = inferSkillGroup(request.category());
        return skillRepository.save(Skill.builder()
                .code(code)
                .name(targetName)
                .group(group)
                .active(true)
                .build());
    }

    private String generateUniqueSkillCode(String skillName) {
        String ascii = Normalizer.normalize(skillName, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        if (ascii.isBlank()) {
            ascii = "CRITERION";
        }
        String prefix = "CUSTOM_" + (ascii.length() > 30 ? ascii.substring(0, 30) : ascii);
        String candidate = prefix;
        if (!skillRepository.existsByCode(candidate)) {
            return candidate;
        }
        String suffix = "_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        int maxBase = Math.max(1, 50 - suffix.length());
        return (prefix.length() > maxBase ? prefix.substring(0, maxBase) : prefix) + suffix;
    }

    private static String inferSkillGroup(String category) {
        if (category == null || category.isBlank()) {
            return "MENTOR";
        }
        String lower = category.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("mềm") || lower.contains("soft")) return "SOFT";
        if (lower.contains("thái độ") || lower.contains("attitude")) return "ATTITUDE";
        if (lower.contains("thực hành") || lower.contains("practice")) return "PRACTICAL";
        if (lower.contains("chuyên môn") || lower.contains("kiến thức")) return "TECHNICAL";
        return "MENTOR";
    }

    private static String inferCategoryFromGroup(String group) {
        if (group == null || group.isBlank()) return "Kỹ năng mềm";
        String upper = group.trim().toUpperCase(Locale.ROOT);
        if ("SOFT".equals(upper)) return "Kỹ năng mềm";
        if ("ATTITUDE".equals(upper)) return "Thái độ làm việc";
        if ("PRACTICAL".equals(upper)) return "Kỹ năng thực hành";
        return "Kiến thức chuyên môn";
    }

    @Transactional(readOnly = true)
    public EvaluationDetailResponse getEvaluationById(UUID mentorId, UUID evaluationId) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        Evaluation evaluation = evaluationRepository.findDetailedById(evaluationId)
                .filter(e -> mentorId.equals(e.getMentorId()))
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu đánh giá"));
        return toDetailResponse(evaluation, resolveMentorNames(List.of(mentorId)));
    }

    @Transactional(readOnly = true)
    public List<EvaluationDetailResponse> getMentorStudentEvaluations(UUID mentorId, UUID candidateUserId) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        if (candidateUserId == null) {
            return List.of();
        }
        List<Evaluation> evaluations = evaluationRepository.findDetailedByMentorId(mentorId).stream()
                .filter(e -> candidateUserId.equals(e.getUserId()))
                .toList();
        if (evaluations.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> mentorNames = resolveMentorNames(List.of(mentorId));
        return evaluations.stream()
                .map(ev -> toDetailResponse(ev, mentorNames))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<EvaluationDetailResponse> getProfileEvaluations(
            UUID targetUserId,
            UUID requesterId,
            String requesterRole) {
        if (requesterId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        verifyEvaluationReadAccess(targetUserId, requesterId, requesterRole);

        List<Evaluation> submittedEvaluations = evaluationRepository.findDetailedByUserIdAndStatus(
                targetUserId, Evaluation.STATUS_SUBMITTED);
        if (submittedEvaluations.isEmpty()) {
            return List.of();
        }

        List<UUID> mentorIds = submittedEvaluations.stream()
                .map(Evaluation::getMentorId)
                .distinct()
                .toList();
        Map<UUID, String> mentorNames = resolveMentorNames(mentorIds);

        return submittedEvaluations.stream()
                .map(ev -> toDetailResponse(ev, mentorNames))
                .toList();
    }

    private Optional<Evaluation> findExistingEvaluationForTarget(
            UUID mentorId, CreateEvaluationRequest request, String context) {
        if (Evaluation.CONTEXT_INTERVIEW.equals(context) && request.interviewRoundId() != null) {
            return evaluationRepository.findFirstByMentorIdAndInterviewRoundIdOrderByUpdatedAtDesc(
                    mentorId, request.interviewRoundId());
        }
        if (Evaluation.CONTEXT_INTERNSHIP.equals(context) && request.batchId() != null && !request.batchId().isBlank()) {
            return evaluationRepository.findFirstByMentorIdAndUserIdAndContextAndBatchIdOrderByUpdatedAtDesc(
                    mentorId, request.userId(), context, request.batchId().trim());
        }
        return Optional.empty();
    }

    private void verifyEvaluationReadAccess(UUID targetUserId, UUID requesterId, String requesterRole) {
        if (targetUserId.equals(requesterId)) {
            return;
        }
        String normalizedRole = normalizeRole(requesterRole);
        if ("ADMIN".equals(normalizedRole) || "STAFF".equals(normalizedRole) || "MENTOR".equals(normalizedRole)) {
            return;
        }
        if ("HR".equals(normalizedRole)) {
            CandidateSummary profile = profileServiceClient.getCandidateSummary(targetUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hồ sơ ứng viên"));
            if ("PUBLIC".equalsIgnoreCase(profile.visibility())) {
                return;
            }
            throw new AccessDeniedException("Hồ sơ ứng viên chưa ở trạng thái PUBLIC");
        }
        throw new AccessDeniedException("Bạn không có quyền xem đánh giá của ứng viên này");
    }

    private void applyScores(Evaluation evaluation, EvaluationTemplate template, List<ScoreInput> inputs) {
        List<EvaluationCriteria> templateCriteria = template.getCriteria();
        if (templateCriteria == null || templateCriteria.isEmpty()) {
            templateCriteria = criteriaRepository.findByTemplateIdOrderByCreatedAtAsc(template.getId());
        }
        Map<UUID, EvaluationCriteria> criteriaMap = templateCriteria.stream()
                .collect(Collectors.toMap(EvaluationCriteria::getId, Function.identity()));

        Map<UUID, EvaluationScore> existingMap = evaluation.getScores().stream()
                .filter(s -> s.getCriterion() != null && s.getCriterion().getId() != null)
                .collect(Collectors.toMap(s -> s.getCriterion().getId(), Function.identity(), (a, b) -> a));

        for (ScoreInput input : inputs) {
            EvaluationCriteria criterion = criteriaMap.get(input.criterionId());
            if (criterion == null) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Tiêu chí không thuộc mẫu phiếu đã chọn: " + input.criterionId());
            }
            if (input.score() == null || input.score() < 0 || input.score() > 100) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm mỗi tiêu chí phải nằm trong khoảng 0-100");
            }

            EvaluationScore scoreEntity = existingMap.get(criterion.getId());
            if (scoreEntity == null) {
                scoreEntity = EvaluationScore.builder()
                        .id(new EvaluationScoreId(evaluation.getId(), criterion.getId()))
                        .evaluation(evaluation)
                        .criterion(criterion)
                        .score(input.score())
                        .comment(input.comment())
                        .build();
                evaluation.getScores().add(scoreEntity);
                existingMap.put(criterion.getId(), scoreEntity);
            } else {
                scoreEntity.setScore(input.score());
                scoreEntity.setComment(input.comment());
            }
        }
    }

    private EvaluationDetailResponse toDetailResponse(Evaluation evaluation, Map<UUID, String> mentorNames) {
        EvaluationTemplate template = evaluation.getTemplate();
        List<EvaluationScoreResponse> scoreResponses = evaluation.getScores().stream()
                .sorted(Comparator.comparing(
                        s -> s.getCriterion() != null ? s.getCriterion().getCreatedAt() : null,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(s -> {
                    EvaluationCriteria c = s.getCriterion();
                    Skill skill = c != null ? c.getSkill() : null;
                    return new EvaluationScoreResponse(
                            c != null ? c.getId() : null,
                            skill != null ? skill.getId() : null,
                            skill != null ? skill.getCode() : null,
                            skill != null ? skill.getName() : null,
                            c != null ? c.getCategory() : null,
                            c != null ? c.getDescription() : null,
                            c != null ? c.getWeight() : null,
                            s.getScore(),
                            s.getComment()
                    );
                })
                .toList();

        return new EvaluationDetailResponse(
                evaluation.getId(),
                template != null ? template.getId() : null,
                template != null ? template.getName() : null,
                evaluation.getUserId(),
                evaluation.getMentorId(),
                mentorNames.getOrDefault(evaluation.getMentorId(), "Mentor"),
                evaluation.getContext(),
                evaluation.getBatchId(),
                evaluation.getInterviewRoundId(),
                evaluation.getStatus(),
                evaluation.getOverallComment(),
                evaluation.getSubmittedAt(),
                evaluation.getCreatedAt(),
                scoreResponses,
                evaluation.getPeriodLabel(),
                computeWeightedAverageScore(evaluation)
        );
    }

    public static Double computeWeightedAverageScore(Evaluation evaluation) {
        if (evaluation == null || evaluation.getScores() == null || evaluation.getScores().isEmpty()) {
            return null;
        }
        double weightedSum = 0.0;
        double weightTotal = 0.0;
        double simpleSum = 0.0;
        int count = 0;
        for (EvaluationScore s : evaluation.getScores()) {
            if (s == null || s.getScore() == null) {
                continue;
            }
            double score = s.getScore();
            double w = (s.getCriterion() != null && s.getCriterion().getWeight() != null)
                    ? s.getCriterion().getWeight().doubleValue()
                    : 0.0;
            if (w > 0) {
                weightedSum += score * w;
                weightTotal += w;
            }
            simpleSum += score;
            count++;
        }
        if (count == 0) {
            return null;
        }
        double raw = weightTotal > 0 ? (weightedSum / weightTotal) : (simpleSum / count);
        return Math.round(raw * 100.0) / 100.0;
    }

    private Map<UUID, String> resolveMentorNames(Collection<UUID> mentorIds) {
        Map<UUID, String> result = new HashMap<>();
        if (mentorIds == null || mentorIds.isEmpty()) {
            return result;
        }
        String currentJwtName = null;
        UUID currentJwtUserId = null;
        if (jwtTokenProvider != null) {
            try {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.getCredentials() instanceof String token && StringUtils.hasText(token)) {
                    String uid = jwtTokenProvider.getUserId(token);
                    if (StringUtils.hasText(uid)) {
                        currentJwtUserId = UUID.fromString(uid.trim());
                    }
                    String fullName = jwtTokenProvider.getFullName(token);
                    String email = jwtTokenProvider.getEmail(token);
                    currentJwtName = StringUtils.hasText(fullName) ? fullName.trim() : (StringUtils.hasText(email) ? email.trim() : null);
                }
            } catch (Exception ignored) {}
        }
        String token = internalServiceToken != null ? internalServiceToken.trim() : "";
        for (UUID mentorId : mentorIds) {
            if (mentorId == null || result.containsKey(mentorId)) continue;
            if (mentorId.equals(currentJwtUserId) && StringUtils.hasText(currentJwtName)) {
                result.put(mentorId, currentJwtName);
                continue;
            }
            if (authClient == null) continue;
            try {
                AuthUserDto userDto = authClient.getUserById(mentorId, token);
                if (userDto != null && userDto.fullName() != null && !userDto.fullName().isBlank()) {
                    result.put(mentorId, userDto.fullName());
                } else if (userDto != null && userDto.email() != null && !userDto.email().isBlank()) {
                    result.put(mentorId, userDto.email());
                }
            } catch (Exception ex) {
                log.debug("Could not resolve mentor name for {}: {}", mentorId, ex.getMessage());
            }
        }
        return result;
    }

    private String normalizeOptionalContext(String context) {
        if (context == null || context.isBlank()) return null;
        return normalizeRequiredContext(context);
    }

    private String normalizeRequiredContext(String context) {
        if (context == null || context.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "context là bắt buộc (INTERNSHIP hoặc INTERVIEW)");
        }
        String upper = context.trim().toUpperCase(Locale.ROOT);
        if (!Evaluation.CONTEXT_INTERNSHIP.equals(upper) && !Evaluation.CONTEXT_INTERVIEW.equals(upper)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "context không hợp lệ, chỉ chấp nhận INTERNSHIP hoặc INTERVIEW");
        }
        return upper;
    }

    private static String normalizeRole(String role) {
        if (role == null) return "";
        return role.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
    }

    private static String buildEvidenceTitle(String templateName) {
        String base = "Đánh giá Mentor: " + (templateName != null ? templateName : "Khung năng lực");
        return base.length() > 200 ? base.substring(0, 200) : base;
    }
}
