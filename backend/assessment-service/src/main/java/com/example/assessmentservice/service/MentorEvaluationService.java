package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.client.AuthClient;
import com.example.assessmentservice.client.JobInternalClient;
import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.client.ProfileServiceClient.CandidateSummary;
import com.example.assessmentservice.dto.AuthUserDto;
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
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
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
    private AssessmentNotificationClient notificationClient;

    @Autowired(required = false)
    private AssessmentMetrics assessmentMetrics;

    @Autowired(required = false)
    private EvaluationJdSkillScoreRepository jdSkillScoreRepository;

    @Autowired(required = false)
    private JobInternalClient jobInternalClient;

    @Autowired(required = false)
    private CanonicalSkillResolver canonicalSkillResolver;

    @Autowired(required = false)
    private SkillRepository skillRepository;

    @Autowired(required = false)
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    @Lazy
    private MentorJdEvaluationService mentorJdEvaluationService;

    public void setMentorJdEvaluationService(MentorJdEvaluationService mentorJdEvaluationService) {
        this.mentorJdEvaluationService = mentorJdEvaluationService;
    }

    public void setJdSkillScoreRepository(EvaluationJdSkillScoreRepository jdSkillScoreRepository) {
        this.jdSkillScoreRepository = jdSkillScoreRepository;
    }

    public void setJobInternalClient(JobInternalClient jobInternalClient) {
        this.jobInternalClient = jobInternalClient;
    }

    public void setCanonicalSkillResolver(CanonicalSkillResolver canonicalSkillResolver) {
        this.canonicalSkillResolver = canonicalSkillResolver;
    }

    public void setSkillRepository(SkillRepository skillRepository) {
        this.skillRepository = skillRepository;
    }

    public void setAssessmentMetrics(AssessmentMetrics assessmentMetrics) {
        this.assessmentMetrics = assessmentMetrics;
    }

    @Value("${app.internal.service-token:${INTERNAL_SERVICE_TOKEN:}}")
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
        return getTemplates(position, context, null, true);
    }

    @Transactional(readOnly = true)
    public List<EvaluationTemplateDto> getTemplates(String position, String context, String batchId, boolean includeGlobal) {
        String normalizedContext = normalizeOptionalContext(context);
        String normalizedPosition = (position != null && !position.isBlank())
                ? position.trim().toLowerCase(Locale.ROOT)
                : null;
        String normalizedBatchId = (batchId != null && !batchId.isBlank())
                ? batchId.trim()
                : null;

        return templateRepository.findAllActiveWithCriteriaOrderByNameAsc().stream()
                .filter(t -> t.getCriteria() != null && !t.getCriteria().isEmpty())
                .filter(t -> normalizedContext == null || normalizedContext.equalsIgnoreCase(t.getContext()))
                .filter(t -> normalizedPosition == null
                        || t.getPosition() == null
                        || t.getPosition().toLowerCase(Locale.ROOT).contains(normalizedPosition))
                .filter(t -> {
                    if (normalizedBatchId == null) return true;
                    boolean matchesBatch = t.getBatchId() != null && normalizedBatchId.equalsIgnoreCase(t.getBatchId().trim());
                    boolean isGlobal = t.getBatchId() == null || t.getBatchId().isBlank();
                    return matchesBatch || (includeGlobal && isGlobal);
                })
                .sorted(Comparator
                        .comparing((EvaluationTemplate t) -> {
                            if (normalizedBatchId == null) return 0;
                            boolean matchesBatch = t.getBatchId() != null && normalizedBatchId.equalsIgnoreCase(t.getBatchId().trim());
                            return matchesBatch ? 0 : 1;
                        })
                        .thenComparing(t -> t.getName() != null ? t.getName() : "", String.CASE_INSENSITIVE_ORDER))
                .map(EvaluationTemplateDto::from)
                .toList();
    }

    @Transactional
    public EvaluationDetailResponse createEvaluation(UUID mentorId, CreateEvaluationRequest request) {
        return createEvaluation(mentorId, null, null, request);
    }

    @Transactional
    public EvaluationDetailResponse createEvaluation(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            CreateEvaluationRequest request) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        String context = normalizeRequiredContext(request.context());
        String mode = normalizeEvaluationMode(request.evaluationMode(), request.jobId());

        if (Evaluation.MODE_JD_SKILL.equals(mode)) {
            return createJdSkillEvaluation(mentorId, mentorEmailHint, requesterRole, request, context);
        }

        enforceTemplateAssignmentFailClosed(mentorId, mentorEmailHint, requesterRole, request.userId(), context, request.interviewRoundId());

        if (request.templateId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "templateId không được để trống");
        }

        EvaluationTemplate template = templateRepository.findWithCriteriaById(request.templateId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy mẫu phiếu đánh giá"));
        if (Boolean.FALSE.equals(template.getActive())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mẫu phiếu đánh giá đã bị vô hiệu hóa");
        }
        if (template.getCriteria() == null || template.getCriteria().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mẫu phiếu đánh giá chưa có tiêu chí nào, chưa thể sử dụng");
        }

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
                .evaluationMode(Evaluation.MODE_TEMPLATE)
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

    private EvaluationDetailResponse createJdSkillEvaluation(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            CreateEvaluationRequest request,
            String context) {
        if (request.jobId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn JD tham gia của ứng viên để đánh giá");
        }
        JobInternalClient.JobSkillsDetailRow jobDetail = jobInternalClient != null
                ? jobInternalClient.getJobSkillsDetail(request.jobId()).orElse(null)
                : null;

        String normRole = normalizeRole(requesterRole);
        if (!"ADMIN".equals(normRole) && !"STAFF".equals(normRole)) {
            if (mentorJdEvaluationService == null) {
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Không thể xác thực quyền phân công Mentor lúc này");
            }
            mentorJdEvaluationService.enforceMentorCanEvaluateCandidateJob(
                    mentorId, mentorEmailHint, normRole, request.userId(), request.jobId(), jobDetail);
        }

        String resolvedBatchId = StringUtils.hasText(request.batchId())
                ? request.batchId().trim()
                : (jobDetail != null && StringUtils.hasText(jobDetail.iocBatchId()) ? jobDetail.iocBatchId() : null);

        Optional<Evaluation> existingOpt = Boolean.TRUE.equals(request.allowDuplicate())
                ? Optional.empty()
                : (StringUtils.hasText(resolvedBatchId)
                        ? evaluationRepository.findFirstByMentorIdAndUserIdAndJobIdAndBatchIdOrderByUpdatedAtDesc(
                                mentorId, request.userId(), request.jobId(), resolvedBatchId)
                        : evaluationRepository.findFirstByMentorIdAndUserIdAndJobIdOrderByUpdatedAtDesc(
                                mentorId, request.userId(), request.jobId()));

        if (existingOpt.isPresent()) {
            Evaluation existing = existingOpt.get();
            if (Evaluation.STATUS_SUBMITTED.equals(existing.getStatus())) {
                throw new ConflictException("Phiếu đánh giá cho JD này đã được gửi trước đó (chọn tạo kỳ đánh giá bổ sung nếu muốn chấm kỳ mới)");
            }
            if (StringUtils.hasText(request.periodLabel())) {
                existing.setPeriodLabel(request.periodLabel().trim());
            }
            if (request.overallComment() != null) {
                existing.setOverallComment(request.overallComment());
            }
            existing = evaluationRepository.save(existing);
            if (request.jdSkillScores() != null && !request.jdSkillScores().isEmpty()) {
                applyJdSkillScores(existing, jobDetail, request.jdSkillScores());
            }
            return toDetailResponse(existing, resolveMentorNames(List.of(mentorId)));
        }

        Evaluation evaluation = Evaluation.builder()
                .evaluationMode(Evaluation.MODE_JD_SKILL)
                .template(null)
                .userId(request.userId())
                .mentorId(mentorId)
                .context(context)
                .batchId(resolvedBatchId)
                .jobId(request.jobId())
                .jobTitleSnapshot(jobDetail != null ? jobDetail.title() : "Tin tuyển dụng IOC")
                .companyNameSnapshot(jobDetail != null ? jobDetail.companyName() : null)
                .jobVisibilitySnapshot(jobDetail != null ? jobDetail.visibility() : null)
                .periodLabel(StringUtils.hasText(request.periodLabel()) ? request.periodLabel().trim() : null)
                .status(Evaluation.STATUS_DRAFT)
                .overallComment(request.overallComment())
                .build();

        evaluation = evaluationRepository.save(evaluation);
        if (request.jdSkillScores() != null && !request.jdSkillScores().isEmpty()) {
            applyJdSkillScores(evaluation, jobDetail, request.jdSkillScores());
        }
        return toDetailResponse(evaluation, resolveMentorNames(List.of(mentorId)));
    }

    @Transactional
    public EvaluationDetailResponse updateEvaluation(UUID mentorId, UUID evaluationId, UpdateEvaluationRequest request) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }

        evaluationRepository.findByIdForUpdate(evaluationId)
                .filter(e -> mentorId.equals(e.getMentorId()))
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu đánh giá"));

        Evaluation evaluation = evaluationRepository.findDetailedById(evaluationId)
                .filter(e -> mentorId.equals(e.getMentorId()))
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu đánh giá"));

        if (Evaluation.STATUS_SUBMITTED.equals(evaluation.getStatus())) {
            throw new ConflictException("Phiếu đánh giá đã gửi (SUBMITTED), không thể chỉnh sửa");
        }

        if (Evaluation.MODE_JD_SKILL.equalsIgnoreCase(evaluation.getEvaluationMode())) {
            if (request.periodLabel() != null && !request.periodLabel().isBlank()) {
                evaluation.setPeriodLabel(request.periodLabel().trim());
            }
            if (request.overallComment() != null) {
                evaluation.setOverallComment(request.overallComment());
            }
            evaluation = evaluationRepository.save(evaluation);
            if (request.jdSkillScores() != null) {
                JobInternalClient.JobSkillsDetailRow jobDetail = (jobInternalClient != null && evaluation.getJobId() != null)
                        ? jobInternalClient.getJobSkillsDetail(evaluation.getJobId()).orElse(null)
                        : null;
                applyJdSkillScores(evaluation, jobDetail, request.jdSkillScores());
            }
            return toDetailResponse(evaluation, resolveMentorNames(List.of(mentorId)));
        }

        if (request.templateId() != null
                && (evaluation.getTemplate() == null || !request.templateId().equals(evaluation.getTemplate().getId()))) {
            EvaluationTemplate nextTemplate = templateRepository.findWithCriteriaById(request.templateId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy mẫu phiếu đánh giá"));
            if (Boolean.FALSE.equals(nextTemplate.getActive())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mẫu phiếu đánh giá đã bị vô hiệu hóa");
            }
            if (nextTemplate.getCriteria() == null || nextTemplate.getCriteria().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mẫu phiếu đánh giá chưa có tiêu chí nào, chưa thể sử dụng");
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

    public EvaluationDetailResponse submitEvaluation(UUID mentorId, UUID evaluationId) {
        return submitEvaluation(mentorId, null, null, evaluationId);
    }

    public EvaluationDetailResponse submitEvaluation(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            UUID evaluationId) {
        if (assessmentMetrics != null) {
            return assessmentMetrics.record(AssessmentMetrics.OperationType.MENTOR_EVALUATION,
                    () -> doSubmitEvaluation(mentorId, mentorEmailHint, requesterRole, evaluationId));
        }
        return doSubmitEvaluation(mentorId, mentorEmailHint, requesterRole, evaluationId);
    }

    private EvaluationDetailResponse doSubmitEvaluation(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            UUID evaluationId) {
        if (mentorId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }

        record SubmitSnapshot(String evaluationMode, UUID userId, String context, UUID jobId, UUID interviewRoundId) {}
        SubmitSnapshot snapshot = runInReadOnlyTx(() -> {
            Evaluation existing = evaluationRepository.findDetailedById(evaluationId)
                    .filter(e -> mentorId.equals(e.getMentorId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu đánh giá"));
            return new SubmitSnapshot(
                    existing.getEvaluationMode(),
                    existing.getUserId(),
                    existing.getContext(),
                    existing.getJobId(),
                    existing.getInterviewRoundId());
        });

        // M2-10: Gọi HTTP kiểm tra phân công, JD và tên Mentor ngoài DB transaction
        String normRole = normalizeRole(requesterRole);
        if ("MENTOR".equals(normRole)) {
            if (Evaluation.MODE_JD_SKILL.equalsIgnoreCase(snapshot.evaluationMode())) {
                enforceJdSkillAssignmentFailClosed(
                        mentorId, mentorEmailHint, normRole, snapshot.userId(), snapshot.jobId());
            } else {
                enforceTemplateAssignmentFailClosed(
                        mentorId, mentorEmailHint, normRole, snapshot.userId(),
                        snapshot.context(), snapshot.interviewRoundId());
            }
        }

        JobInternalClient.JobSkillsDetailRow prefetchedJobDetail =
                (Evaluation.MODE_JD_SKILL.equalsIgnoreCase(snapshot.evaluationMode())
                        && jobInternalClient != null
                        && snapshot.jobId() != null)
                        ? jobInternalClient.getJobSkillsDetail(snapshot.jobId()).orElse(null)
                        : null;
        Map<UUID, String> mentorNames = resolveMentorNames(List.of(mentorId));

        record PendingSubmitNoti(UUID userId, UUID evalId, String mentorDisplay, String title, String periodLabel, Double avgScore, String context) {}
        record SubmitWriteResult(EvaluationDetailResponse response, PendingSubmitNoti notification) {}

        SubmitWriteResult writeResult = runInWriteTx(() -> {
            evaluationRepository.findByIdForUpdate(evaluationId)
                    .filter(e -> mentorId.equals(e.getMentorId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu đánh giá"));

            Evaluation evaluation = evaluationRepository.findDetailedById(evaluationId)
                    .filter(e -> mentorId.equals(e.getMentorId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy phiếu đánh giá"));

            if (Evaluation.STATUS_SUBMITTED.equals(evaluation.getStatus())) {
                throw new ConflictException("Phiếu đánh giá đã được gửi trước đó");
            }

            if (Evaluation.MODE_JD_SKILL.equalsIgnoreCase(evaluation.getEvaluationMode())) {
                EvaluationDetailResponse jdResp = submitJdSkillEvaluationInTx(evaluation, prefetchedJobDetail, mentorNames);
                String labelTitle = StringUtils.hasText(evaluation.getJobTitleSnapshot())
                        ? evaluation.getJobTitleSnapshot()
                        : "JD thực tập IOC";
                PendingSubmitNoti noti = new PendingSubmitNoti(
                        evaluation.getUserId(),
                        evaluation.getId(),
                        mentorNames.getOrDefault(mentorId, "Mentor"),
                        labelTitle,
                        evaluation.getPeriodLabel(),
                        jdResp.averageScore(),
                        evaluation.getContext());
                return new SubmitWriteResult(jdResp, noti);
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

            PendingSubmitNoti noti = new PendingSubmitNoti(
                    evaluation.getUserId(),
                    evaluation.getId(),
                    mentorNames.getOrDefault(mentorId, "Mentor"),
                    template.getName(),
                    evaluation.getPeriodLabel(),
                    computeWeightedAverageScore(evaluation),
                    evaluation.getContext());
            return new SubmitWriteResult(toDetailResponse(evaluation, mentorNames), noti);
        });

        if (notificationClient != null && writeResult.notification() != null) {
            PendingSubmitNoti n = writeResult.notification();
            try {
                notificationClient.sendMentorEvaluationSubmitted(
                        n.userId(), n.evalId(), n.mentorDisplay(), n.title(), n.periodLabel(), n.avgScore(), n.context());
            } catch (Exception ex) {
                log.warn("Failed to notify candidate {} for submitted evaluation {}: {}",
                        n.userId(), n.evalId(), ex.getMessage());
            }
        }

        return writeResult.response();
    }

    private <T> T runInReadOnlyTx(java.util.function.Supplier<T> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.setReadOnly(true);
        return tx.execute(status -> supplier.get());
    }

    private <T> T runInWriteTx(java.util.function.Supplier<T> supplier) {
        if (transactionManager == null) {
            return supplier.get();
        }
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        return tx.execute(status -> supplier.get());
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
        return getProfileEvaluations(targetUserId, requesterId, requesterRole, null);
    }

    @Transactional(readOnly = true)
    public List<EvaluationDetailResponse> getProfileEvaluations(
            UUID targetUserId,
            UUID requesterId,
            String requesterRole,
            String requesterEmailHint) {
        if (requesterId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập");
        }
        verifyEvaluationReadAccess(targetUserId, requesterId, requesterRole, requesterEmailHint);

        List<Evaluation> submittedEvaluations = evaluationRepository.findDetailedByUserIdAndStatus(
                targetUserId, Evaluation.STATUS_SUBMITTED);
        String normalizedRole = normalizeRole(requesterRole);
        if ("MENTOR".equals(normalizedRole) && !targetUserId.equals(requesterId)) {
            submittedEvaluations = submittedEvaluations.stream()
                    .filter(ev -> requesterId.equals(ev.getMentorId())
                            || !Evaluation.CONTEXT_INTERVIEW.equalsIgnoreCase(ev.getContext()))
                    .toList();
        }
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

    private void enforceTemplateAssignmentFailClosed(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            UUID candidateUserId,
            String context,
            UUID interviewRoundId) {
        String normRole = normalizeRole(requesterRole);
        if ("ADMIN".equals(normRole) || "STAFF".equals(normRole)) {
            return;
        }
        if (mentorJdEvaluationService == null) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không thể xác thực quyền phân công Mentor lúc này");
        }
        mentorJdEvaluationService.enforceMentorCanEvaluateTemplate(
                mentorId, mentorEmailHint, normRole, candidateUserId, context, interviewRoundId);
    }

    private void enforceJdSkillAssignmentFailClosed(
            UUID mentorId,
            String mentorEmailHint,
            String requesterRole,
            UUID candidateUserId,
            UUID jobId) {
        String normRole = normalizeRole(requesterRole);
        if ("ADMIN".equals(normRole) || "STAFF".equals(normRole)) {
            return;
        }
        if (mentorJdEvaluationService == null) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Không thể xác thực quyền phân công Mentor lúc này");
        }
        mentorJdEvaluationService.enforceMentorCanEvaluateCandidateJob(
                mentorId, mentorEmailHint, normRole, candidateUserId, jobId, null);
    }

    private void verifyEvaluationReadAccess(
            UUID targetUserId,
            UUID requesterId,
            String requesterRole,
            String requesterEmailHint) {
        if (targetUserId.equals(requesterId)) {
            return;
        }
        String normalizedRole = normalizeRole(requesterRole);
        if ("ADMIN".equals(normalizedRole) || "STAFF".equals(normalizedRole)) {
            return;
        }
        if ("MENTOR".equals(normalizedRole)) {
            if (mentorJdEvaluationService == null) {
                throw new AccessDeniedException("Không thể xác thực quyền phân công Mentor lúc này");
            }
            if (mentorJdEvaluationService.canMentorReadCandidateEvaluations(
                    requesterId, requesterEmailHint, targetUserId)) {
                return;
            }
            throw new AccessDeniedException("Bạn không được phân công xem đánh giá của ứng viên này");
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

        List<JdSkillScoreResponse> jdSkillResponses = Collections.emptyList();
        List<EvaluationJdSkillScore> jdScoreEntities = Collections.emptyList();
        if (jdSkillScoreRepository != null && evaluation.getId() != null
                && Evaluation.MODE_JD_SKILL.equalsIgnoreCase(evaluation.getEvaluationMode())) {
            jdScoreEntities = jdSkillScoreRepository.findDetailedByEvaluationId(evaluation.getId());
            jdSkillResponses = jdScoreEntities.stream()
                    .map(js -> new JdSkillScoreResponse(
                            js.getId(),
                            js.getJobSkillRef(),
                            js.getSkill() != null ? js.getSkill().getId() : null,
                            js.getSkillCode(),
                            js.getSkillName(),
                            Boolean.TRUE.equals(js.getRequired()),
                            js.getMinScore(),
                            js.getWeight(),
                            js.getScore(),
                            js.getComment()
                    ))
                    .toList();
        }

        String resolvedMode = StringUtils.hasText(evaluation.getEvaluationMode())
                ? evaluation.getEvaluationMode()
                : Evaluation.MODE_TEMPLATE;
        String resolvedTemplateName = template != null
                ? template.getName()
                : (StringUtils.hasText(evaluation.getJobTitleSnapshot())
                        ? "Đánh giá kỹ năng JD: " + evaluation.getJobTitleSnapshot()
                        : "Đánh giá kỹ năng theo JD");

        return new EvaluationDetailResponse(
                evaluation.getId(),
                template != null ? template.getId() : null,
                resolvedTemplateName,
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
                computeWeightedAverageScore(evaluation, jdScoreEntities),
                resolvedMode,
                evaluation.getJobId(),
                evaluation.getJobTitleSnapshot(),
                evaluation.getCompanyNameSnapshot(),
                evaluation.getJobVisibilitySnapshot(),
                jdSkillResponses
        );
    }

    public static Double computeWeightedAverageScore(Evaluation evaluation) {
        return computeWeightedAverageScore(evaluation, Collections.emptyList());
    }

    public static Double computeWeightedAverageScore(Evaluation evaluation, List<EvaluationJdSkillScore> jdScores) {
        if (evaluation == null) {
            return null;
        }
        if (Evaluation.MODE_JD_SKILL.equalsIgnoreCase(evaluation.getEvaluationMode())) {
            if (jdScores == null || jdScores.isEmpty()) return null;
            double weightedSum = 0.0;
            double weightTotal = 0.0;
            double simpleSum = 0.0;
            int count = 0;
            for (EvaluationJdSkillScore s : jdScores) {
                if (s == null || s.getScore() == null) continue;
                double score = s.getScore();
                double w = s.getWeight() != null && s.getWeight().doubleValue() > 0 ? s.getWeight().doubleValue() : 1.0;
                weightedSum += score * w;
                weightTotal += w;
                simpleSum += score;
                count++;
            }
            if (count == 0) return null;
            double raw = weightTotal > 0 ? (weightedSum / weightTotal) : (simpleSum / count);
            return Math.round(raw * 100.0) / 100.0;
        }
        if (evaluation.getScores() == null || evaluation.getScores().isEmpty()) {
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

    private EvaluationDetailResponse submitJdSkillEvaluationInTx(
            Evaluation evaluation,
            JobInternalClient.JobSkillsDetailRow jobDetail,
            Map<UUID, String> mentorNames) {
        if (jdSkillScoreRepository == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không khả dụng bộ lưu điểm kỹ năng JD");
        }
        List<EvaluationJdSkillScore> currentScores = jdSkillScoreRepository.findDetailedByEvaluationId(evaluation.getId());
        Map<String, EvaluationJdSkillScore> scoreByRef = currentScores.stream()
                .collect(Collectors.toMap(EvaluationJdSkillScore::getJobSkillRef, Function.identity(), (a, b) -> a));

        List<String> missingSkills = new ArrayList<>();
        if (jobDetail != null && jobDetail.skills() != null && !jobDetail.skills().isEmpty()) {
            for (JobInternalClient.JobSkillItem js : jobDetail.skills()) {
                String ref = StringUtils.hasText(js.skillId()) ? js.skillId().trim()
                        : (StringUtils.hasText(js.skillCode()) ? js.skillCode().trim() : js.skillName());
                EvaluationJdSkillScore existing = scoreByRef.get(ref);
                if (existing == null || existing.getScore() == null) {
                    missingSkills.add(StringUtils.hasText(js.skillName()) ? js.skillName() : ref);
                } else if (existing.getScore() < 0 || existing.getScore() > 100) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm mỗi kỹ năng phải nằm trong khoảng 0-100");
                }
            }
        } else if (currentScores.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chưa có kỹ năng nào được chấm điểm trong phiếu");
        }

        if (!missingSkills.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Vui lòng chấm điểm đầy đủ tất cả kỹ năng của JD trước khi gửi: " + String.join(", ", missingSkills));
        }

        OffsetDateTime submittedAt = OffsetDateTime.now();
        evaluation.setStatus(Evaluation.STATUS_SUBMITTED);
        evaluation.setSubmittedAt(submittedAt);
        if (jobDetail != null) {
            if (!StringUtils.hasText(evaluation.getJobTitleSnapshot())) evaluation.setJobTitleSnapshot(jobDetail.title());
            if (!StringUtils.hasText(evaluation.getCompanyNameSnapshot())) evaluation.setCompanyNameSnapshot(jobDetail.companyName());
            if (!StringUtils.hasText(evaluation.getJobVisibilitySnapshot())) evaluation.setJobVisibilitySnapshot(jobDetail.visibility());
        }
        evaluation = evaluationRepository.save(evaluation);

        final UUID candidateUserId = evaluation.getUserId();
        String sourceRef = evaluation.getId().toString();
        String labelTitle = StringUtils.hasText(evaluation.getJobTitleSnapshot())
                ? evaluation.getJobTitleSnapshot()
                : "JD thực tập IOC";
        String evidenceTitle = buildEvidenceTitle(labelTitle);

        boolean wroteAnyEvidence = false;
        for (EvaluationJdSkillScore js : currentScores) {
            Skill skill = js.getSkill();
            if (skill == null && canonicalSkillResolver != null) {
                skill = canonicalSkillResolver.resolve(js.getJobSkillRef(), js.getSkillCode(), js.getSkillName()).orElse(null);
                if (skill != null) {
                    js.setSkill(skill);
                    jdSkillScoreRepository.save(js);
                }
            }
            if (skill == null || skill.getId() == null) {
                continue;
            }
            Skill resolvedSkill = skill;
            SkillEvidence evidence = skillEvidenceRepository
                    .findByUserIdAndSkillIdAndSourceAndSourceRef(
                            candidateUserId, resolvedSkill.getId(), SOURCE_MENTOR, sourceRef)
                    .orElseGet(() -> SkillEvidence.builder()
                            .userId(candidateUserId)
                            .skill(resolvedSkill)
                            .source(SOURCE_MENTOR)
                            .sourceRef(sourceRef)
                            .build());
            evidence.setTitle(evidenceTitle);
            evidence.setScore(js.getScore());
            evidence.setRecordedAt(submittedAt);
            evidence.setVerified(true);
            skillEvidenceRepository.save(evidence);
            wroteAnyEvidence = true;
        }

        if (wroteAnyEvidence) {
            skillRecomputeService.recomputeSkills(candidateUserId, List.of());
        }

        return toDetailResponse(evaluation, mentorNames);
    }

    private void applyJdSkillScores(
            Evaluation evaluation,
            JobInternalClient.JobSkillsDetailRow jobDetail,
            List<JdSkillScoreInput> inputs) {
        if (jdSkillScoreRepository == null || inputs == null) return;
        Map<String, EvaluationJdSkillScore> existingMap = jdSkillScoreRepository
                .findDetailedByEvaluationId(evaluation.getId()).stream()
                .collect(Collectors.toMap(EvaluationJdSkillScore::getJobSkillRef, Function.identity(), (a, b) -> a));

        Map<String, JobInternalClient.JobSkillItem> jdSkillMeta = new HashMap<>();
        if (jobDetail != null && jobDetail.skills() != null) {
            for (JobInternalClient.JobSkillItem s : jobDetail.skills()) {
                String ref = StringUtils.hasText(s.skillId()) ? s.skillId().trim()
                        : (StringUtils.hasText(s.skillCode()) ? s.skillCode().trim() : s.skillName());
                if (ref != null) jdSkillMeta.put(ref, s);
            }
        }
        List<Skill> catalog = skillRepository != null ? skillRepository.findAll() : List.of();

        for (JdSkillScoreInput input : inputs) {
            if (input == null || !StringUtils.hasText(input.jobSkillRef())) continue;
            if (input.score() == null || input.score() < 0 || input.score() > 100) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Điểm mỗi kỹ năng phải nằm trong khoảng 0-100");
            }
            String ref = input.jobSkillRef().trim();
            JobInternalClient.JobSkillItem meta = jdSkillMeta.get(ref);
            String resolvedCode = StringUtils.hasText(input.skillCode()) ? input.skillCode().trim()
                    : (meta != null ? meta.skillCode() : ref);
            String resolvedName = StringUtils.hasText(input.skillName()) ? input.skillName().trim()
                    : (meta != null && StringUtils.hasText(meta.skillName()) ? meta.skillName() : ref);
            boolean isRequired = input.required() != null ? input.required() : (meta == null || meta.required());
            short minScore = input.minScore() != null ? input.minScore() : (short) (meta != null ? meta.minScore() : 0);
            BigDecimal weight = input.weight() != null && input.weight().doubleValue() > 0
                    ? input.weight()
                    : (isRequired ? BigDecimal.valueOf(2.0) : BigDecimal.ONE);

            Skill resolvedSkill = null;
            if (input.skillId() != null && skillRepository != null) {
                resolvedSkill = skillRepository.findById(input.skillId()).orElse(null);
            }
            if (resolvedSkill == null && canonicalSkillResolver != null) {
                resolvedSkill = canonicalSkillResolver.resolveFromCatalog(catalog, ref, resolvedCode, resolvedName).orElse(null);
            }

            EvaluationJdSkillScore entity = existingMap.get(ref);
            if (entity == null) {
                entity = EvaluationJdSkillScore.builder()
                        .evaluation(evaluation)
                        .skill(resolvedSkill)
                        .jobSkillRef(ref)
                        .skillCode(resolvedCode)
                        .skillName(resolvedName)
                        .required(isRequired)
                        .minScore(minScore)
                        .weight(weight)
                        .score(input.score())
                        .comment(input.comment())
                        .build();
                existingMap.put(ref, entity);
            } else {
                if (resolvedSkill != null) entity.setSkill(resolvedSkill);
                entity.setSkillCode(resolvedCode);
                entity.setSkillName(resolvedName);
                entity.setRequired(isRequired);
                entity.setMinScore(minScore);
                entity.setWeight(weight);
                entity.setScore(input.score());
                entity.setComment(input.comment());
            }
            jdSkillScoreRepository.save(entity);
        }
    }

    private static String normalizeEvaluationMode(String rawMode, UUID jobId) {
        if (StringUtils.hasText(rawMode)) {
            String upper = rawMode.trim().toUpperCase(Locale.ROOT);
            if (Evaluation.MODE_JD_SKILL.equals(upper) || Evaluation.MODE_TEMPLATE.equals(upper)) {
                return upper;
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "evaluationMode không hợp lệ (chỉ nhận TEMPLATE hoặc JD_SKILL)");
        }
        return jobId != null ? Evaluation.MODE_JD_SKILL : Evaluation.MODE_TEMPLATE;
    }
}
