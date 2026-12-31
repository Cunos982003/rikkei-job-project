package com.example.recruitment_service.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import com.example.recruitment_service.config.AsyncContextSupport;

import com.example.recruitment_service.dto.CreateInterviewRoundRequest;
import com.example.recruitment_service.dto.EmploymentRecordResponse;
import com.example.recruitment_service.dto.InterviewRoundScoreEditResponse;
import com.example.recruitment_service.dto.InterviewRoundSummary;
import com.example.recruitment_service.dto.InterviewScheduleResponse;
import com.example.recruitment_service.dto.InterviewSlotResponse;
import com.example.recruitment_service.dto.OfferResponse;
import com.example.recruitment_service.dto.RecruitmentReviewDetails;
import com.example.recruitment_service.dto.RecruitmentStaffSummary;
import com.example.recruitment_service.dto.RecruitmentDetails;
import com.example.recruitment_service.dto.RecruitmentHistoryItem;
import com.example.recruitment_service.dto.RecruitmentSummary;
import com.example.recruitment_service.dto.ApplyRequest;
import com.example.recruitment_service.dto.TransitionRequest;
import com.example.recruitment_service.dto.UpdateInterviewRoundRequest;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewRoundScoreEdit;
import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.entity.InterviewSlot;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.entity.RecruitmentStatusHistory;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.InterviewSlotStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.websocket.InterviewRoomSignalingHandler;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AiCareerServiceClient;
import com.example.recruitment_service.integration.CvServiceClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.metrics.InterviewMetricsService;
import com.example.recruitment_service.repository.EmploymentRecordRepository;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.InterviewRoundScoreEditRepository;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.repository.InterviewSlotRepository;
import com.example.recruitment_service.repository.OfferRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.storage.CvSnapshotStorage;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class RecruitmentService {
    public static final int MAX_SCORE_EDITS = 2;
    private static final Logger log = LoggerFactory.getLogger(RecruitmentService.class);

    private final RecruitmentRepository recruitmentRepository;
    private final RecruitmentStatusHistoryRepository historyRepository;
    private final InterviewRoundRepository interviewRoundRepository;
    private final InterviewSlotRepository interviewSlotRepository;
    private final InterviewScheduleRepository interviewScheduleRepository;
    private final OfferRepository offerRepository;
    private final EmploymentRecordRepository employmentRecordRepository;
    private final RecruitmentTransitionPolicy transitionPolicy;
    private final JobServiceClient jobServiceClient;
    private final AiCareerServiceClient aiCareerServiceClient;
    private final CvServiceClient cvServiceClient;
    private final CvSnapshotStorage snapshotStorage;
    private final ApplicationEventPublisher eventPublisher;
    private final MeterRegistry meterRegistry;
    private InterviewMetricsService interviewMetricsService;
    private InterviewRoundScoreEditRepository interviewRoundScoreEditRepository;

    // REC-01 Metrics
    private final Counter transitionCounter;
    private final Counter invalidTransitionCounter;
    private CandidateInternshipEligibilityService eligibilityService;
    private NotificationClient notificationClient;
    private RecruitmentEmailNotifier emailNotifier;
    private InterviewRoomSignalingHandler signalingHandler;
    private JdbcTemplate jdbcTemplate;
    private TransactionTemplate txTemplate;
    private TransactionTemplate readOnlyTxTemplate;
    private Executor asyncExecutor;

    @Autowired(required = false)
    public void setAsyncExecutor(@Qualifier("recruitmentAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    private void runAsync(Runnable task) {
        AsyncContextSupport.execute(asyncExecutor, task);
    }

    @Autowired(required = false)
    public void setJdbcTemplate(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager != null) {
            this.txTemplate = new TransactionTemplate(transactionManager);
            TransactionTemplate ro = new TransactionTemplate(transactionManager);
            ro.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
            ro.setReadOnly(true);
            this.readOnlyTxTemplate = ro;
        } else {
            this.txTemplate = null;
            this.readOnlyTxTemplate = null;
        }
    }

    private <T> T runInTx(java.util.function.Supplier<T> action) {
        return runInTx(false, action);
    }

    private <T> T runInTx(boolean readOnly, java.util.function.Supplier<T> action) {
        TransactionTemplate template = readOnly ? readOnlyTxTemplate : txTemplate;
        if (template != null) {
            return template.execute(status -> action.get());
        }
        return action.get();
    }

    @Autowired(required = false)
    public void setSignalingHandler(InterviewRoomSignalingHandler signalingHandler) {
        this.signalingHandler = signalingHandler;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setEligibilityService(CandidateInternshipEligibilityService eligibilityService) {
        this.eligibilityService = eligibilityService;
    }

    @Autowired(required = false)
    public void setInterviewMetricsService(InterviewMetricsService interviewMetricsService) {
        this.interviewMetricsService = interviewMetricsService;
    }

    @Autowired(required = false)
    public void setNotificationClient(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setEmailNotifier(RecruitmentEmailNotifier emailNotifier) {
        this.emailNotifier = emailNotifier;
    }

    @Autowired(required = false)
    public void setInterviewRoundScoreEditRepository(InterviewRoundScoreEditRepository interviewRoundScoreEditRepository) {
        this.interviewRoundScoreEditRepository = interviewRoundScoreEditRepository;
    }

    public static boolean isRoundScored(InterviewRound round) {
        if (round == null) {
            return false;
        }
        boolean hasResult = round.getResult() != null && round.getResult() != InterviewRoundResult.PENDING;
        return hasResult || round.getScore() != null;
    }

    public RecruitmentService(
            RecruitmentRepository recruitmentRepository,
            RecruitmentStatusHistoryRepository historyRepository,
            InterviewRoundRepository interviewRoundRepository,
            RecruitmentTransitionPolicy transitionPolicy,
            JobServiceClient jobServiceClient,
            AiCareerServiceClient aiCareerServiceClient,
            CvServiceClient cvServiceClient,
            CvSnapshotStorage snapshotStorage,
            ApplicationEventPublisher eventPublisher) {
        this(
                recruitmentRepository,
                historyRepository,
                interviewRoundRepository,
                null,
                null,
                null,
                null,
                transitionPolicy,
                jobServiceClient,
                aiCareerServiceClient,
                cvServiceClient,
                snapshotStorage,
                eventPublisher,
                null);
    }

    @Autowired
    public RecruitmentService(
            RecruitmentRepository recruitmentRepository,
            RecruitmentStatusHistoryRepository historyRepository,
            InterviewRoundRepository interviewRoundRepository,
            InterviewSlotRepository interviewSlotRepository,
            InterviewScheduleRepository interviewScheduleRepository,
            OfferRepository offerRepository,
            EmploymentRecordRepository employmentRecordRepository,
            RecruitmentTransitionPolicy transitionPolicy,
            JobServiceClient jobServiceClient,
            AiCareerServiceClient aiCareerServiceClient,
            CvServiceClient cvServiceClient,
            CvSnapshotStorage snapshotStorage,
            ApplicationEventPublisher eventPublisher,
            MeterRegistry meterRegistry) {
        this.recruitmentRepository = recruitmentRepository;
        this.historyRepository = historyRepository;
        this.interviewRoundRepository = interviewRoundRepository;
        this.interviewSlotRepository = interviewSlotRepository;
        this.interviewScheduleRepository = interviewScheduleRepository;
        this.offerRepository = offerRepository;
        this.employmentRecordRepository = employmentRecordRepository;
        this.transitionPolicy = transitionPolicy;
        this.jobServiceClient = jobServiceClient;
        this.aiCareerServiceClient = aiCareerServiceClient;
        this.cvServiceClient = cvServiceClient;
        this.snapshotStorage = snapshotStorage;
        this.eventPublisher = eventPublisher;
        this.meterRegistry = meterRegistry;

        // REC-01 Metrics initialization (handle null for tests)
        if (meterRegistry != null) {
            this.transitionCounter = Counter.builder("application_transition_total")
                    .description("Total number of application status transitions")
                    .tag("from", "unknown")
                    .tag("to", "unknown")
                    .register(meterRegistry);
            this.invalidTransitionCounter = Counter.builder("application_invalid_transition_total")
                    .description("Total number of invalid application status transitions")
                    .register(meterRegistry);
        } else {
            this.transitionCounter = null;
            this.invalidTransitionCounter = null;
        }
    }

    public RecruitmentSummary recruit(
            UUID jobId,
            ApplyRequest request,
            UserPrincipal candidate,
            String authorization,
            String userId,
            String userRole) {
        if (!StringUtils.hasText(candidate.email())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Candidate email is required");
        }
        var job = jobServiceClient.getJob(jobId, userId, userRole, authorization);
        if (!"APPROVED".equalsIgnoreCase(job.status())) {
            throw new ApiException(HttpStatus.CONFLICT, "The job must be approved before recruiting");
        }
        if ("PRIVATE".equalsIgnoreCase(job.visibility())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Tin tuyển dụng nội bộ (Private JD) không hỗ trợ ứng tuyển trực tiếp công khai",
                    "PRIVATE_JOB_DIRECT_APPLY_FORBIDDEN");
        }
        if (job.expiresAt() != null && !job.expiresAt().isAfter(Instant.now())) {
            throw new ApiException(HttpStatus.CONFLICT, "The job recruitment deadline has passed");
        }
        if (recruitmentRepository.existsActiveByJobAndUser(
                jobId, candidate.id(), RecruitmentStatus.WITHDRAWN)) {
            throw new ApiException(HttpStatus.CONFLICT, "You have already applied for this job");
        }
        if ("INTERNSHIP".equalsIgnoreCase(job.type()) && eligibilityService != null) {
            CandidateInternshipLockSupport.ensureNoOtherActiveInternship(
                    eligibilityService,
                    candidate.id(),
                    null,
                    "không thể ứng tuyển thêm vị trí thực tập khác");
        }

        byte[] pdf = request.cvId() != null
                ? cvServiceClient.downloadPdf(request.cvId(), authorization)
                : buildFallbackCvSnapshotPdf(candidate.email(), jobId, request.coverLetter());

        boolean isInternship = "INTERNSHIP".equalsIgnoreCase(job.type());
        return CandidateInternshipLockSupport.withCandidateLock(candidate.id(), () -> runInTx(() -> {
            CandidateInternshipLockSupport.acquirePgAdvisoryLock(jdbcTemplate, candidate.id());
            if (recruitmentRepository.existsActiveByJobAndUser(
                    jobId, candidate.id(), RecruitmentStatus.WITHDRAWN)) {
                throw new ApiException(HttpStatus.CONFLICT, "You have already applied for this job");
            }
            if (isInternship && eligibilityService != null) {
                CandidateInternshipLockSupport.ensureNoOtherActiveInternship(
                        eligibilityService,
                        candidate.id(),
                        null,
                        "không thể ứng tuyển thêm vị trí thực tập khác");
            }
            Recruitment recruitment = new Recruitment();
            recruitment.setJob_id(jobId);
            recruitment.setCompany_id(job.companyId());
            recruitment.setUser_id(candidate.id());
            recruitment.setCandidate_email(candidate.email());
            recruitment.setCv_id(request.cvId());
            recruitment.setCover_letter(request.coverLetter());
            recruitment.setStatus(RecruitmentStatus.SUBMITTED);

            Recruitment saved;
            try {
                saved = recruitmentRepository.save(recruitment);
            } catch (DataIntegrityViolationException exception) {
                throw new ApiException(HttpStatus.CONFLICT, "You have already applied for this job");
            }
            try {
                saved.setCv_snapshot_url(snapshotStorage.store(saved.getId(), pdf));
                Recruitment persisted = recruitmentRepository.save(saved);
                recordStatus(persisted, candidate.id(), RecruitmentStatus.SUBMITTED, "Recruitment submitted");
                eventPublisher.publishEvent(new RecruitmentSubmittedEvent(
                        persisted.getId(),
                        jobId,
                        job.companyId(),
                        candidate.id(),
                        candidate.email(),
                        job.companyName(),
                        job.hrEmails()));
                return RecruitmentSummary.from(persisted);
            } catch (RuntimeException exception) {
                snapshotStorage.delete(saved.getId());
                throw exception;
            }
        }));
    }

    @Transactional(readOnly = true)
    public List<RecruitmentSummary> list(
            UserPrincipal candidate,
            RecruitmentStatus status) {
        List<Recruitment> recruitments = status == null
                ? recruitmentRepository.findForUser(candidate.id())
                : recruitmentRepository.findForUserAndStatus(candidate.id(), status);
        Map<UUID, String> statusesByJob = fetchJobStatusesMap(recruitments.stream().map(Recruitment::getJob_id).toList());
        return recruitments.stream()
                .map(r -> RecruitmentSummary.from(r, statusesByJob.get(r.getJob_id())))
                .toList();
    }

    @Transactional(readOnly = true)
    public RecruitmentDetails get(
            UUID recruitmentId,
            UserPrincipal candidate) {
        Recruitment recruitment = getOwnedRecruitment(recruitmentId, candidate.id());
        List<RecruitmentHistoryItem> history = historyRepository.findHistory(recruitmentId)
                .stream().map(RecruitmentHistoryItem::from).toList();
        Map<UUID, String> statusesByJob = fetchJobStatusesMap(List.of(recruitment.getJob_id()));
        return new RecruitmentDetails(
                RecruitmentSummary.from(recruitment, statusesByJob.get(recruitment.getJob_id())),
                history);
    }

    public RecruitmentReviewDetails getReviewDetails(
            UUID recruitmentId,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        Recruitment recruitment = runInTx(true, () -> recruitmentRepository.findById(recruitmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found")));
        JobServiceClient.JobDetails resolvedJob = null;
        if ("HR".equals(actor.role())) {
            if (actor.companyId() == null) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Only the job's HR can view this recruitment");
            }
            resolvedJob = verifyHrOwnsRecruitmentAndGetJob(recruitment, actor);
        } else if (!"STAFF".equals(actor.role()) && !"ADMIN".equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR, STAFF or ADMIN can view this recruitment");
        } else {
            resolvedJob = fetchJobSafely(recruitment.getJob_id());
        }

        Double matchScoreValue = null;
        try {
            var matchScore = aiCareerServiceClient.getMatchScore(recruitment.getUser_id(), recruitment.getJob_id());
            if (matchScore != null && Double.isFinite(matchScore.score())) {
                matchScoreValue = matchScore.score();
            }
        } catch (Exception ex) {
            // Degrade gracefully when JD is closed/private/expired or AI service is temporarily unavailable (X2-01)
            log.warn("Could not fetch match score for recruitment {} (user={}, job={}): {}",
                    recruitmentId, recruitment.getUser_id(), recruitment.getJob_id(), ex.getMessage());
        }
        final Double resolvedMatchScore = matchScoreValue;
        final String jobStatus = resolvedJob != null ? resolvedJob.status() : null;
        return runInTx(true, () -> {
            List<InterviewRound> roundEntities = interviewRoundRepository
                    .findByRecruitment_IdOrderByRoundNoAsc(recruitmentId);
            List<InterviewRoundSummary> rounds = mapRoundSummaries(roundEntities);
            List<RecruitmentHistoryItem> history = historyRepository.findHistory(recruitmentId)
                    .stream().map(RecruitmentHistoryItem::from).toList();
            EmploymentRecordResponse employmentRecord = employmentRecordRepository == null
                    ? null
                    : employmentRecordRepository.findByApplicationId(recruitmentId)
                            .map(EmploymentRecordResponse::from)
                            .orElse(null);
            OfferResponse offer = offerRepository == null
                    ? null
                    : offerRepository.findByRecruitment_Id(recruitmentId)
                            .map(o -> OfferResponse.from(o,
                                    employmentRecord != null ? employmentRecord.confirmedAt() : null))
                            .orElse(null);
            return new RecruitmentReviewDetails(
                    RecruitmentSummary.from(recruitment, jobStatus),
                    recruitment.getUser_id(),
                    recruitment.getCandidate_email(),
                    recruitment.getCover_letter(),
                    recruitment.getCv_snapshot_url(),
                    resolvedMatchScore,
                    rounds,
                    history,
                    offer,
                    employmentRecord,
                    jobStatus);
        });
    }

    public List<InterviewRoundSummary> listRoundsForReview(
            UUID recruitmentId,
            UserPrincipal actor) {
        Recruitment recruitment = runInTx(true, () -> recruitmentRepository.findById(recruitmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found")));
        if ("HR".equals(actor.role())) {
            if (actor.companyId() == null) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Only the job's HR can view this recruitment");
            }
            verifyHrOwnsRecruitmentAndGetJob(recruitment, actor);
        } else if (!"STAFF".equals(actor.role()) && !"ADMIN".equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR, STAFF or ADMIN can view this recruitment");
        }
        return runInTx(true, () -> {
            List<InterviewRound> roundEntities = interviewRoundRepository
                    .findByRecruitment_IdOrderByRoundNoAsc(recruitmentId);
            return mapRoundSummaries(roundEntities);
        });
    }

    public Page<RecruitmentStaffSummary> listForHr(
            UserPrincipal actor,
            UUID jobId,
            RecruitmentStatus status,
            int page) {
        return listForHrByStatuses(actor, jobId, status != null ? List.of(status) : null, page, 20);
    }

    public Page<RecruitmentStaffSummary> listForHrByStatuses(
            UserPrincipal actor,
            UUID jobId,
            java.util.Collection<RecruitmentStatus> statuses,
            int page) {
        return listForHrByStatuses(actor, jobId, statuses, page, 20);
    }

    public Page<RecruitmentStaffSummary> listForHrByStatuses(
            UserPrincipal actor,
            UUID jobId,
            java.util.Collection<RecruitmentStatus> statuses,
            int page,
            int size) {
        if (!"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR with a valid company can list applications");
        }
        if (page < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Page must be zero or greater", "INVALID_PAGE");
        }
        int safeSize = Math.max(1, Math.min(100, size));
        Set<UUID> excludedJobIds = jobServiceClient.findRestrictedPrivateJobIdsForHr(actor.companyId(), actor.id());
        if (jobId != null && excludedJobIds.contains(jobId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, JobServiceClient.PRIVATE_JD_OTHER_HR_MESSAGE);
        }
        PageRequest pageable = PageRequest.of(page, safeSize, Sort.by(Sort.Direction.DESC, "created_at"));
        Page<Recruitment> rawPage;
        if (statuses == null || statuses.isEmpty()) {
            rawPage = runInTx(true,
                    () -> recruitmentRepository.findForHr(actor.companyId(), jobId, excludedJobIds, null, pageable));
        } else if (statuses.size() == 1) {
            RecruitmentStatus single = statuses.iterator().next();
            rawPage = runInTx(true,
                    () -> recruitmentRepository.findForHr(actor.companyId(), jobId, excludedJobIds, single, pageable));
        } else {
            rawPage = runInTx(true,
                    () -> recruitmentRepository.findForHrByStatuses(actor.companyId(), jobId, excludedJobIds, statuses, pageable));
        }
        return mapAndEnrichSummaryPage(rawPage);
    }

    public Page<RecruitmentStaffSummary> listForStaff(
            UUID companyId,
            UUID jobId,
            RecruitmentStatus status,
            int page) {
        if (page < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Page must be zero or greater", "INVALID_PAGE");
        }
        PageRequest pageable = PageRequest.of(page, 20, Sort.by(Sort.Direction.DESC, "created_at"));
        Page<Recruitment> rawPage = runInTx(() -> recruitmentRepository.findForStaff(companyId, jobId, status, pageable));
        return mapAndEnrichSummaryPage(rawPage);
    }

    public Page<RecruitmentStaffSummary> listForStaff(
            String companyQuery,
            String jobQuery,
            RecruitmentStatus status,
            int page) {
        if (page < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Page must be zero or greater", "INVALID_PAGE");
        }
        PageRequest pageable = PageRequest.of(page, 20, Sort.by(Sort.Direction.DESC, "created_at"));
        // Giữ đường gọi overload UUID gốc nếu cả hai tham số là UUID hợp lệ (hoặc null) để không phá test hiện có
        UUID parsedCompanyId = tryParseUuid(companyQuery);
        UUID parsedJobId = tryParseUuid(jobQuery);
        boolean companyIsUuidOrBlank = companyQuery == null || companyQuery.isBlank() || parsedCompanyId != null;
        boolean jobIsUuidOrBlank = jobQuery == null || jobQuery.isBlank() || parsedJobId != null;
        Page<Recruitment> rawPage = (companyIsUuidOrBlank && jobIsUuidOrBlank)
                ? runInTx(() -> recruitmentRepository.findForStaff(parsedCompanyId, parsedJobId, status, pageable))
                : runInTx(() -> recruitmentRepository.findForStaffByQuery(companyQuery, jobQuery, status, pageable));
        return mapAndEnrichSummaryPage(rawPage);
    }

    private Page<RecruitmentStaffSummary> mapAndEnrichSummaryPage(Page<Recruitment> rawPage) {
        if (rawPage == null || rawPage.isEmpty()) {
            return rawPage == null ? Page.empty() : rawPage.map(RecruitmentStaffSummary::from);
        }
        List<UUID> jobIds = rawPage.getContent().stream()
                .map(Recruitment::getJob_id)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, String> statuses = fetchJobStatusesMap(jobIds);
        return rawPage.map(r -> RecruitmentStaffSummary.from(r, statuses.get(r.getJob_id())));
    }

    private static UUID tryParseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public RecruitmentSummary withdraw(
            UUID recruitmentId,
            String reason,
            UserPrincipal candidate) {
        Recruitment precheck = getOwnedRecruitment(recruitmentId, candidate.id());
        if (precheck.getStatus() == RecruitmentStatus.WITHDRAWN
                || precheck.getStatus() == RecruitmentStatus.REJECTED
                || precheck.getStatus() == RecruitmentStatus.HIRED
                || precheck.getStatus() == RecruitmentStatus.OFFER) {
            throw new ApiException(HttpStatus.CONFLICT, "This recruitment can no longer be withdrawn");
        }
        if (!StringUtils.hasText(precheck.getCandidate_email())) {
            throw new ApiException(HttpStatus.CONFLICT, "Candidate email must be backfilled before withdrawing");
        }
        JobServiceClient.ensureJobNotClosed(fetchJobSafely(precheck.getJob_id()));

        Recruitment saved = runInTx(() -> {
            Recruitment recruitment = getOwnedRecruitment(recruitmentId, candidate.id());
            if (recruitment.getStatus() == RecruitmentStatus.WITHDRAWN
                    || recruitment.getStatus() == RecruitmentStatus.REJECTED
                    || recruitment.getStatus() == RecruitmentStatus.HIRED
                    || recruitment.getStatus() == RecruitmentStatus.OFFER) {
                throw new ApiException(HttpStatus.CONFLICT, "This recruitment can no longer be withdrawn");
            }
            if (!StringUtils.hasText(recruitment.getCandidate_email())) {
                throw new ApiException(HttpStatus.CONFLICT, "Candidate email must be backfilled before withdrawing");
            }
            Recruitment updated = transitionStatus(
                    recruitment, candidate.id(), RecruitmentStatus.WITHDRAWN, reason.trim());
            cancelOpenInterviewsForRecruitment(updated.getId(), "Ứng viên đã rút đơn ứng tuyển");
            return updated;
        });
        return RecruitmentSummary.from(saved);
    }

    public RecruitmentSummary transition(
            UUID recruitmentId,
            TransitionRequest request,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        Recruitment precheck = recruitmentRepository.findById(recruitmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found"));
        if (!"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the job's HR can manage this recruitment");
        }
        // Fetch JobDetails outside TX so DB locks never wait on job-service HTTP
        JobServiceClient.JobDetails jobDetails = verifyHrOwnsRecruitmentAndGetJob(precheck, actor);
        JobServiceClient.ensureJobNotClosed(jobDetails);
        if (!StringUtils.hasText(precheck.getCandidate_email())) {
            throw new ApiException(HttpStatus.CONFLICT, "Candidate email must be backfilled before transitioning");
        }
        RecruitmentStatus nextStatus = request.toStatus();
        RecruitmentStatus precheckStatus = precheck.getStatus();
        if (!transitionPolicy.allows(precheckStatus, nextStatus)) {
            if (invalidTransitionCounter != null) {
                invalidTransitionCounter.increment();
            }
            log.warn("Invalid transition attempted: applicationId={}, from={}, to={}, userId={}, traceId={}",
                    recruitmentId, precheckStatus, nextStatus, actor.id(), getTraceId());
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    invalidTransitionMessage(precheckStatus, nextStatus),
                    "INVALID_TRANSITION");
        }
        String rawNote = request.note() == null ? null : request.note().trim();
        if (nextStatus == RecruitmentStatus.REJECTED && !StringUtils.hasText(rawNote)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Vui lòng nhập lý do từ chối ứng viên",
                    "REJECTION_REASON_REQUIRED");
        }

        boolean hiringInternship = nextStatus == RecruitmentStatus.HIRED
                && jobDetails != null
                && "INTERNSHIP".equalsIgnoreCase(jobDetails.type());
        UUID candidateLockUserId = nextStatus == RecruitmentStatus.HIRED ? precheck.getUser_id() : null;

        return CandidateInternshipLockSupport.withCandidateLock(candidateLockUserId, () -> runInTx(() -> {
            if (candidateLockUserId != null) {
                CandidateInternshipLockSupport.acquirePgAdvisoryLock(jdbcTemplate, candidateLockUserId);
            }
            Recruitment recruitment = recruitmentRepository.findByIdForUpdate(recruitmentId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found"));
            if (!StringUtils.hasText(recruitment.getCandidate_email())) {
                throw new ApiException(HttpStatus.CONFLICT, "Candidate email must be backfilled before transitioning");
            }
            RecruitmentStatus currentStatus = recruitment.getStatus();
            if (!transitionPolicy.allows(currentStatus, nextStatus)) {
                if (invalidTransitionCounter != null) {
                    invalidTransitionCounter.increment();
                }
                log.warn("Invalid transition attempted: applicationId={}, from={}, to={}, userId={}, traceId={}",
                        recruitmentId, currentStatus, nextStatus, actor.id(), getTraceId());
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        invalidTransitionMessage(currentStatus, nextStatus),
                        "INVALID_TRANSITION");
            }
            if (hiringInternship && eligibilityService != null) {
                CandidateInternshipLockSupport.ensureNoOtherActiveInternship(
                        eligibilityService,
                        recruitment.getUser_id(),
                        recruitment.getId(),
                        "không thể chuyển sang trạng thái HIRED cho vị trí thực tập khác");
            }

            RecruitmentStatus previousStatus = recruitment.getStatus();
            String note = rawNote;
            if (nextStatus == RecruitmentStatus.REJECTED) {
                String rejectedRoundLabel = resolveRejectedRoundLabel(recruitment, previousStatus, request.rejectedRound());
                if (StringUtils.hasText(rejectedRoundLabel) && !note.startsWith("[Vòng:")) {
                    note = "[Vòng: " + rejectedRoundLabel + "] " + note;
                }
            }
            recruitment.setStatus(nextStatus);
            Recruitment saved = recruitmentRepository.save(recruitment);
            recordStatus(saved, actor.id(), previousStatus, note);
            final String transitionNote = note;
            if (previousStatus == RecruitmentStatus.OFFER && offerRepository != null) {
                offerRepository.findByRecruitment_Id(saved.getId()).ifPresent(offer -> {
                    if (offer.getStatus() == com.example.recruitment_service.enums.OfferStatus.SENT) {
                        if (nextStatus == RecruitmentStatus.HIRED) {
                            offer.setStatus(com.example.recruitment_service.enums.OfferStatus.ACCEPTED);
                            offer.setRespondedAt(Instant.now());
                            offerRepository.save(offer);
                            if (employmentRecordRepository != null
                                    && !employmentRecordRepository.existsByApplicationId(saved.getId())) {
                                com.example.recruitment_service.entity.EmploymentRecord record =
                                        new com.example.recruitment_service.entity.EmploymentRecord();
                                record.setUserId(saved.getUser_id());
                                record.setCompanyId(saved.getCompany_id() != null
                                        ? saved.getCompany_id()
                                        : new UUID(0L, 0L));
                                record.setCompanyName(offer.getCompanyName());
                                record.setJobId(saved.getJob_id());
                                record.setApplicationId(saved.getId());
                                record.setPosition(offer.getPosition());
                                record.setStartDate(offer.getStartDate());
                                employmentRecordRepository.save(record);
                            }
                        } else if (nextStatus == RecruitmentStatus.REJECTED) {
                            offer.setStatus(com.example.recruitment_service.enums.OfferStatus.DECLINED);
                            offer.setRespondedAt(Instant.now());
                            offer.setDeclineReason(transitionNote);
                            offerRepository.save(offer);
                        }
                    }
                });
            }
            if (nextStatus == RecruitmentStatus.REJECTED) {
                cancelOpenInterviewsForRecruitment(saved.getId(), "Đơn ứng tuyển đã chuyển sang trạng thái không đạt");
            }
            eventPublisher.publishEvent(new RecruitmentStatusChangedEvent(
                    saved.getId(),
                    saved.getCompany_id(),
                    saved.getUser_id(),
                    saved.getCandidate_email(),
                    previousStatus,
                    nextStatus));

            // REC-01: Increment valid transition counter with tags after commit succeeds and log
            String traceId = getTraceId();
            runAfterCommit(() -> {
                if (this.meterRegistry != null) {
                    Counter transitionCounterWithTags = Counter.builder("application_transition_total")
                            .description("Total number of application status transitions")
                            .tag("from", previousStatus.name())
                            .tag("to", nextStatus.name())
                            .register(this.meterRegistry);
                    transitionCounterWithTags.increment();
                }

                log.info("Application transition: applicationId={}, from={}, to={}, userId={}, traceId={}",
                        saved.getId(), previousStatus, nextStatus, actor.id(), traceId);
            });

            return RecruitmentSummary.from(saved);
        }));
    }

    private static String invalidTransitionMessage(
            RecruitmentStatus currentStatus,
            RecruitmentStatus nextStatus) {
        return currentStatus == RecruitmentStatus.INTERVIEW && nextStatus == RecruitmentStatus.OFFER
                ? "Không thể chuyển trực tiếp từ Phỏng vấn sang Offer; vui lòng dùng chức năng Gửi thư mời nhận việc sau khi các vòng phỏng vấn đạt"
                : "Không thể chuyển trạng thái đơn ứng tuyển từ " + currentStatus + " sang " + nextStatus + " theo quy trình hiện tại";
    }

    private String resolveRejectedRoundLabel(
            Recruitment recruitment,
            RecruitmentStatus previousStatus,
            String explicitRejectedRound) {
        if (StringUtils.hasText(explicitRejectedRound)) {
            return explicitRejectedRound.trim();
        }
        if (previousStatus == RecruitmentStatus.INTERVIEW && interviewRoundRepository != null) {
            List<InterviewRound> rounds = interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(recruitment.getId());
            if (rounds != null && !rounds.isEmpty()) {
                InterviewRound latest = rounds.get(rounds.size() - 1);
                String name = StringUtils.hasText(latest.getName()) ? (" - " + latest.getName().trim()) : "";
                return "Vòng " + latest.getRoundNo() + name;
            }
        }
        return previousStatus != null ? previousStatus.name() : "UNKNOWN";
    }

    private void cancelOpenInterviewsForRecruitment(UUID recruitmentId, String closeReason) {
        if (recruitmentId == null) {
            return;
        }
        List<UUID> cancelledScheduleIds = new ArrayList<>();
        List<InterviewSlot> slotsToUpdate = new ArrayList<>();
        if (interviewScheduleRepository != null) {
            List<InterviewSchedule> openSchedules = interviewScheduleRepository.findScheduledByRecruitmentId(recruitmentId);
            if (openSchedules != null && !openSchedules.isEmpty()) {
                for (InterviewSchedule schedule : openSchedules) {
                    schedule.setStatus(InterviewScheduleStatus.CANCELLED);
                    cancelledScheduleIds.add(schedule.getId());
                    InterviewSlot slot = schedule.getSlot();
                    if (slot != null && slot.getStatus() == InterviewSlotStatus.PICKED) {
                        slot.setStatus(InterviewSlotStatus.EXPIRED);
                        slotsToUpdate.add(slot);
                    }
                }
                interviewScheduleRepository.saveAll(openSchedules);
            }
        }
        if (interviewRoundRepository != null) {
            List<InterviewRound> rounds = interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(recruitmentId);
            if (rounds != null && !rounds.isEmpty()) {
                List<InterviewRound> roundsToSave = new ArrayList<>();
                List<UUID> roundIds = new ArrayList<>(rounds.size());
                for (InterviewRound round : rounds) {
                    roundIds.add(round.getId());
                    if (round.isPendingInvitation()) {
                        round.setPendingInvitation(false);
                        roundsToSave.add(round);
                    }
                }
                if (!roundsToSave.isEmpty()) {
                    interviewRoundRepository.saveAll(roundsToSave);
                }
                if (interviewSlotRepository != null && !roundIds.isEmpty()) {
                    for (InterviewSlot slot : interviewSlotRepository.findByRound_IdInOrderByStartAtAsc(roundIds)) {
                        if (slot.getStatus() == InterviewSlotStatus.OPEN) {
                            slot.setStatus(InterviewSlotStatus.CANCELLED);
                            slotsToUpdate.add(slot);
                        }
                    }
                }
            }
        }
        if (interviewSlotRepository != null && !slotsToUpdate.isEmpty()) {
            interviewSlotRepository.saveAll(slotsToUpdate);
        }
        if (signalingHandler != null && !cancelledScheduleIds.isEmpty()) {
            runAfterCommit(() -> {
                for (UUID sid : cancelledScheduleIds) {
                    try {
                        signalingHandler.closeRoom(sid, closeReason);
                    } catch (Exception ex) {
                        log.warn("Không thể đóng phòng phỏng vấn {}: {}", sid, ex.getMessage());
                    }
                }
            });
        }
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private String getTraceId() {
        String traceId = org.slf4j.MDC.get("traceId");
        return traceId != null ? traceId : "N/A";
    }

    public InterviewRound createRound(
            UUID recruitmentId,
            CreateInterviewRoundRequest request,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        Recruitment precheck = runInTx(true, () -> recruitmentRepository.findById(recruitmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found")));
        verifyHrOwnsOpenRecruitment(precheck, actor);
        if (request.scheduledAt() != null
                && request.scheduledAt().isBefore(java.time.LocalDateTime.now().minusMinutes(2))) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Thời gian phỏng vấn không được ở trong quá khứ",
                    "INVALID_SCHEDULE_TIME");
        }

        record CreateRoundOutcome(
                InterviewRound savedRound,
                String interviewerEmail,
                String roundLabel,
                String candidateEmail,
                UUID savedRoundId) {}

        CreateRoundOutcome outcome = runInTx(false, () -> {
            Recruitment recruitment = recruitmentRepository.findById(recruitmentId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found"));
            requireInterviewStatus(recruitment);

            List<InterviewRound> rounds = interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(recruitmentId);
            int nextRoundNo = rounds.stream()
                    .map(InterviewRound::getRoundNo)
                    .filter(java.util.Objects::nonNull)
                    .mapToInt(Integer::intValue)
                    .max()
                    .orElse(0) + 1;
            InterviewRound round = new InterviewRound();
            round.setRecruitment(recruitment);
            round.setRoundNo(nextRoundNo);
            round.setResult(InterviewRoundResult.PENDING);
            round.setName(request.name());
            round.setInterviewerEmail(request.interviewerEmail());
            round.setScheduledAt(request.scheduledAt());
            InterviewRound savedRound = interviewRoundRepository.save(round);
            if (interviewMetricsService != null) {
                interviewMetricsService.recordRoundCreated();
            }
            String interviewerEmail = StringUtils.hasText(savedRound.getInterviewerEmail())
                    ? savedRound.getInterviewerEmail().trim() : null;
            String roundLabel = "Vòng " + savedRound.getRoundNo() + " - " + savedRound.getName();
            return new CreateRoundOutcome(
                    savedRound,
                    interviewerEmail,
                    roundLabel,
                    recruitment.getCandidate_email(),
                    savedRound.getId());
        });

        if (emailNotifier != null && StringUtils.hasText(outcome.interviewerEmail())) {
            emailNotifier.sendInterviewerEmail(
                    outcome.interviewerEmail(),
                    "Bạn được phân công phỏng vấn: " + outcome.roundLabel(),
                    "Nhà tuyển dụng vừa phân công bạn làm người phỏng vấn cho " + outcome.roundLabel()
                            + (StringUtils.hasText(outcome.candidateEmail()) ? " (Ứng viên: " + outcome.candidateEmail() + ")" : "")
                            + ".\nVui lòng theo dõi lịch phỏng vấn trên Rikkei Jobs.",
                    outcome.savedRoundId());
        }
        return outcome.savedRound();
    }

    public InterviewRound updateRound(
            UUID recruitmentId,
            UUID roundId,
            UpdateInterviewRoundRequest request,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        Recruitment precheck = runInTx(true, () -> recruitmentRepository.findById(recruitmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found")));
        verifyHrOwnsOpenRecruitment(precheck, actor);
        if (request.result() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Interview result is required");
        }
        Integer score = request.score();
        if (score != null && (score < 0 || score > 100)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Interview score must be between 0 and 100");
        }

        return runInTx(false, () -> {
            Recruitment recruitment = recruitmentRepository.findById(recruitmentId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found"));
            requireInterviewStatus(recruitment);

            InterviewRound round = interviewRoundRepository.findById(roundId)
                    .filter(existing -> existing.getRecruitment() != null
                            && recruitmentId.equals(existing.getRecruitment().getId()))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));

            boolean wasScored = isRoundScored(round);
            int currentEdits = round.getScoreEditCount() != null ? round.getScoreEditCount() : 0;
            String trimmedReason = request.editReason() != null ? request.editReason().trim() : "";

            if (wasScored) {
                if (currentEdits >= MAX_SCORE_EDITS) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "Vòng phỏng vấn này đã sử dụng tối đa " + MAX_SCORE_EDITS + "/" + MAX_SCORE_EDITS
                                    + " lần sửa điểm và đã bị khóa",
                            "ROUND_SCORE_EDIT_LOCKED");
                }
                if (trimmedReason.isEmpty()) {
                    throw new ApiException(
                            HttpStatus.BAD_REQUEST,
                            "Vui lòng nhập lý do khi sửa điểm phỏng vấn",
                            "ROUND_SCORE_EDIT_REASON_REQUIRED");
                }

                InterviewRoundResult previousResult = round.getResult() != null
                        ? round.getResult()
                        : InterviewRoundResult.PENDING;
                Integer previousScore = round.getScore();
                String previousNote = round.getNote();
                String nextNote = request.note() != null ? request.note() : previousNote;

                if (interviewRoundScoreEditRepository != null) {
                    InterviewRoundScoreEdit editRecord = new InterviewRoundScoreEdit();
                    editRecord.setRoundId(round.getId());
                    editRecord.setRecruitmentId(recruitment.getId());
                    editRecord.setPreviousResult(previousResult);
                    editRecord.setPreviousScore(previousScore);
                    editRecord.setPreviousNote(previousNote);
                    editRecord.setNewResult(request.result());
                    editRecord.setNewScore(score);
                    editRecord.setNewNote(nextNote);
                    editRecord.setEditReason(trimmedReason);
                    if (actor != null) {
                        editRecord.setEditedBy(actor.id());
                        editRecord.setEditedByEmail(actor.email());
                    }
                    interviewRoundScoreEditRepository.save(editRecord);
                }

                round.setScoreEditCount(currentEdits + 1);
                String roundLabel = "Vòng " + (round.getRoundNo() != null ? round.getRoundNo() : "")
                        + (StringUtils.hasText(round.getName()) ? " - " + round.getName().trim() : "");
                String prevScoreLabel = previousScore != null ? previousScore + "/100" : "chưa có điểm";
                String nextScoreLabel = score != null ? score + "/100" : "chưa có điểm";
                UUID actorId = actor != null ? actor.id() : null;
                recordStatus(
                        recruitment,
                        actorId,
                        recruitment.getStatus(),
                        "[Sửa điểm " + roundLabel + " (" + (currentEdits + 1) + "/" + MAX_SCORE_EDITS + ")] "
                                + previousResult.name() + " (" + prevScoreLabel + ") -> "
                                + request.result().name() + " (" + nextScoreLabel + "). Lý do: " + trimmedReason);
            }

            round.setResult(request.result());
            round.setScore(score);
            if (request.note() != null) {
                round.setNote(request.note());
            }
            if (request.scheduledAt() != null) {
                round.setScheduledAt(request.scheduledAt());
            }
            InterviewRound saved = interviewRoundRepository.save(round);

            if (request.result() != InterviewRoundResult.PENDING) {
                if (interviewScheduleRepository != null) {
                    var activeSchedules = interviewScheduleRepository.findByRound_IdAndStatus(
                            roundId, InterviewScheduleStatus.SCHEDULED);
                    if (!activeSchedules.isEmpty()) {
                        for (InterviewSchedule schedule : activeSchedules) {
                            schedule.setStatus(InterviewScheduleStatus.DONE);
                        }
                        interviewScheduleRepository.saveAll(activeSchedules);
                    }
                }
                eventPublisher.publishEvent(new InterviewResultReportedEvent(
                        recruitmentId,
                        recruitment.getUser_id(),
                        saved.getId(),
                        saved.getRoundNo(),
                        saved.getName(),
                        recruitment.getCandidate_email(),
                        saved.getResult(),
                        saved.getScore(),
                        saved.getNote()));
            }

            return saved;
        });
    }

    public void deleteRound(
            UUID recruitmentId,
            UUID roundId,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        Recruitment precheck = runInTx(true, () -> recruitmentRepository.findById(recruitmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found")));
        verifyHrOwnsOpenRecruitment(precheck, actor);

        record DeleteRoundOutcome(
                List<UUID> deletedScheduleIds,
                boolean notifyCandidateCancel,
                UUID candidateUserId,
                String candidateEmail,
                String deletedInterviewerEmail,
                String deletedRoundLabel) {}

        DeleteRoundOutcome outcome = runInTx(false, () -> {
            Recruitment recruitment = recruitmentRepository.findById(recruitmentId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found"));
            requireInterviewStatus(recruitment);

            InterviewRound round = interviewRoundRepository.findById(roundId)
                    .filter(existing -> existing.getRecruitment() != null
                            && recruitmentId.equals(existing.getRecruitment().getId()))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));

            String deletedRoundLabel = "Vòng " + (round.getRoundNo() != null ? round.getRoundNo() : "")
                    + (StringUtils.hasText(round.getName()) ? " - " + round.getName().trim() : "");
            String deletedInterviewerEmail = round.getInterviewerEmail();
            boolean hadActiveScheduleOrSlots = false;
            List<UUID> deletedScheduleIds = new ArrayList<>();

            if (interviewScheduleRepository != null) {
                var schedules = interviewScheduleRepository.findAllWithDetailsByRoundIds(List.of(roundId));
                if (!schedules.isEmpty()) {
                    hadActiveScheduleOrSlots = true;
                    for (InterviewSchedule s : schedules) {
                        if (s.getStatus() == InterviewScheduleStatus.SCHEDULED) {
                            deletedScheduleIds.add(s.getId());
                        }
                    }
                    interviewScheduleRepository.deleteAll(schedules);
                }
            }

            if (interviewSlotRepository != null) {
                var slots = interviewSlotRepository.findByRound_IdOrderByStartAtAsc(roundId);
                if (!slots.isEmpty()) {
                    hadActiveScheduleOrSlots = true;
                    interviewSlotRepository.deleteAll(slots);
                }
            }

            interviewRoundRepository.delete(round);
            interviewRoundRepository.flush();

            List<InterviewRound> remaining = interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(recruitmentId);
            for (int i = 0; i < remaining.size(); i++) {
                InterviewRound r = remaining.get(i);
                if (r.getRoundNo() == null || r.getRoundNo() != i + 1) {
                    r.setRoundNo(i + 1);
                    interviewRoundRepository.save(r);
                }
            }

            boolean notifyCandidateCancel = hadActiveScheduleOrSlots || round.getScheduledAt() != null;
            return new DeleteRoundOutcome(
                    deletedScheduleIds,
                    notifyCandidateCancel,
                    recruitment.getUser_id(),
                    recruitment.getCandidate_email(),
                    deletedInterviewerEmail,
                    deletedRoundLabel);
        });

        if (signalingHandler != null && !outcome.deletedScheduleIds().isEmpty()) {
            for (UUID sid : outcome.deletedScheduleIds()) {
                try {
                    signalingHandler.closeRoom(sid, "Vòng phỏng vấn đã bị hủy");
                } catch (Exception ex) {
                    log.warn("Không thể đóng phòng phỏng vấn {}: {}", sid, ex.getMessage());
                }
            }
        }
        if (outcome.notifyCandidateCancel()) {
            runAsync(() -> {
                if (notificationClient != null && outcome.candidateUserId() != null) {
                    try {
                        notificationClient.sendNotification(
                                outcome.candidateUserId(),
                                "CANDIDATE",
                                "INTERVIEW_SCHEDULED",
                                "Vòng phỏng vấn đã bị hủy",
                                "Nhà tuyển dụng đã hủy " + outcome.deletedRoundLabel()
                                        + " cùng các khung giờ/lịch phỏng vấn liên quan.",
                                "/candidate/interviews",
                                Map.of(
                                        "kind", "INTERVIEW_ROUND_DELETED",
                                        "recruitmentId", recruitmentId.toString(),
                                        "roundId", roundId.toString()),
                                "round-deleted:" + roundId);
                    } catch (Exception ex) {
                        log.warn("Không gửi được thông báo hủy vòng phỏng vấn {}: {}", roundId, ex.getMessage());
                    }
                }
                if (emailNotifier != null) {
                    emailNotifier.sendRoundCancelledEmails(
                            outcome.candidateEmail(),
                            outcome.deletedInterviewerEmail(),
                            outcome.deletedRoundLabel(),
                            roundId);
                }
            });
        }
    }

    private void verifyHrOwnsOpenRecruitment(Recruitment recruitment, UserPrincipal actor) {
        if (!"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the job's HR can manage this recruitment");
        }
        JobServiceClient.JobDetails job = verifyHrOwnsRecruitmentAndGetJob(recruitment, actor);
        JobServiceClient.ensureJobNotClosed(job);
    }

    @Transactional(readOnly = true)
    public byte[] getCvSnapshot(
            UUID recruitmentId,
            UserPrincipal principal,
            String authorization,
            String userId,
            String userRole) {
        Recruitment recruitment = recruitmentRepository.findById(recruitmentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found"));
        if (principal.role().equals("CANDIDATE")) {
            if (!recruitment.getUser_id().equals(principal.id())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found");
            }
        } else if (principal.role().equals("HR")) {
            if (principal.companyId() == null) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found");
            }
            verifyHrOwnsRecruitment(recruitment, principal);
        } else if (!"STAFF".equals(principal.role()) && !"ADMIN".equals(principal.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the applicant, the job's HR, STAFF or ADMIN can view this CV");
        }
        return snapshotStorage.read(recruitmentId);
    }

    private Recruitment getOwnedRecruitment(UUID recruitmentId, UUID candidateId) {
        return recruitmentRepository.findForUserById(recruitmentId, candidateId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found"));
    }

    private void verifyHrOwnsRecruitment(Recruitment recruitment, UserPrincipal actor) {
        verifyHrOwnsRecruitmentAndGetJob(recruitment, actor);
    }

    private JobServiceClient.JobDetails verifyHrOwnsRecruitmentAndGetJob(Recruitment recruitment, UserPrincipal actor) {
        JobServiceClient.JobDetails job = null;
        try {
            job = jobServiceClient.getJobInternal(recruitment.getJob_id());
        } catch (ApiException ex) {
            if (ex.getStatus() == HttpStatus.NOT_FOUND && recruitment.getCompany_id() != null) {
                if (!actor.companyId().equals(recruitment.getCompany_id())) {
                    throw new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found");
                }
                return null;
            }
            throw ex;
        }
        UUID companyId = (job != null && job.companyId() != null) ? job.companyId() : recruitment.getCompany_id();
        if (!actor.companyId().equals(companyId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found");
        }
        JobServiceClient.verifyHrCanAccessJob(job, actor);
        return job;
    }

    private JobServiceClient.JobDetails fetchJobSafely(UUID jobId) {
        return JobServiceClient.getJobInternalFailOpen(jobServiceClient, jobId);
    }

    private Map<UUID, String> fetchJobStatusesMap(List<UUID> jobIds) {
        if (jobIds == null || jobIds.isEmpty() || jobServiceClient == null) {
            return Map.of();
        }
        return jobServiceClient.getJobStatusesBatch(jobIds);
    }

    public int notifyCandidatesJobClosed(UUID jobId, String jobTitle, String reason) {
        if (jobId == null) {
            return 0;
        }
        record JobClosedTargets(List<Recruitment> recruitments, List<UUID> openScheduleIds) {}
        JobClosedTargets targets = runInTx(() -> {
            List<Recruitment> list = recruitmentRepository.findByJobIdOrderByCreatedAtDesc(jobId);
            if (list == null || list.isEmpty()) {
                return new JobClosedTargets(List.of(), List.of());
            }
            List<UUID> scheduleIds = new ArrayList<>();
            if (interviewScheduleRepository != null && signalingHandler != null) {
                for (Recruitment rec : list) {
                    if (rec == null || rec.getId() == null) {
                        continue;
                    }
                    List<InterviewSchedule> open = interviewScheduleRepository.findScheduledByRecruitmentId(rec.getId());
                    if (open != null) {
                        for (InterviewSchedule s : open) {
                            if (s != null && s.getId() != null) {
                                scheduleIds.add(s.getId());
                            }
                        }
                    }
                }
            }
            return new JobClosedTargets(list, scheduleIds);
        });

        if (signalingHandler != null && !targets.openScheduleIds().isEmpty()) {
            for (UUID sid : targets.openScheduleIds()) {
                try {
                    signalingHandler.closeRoom(sid, "Tin tuyển dụng đã đóng");
                } catch (Exception ex) {
                    log.warn("Không thể đóng phòng phỏng vấn {} khi đóng JD {}: {}", sid, jobId, ex.getMessage());
                }
            }
        }

        if (notificationClient == null || targets.recruitments().isEmpty()) {
            return 0;
        }
        List<Recruitment> recruitments = targets.recruitments();
        String safeTitle = StringUtils.hasText(jobTitle) ? jobTitle.trim() : "Tin tuyển dụng";
        String safeReason = StringUtils.hasText(reason) ? reason.trim() : null;
        String body = safeReason != null
                ? "Tin tuyển dụng \"" + safeTitle + "\" đã đóng (" + safeReason + "). Hồ sơ ứng tuyển của bạn hiện ở chế độ chỉ xem."
                : "Tin tuyển dụng \"" + safeTitle + "\" đã đóng. Hồ sơ ứng tuyển của bạn hiện ở chế độ chỉ xem.";

        java.util.Set<UUID> notifiedUsers = new java.util.HashSet<>();
        int count = 0;
        for (Recruitment rec : recruitments) {
            if (rec == null || rec.getUser_id() == null || rec.getStatus() == null) {
                continue;
            }
            if (rec.getStatus() == RecruitmentStatus.WITHDRAWN
                    || rec.getStatus() == RecruitmentStatus.REJECTED
                    || rec.getStatus() == RecruitmentStatus.HIRED) {
                continue;
            }
            if (!notifiedUsers.add(rec.getUser_id())) {
                continue;
            }
            try {
                notificationClient.sendNotification(
                        rec.getUser_id(),
                        "CANDIDATE",
                        "APPLICATION_STATUS_CHANGED",
                        "Tin tuyển dụng đã đóng",
                        body,
                        "/candidate/recruitments",
                        Map.of("kind", "JOB_CLOSED", "jobId", jobId.toString(), "recruitmentId", rec.getId().toString()),
                        "job-closed-app:" + jobId + ":" + rec.getId());
                count++;
            } catch (Exception ex) {
                log.warn("Không gửi được thông báo đóng JD {} tới ứng viên {}: {}", jobId, rec.getUser_id(), ex.getMessage());
            }
        }
        return count;
    }

    private void requireInterviewStatus(Recruitment recruitment) {
        if (recruitment.getStatus() != RecruitmentStatus.INTERVIEW) {
            throw new ApiException(HttpStatus.CONFLICT, "Interview rounds can only be changed during INTERVIEW");
        }
    }

    private Recruitment transitionStatus(
            Recruitment recruitment,
            UUID actorId,
            RecruitmentStatus nextStatus,
            String note) {
        RecruitmentStatus previousStatus = recruitment.getStatus();
        recruitment.setStatus(nextStatus);
        Recruitment saved = recruitmentRepository.save(recruitment);
        recordStatus(saved, actorId, previousStatus, note);
        eventPublisher.publishEvent(new RecruitmentStatusChangedEvent(
                saved.getId(),
                saved.getCompany_id(),
                saved.getUser_id(),
                saved.getCandidate_email(),
                previousStatus,
                nextStatus));
        return saved;
    }

    private void recordStatus(
            Recruitment recruitment,
            UUID actorId,
            RecruitmentStatus fromStatus,
            String note) {
        RecruitmentStatusHistory history = new RecruitmentStatusHistory();
        history.setRecruitment_id(recruitment.getId());
        history.setFrom_status(fromStatus);
        history.setTo_status(recruitment.getStatus());
        history.setActor_id(actorId);
        history.setNote(note);
        historyRepository.save(history);
    }

    private List<InterviewRoundSummary> mapRoundSummaries(List<InterviewRound> roundEntities) {
        if (roundEntities.isEmpty()) {
            return List.of();
        }
        List<UUID> roundIds = roundEntities.stream().map(InterviewRound::getId).toList();
        Map<UUID, List<InterviewRoundScoreEditResponse>> editsByRound = new LinkedHashMap<>();
        if (interviewRoundScoreEditRepository != null) {
            for (InterviewRoundScoreEdit edit : interviewRoundScoreEditRepository.findByRoundIdInOrderByCreatedAtDesc(roundIds)) {
                editsByRound.computeIfAbsent(edit.getRoundId(), k -> new ArrayList<>())
                        .add(InterviewRoundScoreEditResponse.from(edit));
            }
        }
        if (interviewSlotRepository == null || interviewScheduleRepository == null) {
            return roundEntities.stream()
                    .map(r -> InterviewRoundSummary.from(
                            r,
                            List.of(),
                            null,
                            editsByRound.getOrDefault(r.getId(), List.of())))
                    .toList();
        }
        Map<UUID, List<InterviewSlotResponse>> slotsByRound = new LinkedHashMap<>();
        for (InterviewSlot slot : interviewSlotRepository.findByRound_IdInOrderByStartAtAsc(roundIds)) {
            slotsByRound.computeIfAbsent(slot.getRound().getId(), k -> new ArrayList<>())
                    .add(InterviewSlotResponse.from(slot));
        }
        Map<UUID, InterviewScheduleResponse> scheduleByRound = new LinkedHashMap<>();
        for (InterviewSchedule schedule : interviewScheduleRepository.findAllWithDetailsByRoundIds(roundIds)) {
            UUID rId = schedule.getRound().getId();
            if (!scheduleByRound.containsKey(rId)
                    || (schedule.getStatus() == InterviewScheduleStatus.SCHEDULED
                            && scheduleByRound.get(rId).status() != InterviewScheduleStatus.SCHEDULED)) {
                scheduleByRound.put(rId, InterviewScheduleResponse.from(schedule));
            }
        }
        return roundEntities.stream()
                .map(r -> InterviewRoundSummary.from(
                        r,
                        slotsByRound.getOrDefault(r.getId(), List.of()),
                        scheduleByRound.get(r.getId()),
                        editsByRound.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    private byte[] buildFallbackCvSnapshotPdf(String candidateEmail, UUID jobId, String coverLetter) {
        String safeEmail = sanitizePdfAscii(candidateEmail != null ? candidateEmail : "candidate");
        String safeJob = sanitizePdfAscii(jobId != null ? jobId.toString() : "N/A");
        String safeNote = sanitizePdfAscii(StringUtils.hasText(coverLetter)
                ? (coverLetter.length() > 140 ? coverLetter.substring(0, 140) + "..." : coverLetter)
                : "Submitted via Rikkei Jobs profile snapshot");
        String stream = "BT /F1 14 Tf 50 750 Td (Rikkei Jobs - Candidate CV Snapshot) Tj "
                + "0 -26 Td /F1 11 Tf (Candidate: " + safeEmail + ") Tj "
                + "0 -18 Td (Job ID: " + safeJob + ") Tj "
                + "0 -18 Td (Cover letter: " + safeNote + ") Tj ET";
        byte[] streamBytes = stream.getBytes(StandardCharsets.US_ASCII);
        StringBuilder pdf = new StringBuilder();
        pdf.append("%PDF-1.4\n");
        int obj1 = pdf.length();
        pdf.append("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n");
        int obj2 = pdf.length();
        pdf.append("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n");
        int obj3 = pdf.length();
        pdf.append(
                "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >> endobj\n");
        int obj4 = pdf.length();
        pdf.append("4 0 obj << /Length ").append(streamBytes.length).append(" >> stream\n")
                .append(stream).append("\nendstream endobj\n");
        int obj5 = pdf.length();
        pdf.append("5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n");
        int xref = pdf.length();
        pdf.append("xref\n0 6\n0000000000 65535 f \n")
                .append(String.format("%010d 00000 n \n", obj1))
                .append(String.format("%010d 00000 n \n", obj2))
                .append(String.format("%010d 00000 n \n", obj3))
                .append(String.format("%010d 00000 n \n", obj4))
                .append(String.format("%010d 00000 n \n", obj5))
                .append("trailer << /Size 6 /Root 1 0 R >>\nstartxref\n")
                .append(xref).append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private String sanitizePdfAscii(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(' || c == ')' || c == '\\') {
                out.append('\\').append(c);
            } else if (c >= 32 && c <= 126) {
                out.append(c);
            } else if (c == '\n' || c == '\r' || c == '\t') {
                out.append(' ');
            } else {
                out.append('?');
            }
        }
        return out.toString();
    }
}
