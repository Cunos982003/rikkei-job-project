package com.example.recruitment_service.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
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

import com.example.recruitment_service.dto.DeclineOfferRequest;
import com.example.recruitment_service.dto.EmploymentRecordResponse;
import com.example.recruitment_service.dto.OfferResponse;
import com.example.recruitment_service.dto.SendOfferRequest;
import com.example.recruitment_service.entity.EmploymentRecord;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.Offer;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.entity.RecruitmentStatusHistory;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.OfferStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AuthHrClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.metrics.OfferMetricsService;
import com.example.recruitment_service.repository.EmploymentRecordRepository;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.OfferRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.UserPrincipal;

@Service
public class OfferService {

    private final OfferRepository offerRepository;
    private final EmploymentRecordRepository employmentRecordRepository;
    private final RecruitmentRepository recruitmentRepository;
    private final InterviewRoundRepository interviewRoundRepository;
    private final RecruitmentStatusHistoryRepository historyRepository;
    private final JobServiceClient jobServiceClient;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private NotificationClient notificationClient;
    private AuthHrClient authHrClient;
    private OfferMetricsService offerMetricsService;
    private RecruitmentEmailNotifier emailNotifier;
    private CandidateInternshipEligibilityService eligibilityService;
    private JdbcTemplate jdbcTemplate;
    private TransactionTemplate txTemplate;
    private TransactionTemplate requiresNewTxTemplate;
    private Executor asyncExecutor;

    @Autowired(required = false)
    public void setAsyncExecutor(@Qualifier("recruitmentAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    private void runAsync(Runnable task) {
        AsyncContextSupport.execute(asyncExecutor, task);
    }

    private record OfferStatusNotificationSnapshot(
            UUID offerId,
            UUID recruitmentId,
            UUID companyId,
            String candidateEmail,
            String position,
            String status,
            String reason) {}

    private record OnboardConfirmedSnapshot(
            UUID offerId,
            UUID recruitmentId,
            UUID candidateUserId,
            String companyName,
            String position) {}

    @Autowired(required = false)
    public void setJdbcTemplate(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager != null) {
            this.txTemplate = new TransactionTemplate(transactionManager);
            TransactionTemplate rn = new TransactionTemplate(transactionManager);
            rn.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTxTemplate = rn;
        }
    }

    private <T> T runInTx(java.util.function.Supplier<T> action) {
        if (txTemplate != null) {
            return txTemplate.execute(status -> action.get());
        }
        return action.get();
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

    @Autowired(required = false)
    public void setEligibilityService(CandidateInternshipEligibilityService eligibilityService) {
        this.eligibilityService = eligibilityService;
    }

    @Autowired(required = false)
    public void setNotificationClient(NotificationClient notificationClient) {
        this.notificationClient = notificationClient;
    }

    @Autowired(required = false)
    public void setAuthHrClient(AuthHrClient authHrClient) {
        this.authHrClient = authHrClient;
    }

    @Autowired(required = false)
    public void setOfferMetricsService(OfferMetricsService offerMetricsService) {
        this.offerMetricsService = offerMetricsService;
    }

    @Autowired(required = false)
    public void setEmailNotifier(RecruitmentEmailNotifier emailNotifier) {
        this.emailNotifier = emailNotifier;
    }

    @Autowired
    public OfferService(
            OfferRepository offerRepository,
            EmploymentRecordRepository employmentRecordRepository,
            RecruitmentRepository recruitmentRepository,
            InterviewRoundRepository interviewRoundRepository,
            RecruitmentStatusHistoryRepository historyRepository,
            JobServiceClient jobServiceClient,
            ApplicationEventPublisher eventPublisher) {
        this(offerRepository, employmentRecordRepository, recruitmentRepository,
                interviewRoundRepository, historyRepository, jobServiceClient,
                eventPublisher, Clock.systemUTC());
    }

    public OfferService(
            OfferRepository offerRepository,
            EmploymentRecordRepository employmentRecordRepository,
            RecruitmentRepository recruitmentRepository,
            InterviewRoundRepository interviewRoundRepository,
            RecruitmentStatusHistoryRepository historyRepository,
            JobServiceClient jobServiceClient,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.offerRepository = offerRepository;
        this.employmentRecordRepository = employmentRecordRepository;
        this.recruitmentRepository = recruitmentRepository;
        this.interviewRoundRepository = interviewRoundRepository;
        this.historyRepository = historyRepository;
        this.jobServiceClient = jobServiceClient;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    public OfferResponse sendOffer(
            UUID applicationId,
            SendOfferRequest request,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        Recruitment precheck = recruitmentRepository.findById(applicationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Application not found"));
        var job = verifyHrOwnership(precheck, actor, authorization, userId, userRole);

        return runInTx(() -> {
            Recruitment recruitment = recruitmentRepository.findById(applicationId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Application not found"));

            if (recruitment.getStatus() != RecruitmentStatus.INTERVIEW) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Chỉ có thể gửi offer khi đơn đang ở trạng thái INTERVIEW",
                        "INVALID_APPLICATION_STATUS");
            }

            List<InterviewRound> rounds = interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(applicationId);
            if (rounds.isEmpty()) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Ứng viên chưa có vòng phỏng vấn nào đạt (PASS) để gửi offer",
                        "NO_PASSED_INTERVIEW_ROUND");
            }
            boolean hasPendingRound = rounds.stream()
                    .anyMatch(round -> round.getResult() == null || round.getResult() == InterviewRoundResult.PENDING);
            InterviewRound lastRound = rounds.get(rounds.size() - 1);
            if (hasPendingRound || lastRound.getResult() != InterviewRoundResult.PASS) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Tất cả vòng phỏng vấn phải có kết quả và vòng cuối cùng phải PASS trước khi gửi offer",
                        "FINAL_ROUND_NOT_PASSED");
            }

            if (offerRepository.existsByRecruitment_Id(applicationId)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Đơn ứng tuyển này đã có offer trước đó",
                        "OFFER_ALREADY_EXISTS");
            }

            Instant now = clock.instant();
            if (!request.responseDeadline().isAfter(now)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Hạn trả lời offer phải ở trong tương lai",
                        "INVALID_RESPONSE_DEADLINE");
            }

            String resolvedCompanyName = StringUtils.hasText(request.companyName())
                    ? request.companyName().trim()
                    : (StringUtils.hasText(job.companyName()) ? job.companyName().trim() : "Doanh nghiệp tuyển dụng");

            if (recruitment.getCompany_id() == null) {
                recruitment.setCompany_id(job.companyId());
            }

            RecruitmentStatus previousStatus = recruitment.getStatus();
            recruitment.setStatus(RecruitmentStatus.OFFER);
            Recruitment savedRecruitment = recruitmentRepository.save(recruitment);
            recordStatus(savedRecruitment, actor.id(), previousStatus, "HR gửi offer cho vị trí: " + request.position().trim());

            Offer offer = new Offer();
            offer.setRecruitment(savedRecruitment);
            offer.setCompanyName(resolvedCompanyName);
            offer.setPosition(request.position().trim());
            offer.setSalary(request.salary());
            offer.setStartDate(request.startDate());
            offer.setWorkLocation(request.workLocation().trim());
            offer.setNote(StringUtils.hasText(request.note()) ? request.note().trim() : null);
            offer.setResponseDeadline(request.responseDeadline());
            offer.setStatus(OfferStatus.SENT);

            Offer savedOffer = offerRepository.save(offer);
            if (offerMetricsService != null) {
                offerMetricsService.recordStatusTransition(
                        savedOffer.getId(), savedRecruitment.getId(), null, OfferStatus.SENT);
            }

            eventPublisher.publishEvent(new OfferSentEvent(
                    savedOffer.getId(),
                    savedRecruitment.getId(),
                    savedRecruitment.getUser_id(),
                    savedRecruitment.getCandidate_email(),
                    savedOffer.getCompanyName(),
                    savedOffer.getPosition(),
                    savedOffer.getSalary(),
                    savedOffer.getStartDate(),
                    savedOffer.getWorkLocation(),
                    savedOffer.getResponseDeadline()));

            return OfferResponse.from(savedOffer);
        });
    }

    @Transactional(readOnly = true)
    public List<OfferResponse> listCandidateOffers(UserPrincipal candidate) {
        List<Offer> offers = offerRepository.findForCandidate(candidate.id());
        if (offers.isEmpty()) {
            return List.of();
        }
        List<UUID> appIds = offers.stream()
                .map(o -> o.getRecruitment() != null ? o.getRecruitment().getId() : null)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, Instant> confirmedAtByAppId = new java.util.HashMap<>();
        if (!appIds.isEmpty()) {
            for (EmploymentRecord record : employmentRecordRepository.findByApplicationIdIn(appIds)) {
                if (record.getApplicationId() != null && record.getConfirmedAt() != null) {
                    confirmedAtByAppId.put(record.getApplicationId(), record.getConfirmedAt());
                }
            }
        }
        Map<UUID, String> jobStatuses = jobServiceClient != null
                ? jobServiceClient.getJobStatusesBatch(offers.stream()
                        .map(o -> o.getRecruitment() != null ? o.getRecruitment().getJob_id() : null)
                        .filter(java.util.Objects::nonNull)
                        .toList())
                : Map.of();
        return offers.stream()
                .map(offer -> {
                    UUID appId = offer.getRecruitment() != null ? offer.getRecruitment().getId() : null;
                    UUID jobId = offer.getRecruitment() != null ? offer.getRecruitment().getJob_id() : null;
                    Instant confirmedAt = appId != null ? confirmedAtByAppId.get(appId) : null;
                    return OfferResponse.from(offer, confirmedAt, jobId != null ? jobStatuses.get(jobId) : null);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public OfferResponse getCandidateOffer(UUID offerId, UserPrincipal candidate) {
        Offer offer = offerRepository.findByIdAndCandidateId(offerId, candidate.id())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found"));
        Instant confirmedAt = employmentRecordRepository
                .findByApplicationId(offer.getRecruitment().getId())
                .map(EmploymentRecord::getConfirmedAt)
                .orElse(null);
        UUID jobId = offer.getRecruitment().getJob_id();
        String jobStatus = (jobServiceClient != null && jobId != null)
                ? jobServiceClient.getJobStatusesBatch(List.of(jobId)).get(jobId)
                : null;
        return OfferResponse.from(offer, confirmedAt, jobStatus);
    }

    public OfferResponse acceptOffer(UUID offerId, UserPrincipal candidate) {
        Offer precheckOffer = offerRepository.findByIdAndCandidateId(offerId, candidate.id())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found"));

        Instant checkNow = clock.instant();
        if (precheckOffer.getStatus() == OfferStatus.EXPIRED || !precheckOffer.getResponseDeadline().isAfter(checkNow)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Offer đã quá hạn phản hồi và không thể chấp nhận",
                    "OFFER_EXPIRED");
        }
        if (precheckOffer.getStatus() != OfferStatus.SENT) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Offer không còn ở trạng thái chờ phản hồi (SENT)",
                    "OFFER_ALREADY_RESPONDED");
        }
        Recruitment precheckRecruitment = precheckOffer.getRecruitment();
        if (precheckRecruitment == null || precheckRecruitment.getStatus() != RecruitmentStatus.OFFER) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Đơn ứng tuyển không ở trạng thái OFFER",
                    "INVALID_APPLICATION_STATUS");
        }
        // Prefetch JobDetails before acquiring DB locks/TX so DB transactions never wait on HTTP
        boolean isInternship = false;
        if (precheckRecruitment.getJob_id() != null && jobServiceClient != null) {
            JobServiceClient.JobDetails job = null;
            try {
                job = jobServiceClient.getJobInternal(precheckRecruitment.getJob_id());
            } catch (ApiException ex) {
                if (ex.getStatus() != HttpStatus.NOT_FOUND) {
                    throw ex;
                }
            }
            JobServiceClient.ensureJobNotClosed(job);
            isInternship = job != null && "INTERNSHIP".equalsIgnoreCase(job.type());
            if (isInternship && eligibilityService != null) {
                CandidateInternshipLockSupport.ensureNoOtherActiveInternship(
                        eligibilityService,
                        candidate.id(),
                        precheckRecruitment.getId(),
                        "không thể nhận thêm offer thực tập khác");
            }
        }
        final boolean checkInternshipLimit = isInternship;

        record AcceptOutcome(OfferStatusNotificationSnapshot notification, OfferResponse response) {}
        AcceptOutcome outcome = CandidateInternshipLockSupport.withCandidateLock(candidate.id(), () -> runInTx(() -> {
            CandidateInternshipLockSupport.acquirePgAdvisoryLock(jdbcTemplate, candidate.id());
            Offer offer = offerRepository.findByIdAndCandidateIdForUpdate(offerId, candidate.id())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found"));
            Instant now = clock.instant();
            if (offer.getStatus() == OfferStatus.EXPIRED || !offer.getResponseDeadline().isAfter(now)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Offer đã quá hạn phản hồi và không thể chấp nhận",
                        "OFFER_EXPIRED");
            }
            if (offer.getStatus() != OfferStatus.SENT) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Offer không còn ở trạng thái chờ phản hồi (SENT)",
                        "OFFER_ALREADY_RESPONDED");
            }
            Recruitment recruitment = offer.getRecruitment();
            if (recruitment == null || recruitment.getStatus() != RecruitmentStatus.OFFER) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Đơn ứng tuyển không ở trạng thái OFFER",
                        "INVALID_APPLICATION_STATUS");
            }

            if (checkInternshipLimit && eligibilityService != null) {
                CandidateInternshipLockSupport.ensureNoOtherActiveInternship(
                        eligibilityService,
                        candidate.id(),
                        recruitment.getId(),
                        "không thể nhận thêm offer thực tập khác");
            }

            OfferStatus previousOfferStatus = offer.getStatus();
            offer.setStatus(OfferStatus.ACCEPTED);
            offer.setRespondedAt(now);
            Offer savedOffer = offerRepository.save(offer);
            if (offerMetricsService != null) {
                offerMetricsService.recordStatusTransition(
                        savedOffer.getId(), recruitment.getId(), previousOfferStatus, OfferStatus.ACCEPTED);
            }

            RecruitmentStatus previousStatus = recruitment.getStatus();
            recruitment.setStatus(RecruitmentStatus.HIRED);
            Recruitment savedRecruitment = recruitmentRepository.save(recruitment);
            recordStatus(savedRecruitment, candidate.id(), previousStatus, "Ứng viên chấp nhận offer");

            if (!employmentRecordRepository.existsByApplicationId(savedRecruitment.getId())) {
                EmploymentRecord record = new EmploymentRecord();
                record.setUserId(candidate.id());
                record.setCompanyId(savedRecruitment.getCompany_id() != null
                        ? savedRecruitment.getCompany_id()
                        : new UUID(0L, 0L));
                record.setCompanyName(savedOffer.getCompanyName());
                record.setJobId(savedRecruitment.getJob_id());
                record.setApplicationId(savedRecruitment.getId());
                record.setPosition(savedOffer.getPosition());
                record.setStartDate(savedOffer.getStartDate());
                record.setConfirmedAt(null);
                employmentRecordRepository.save(record);
            }

            eventPublisher.publishEvent(new RecruitmentStatusChangedEvent(
                    savedRecruitment.getId(),
                    savedRecruitment.getCompany_id(),
                    savedRecruitment.getUser_id(),
                    savedRecruitment.getCandidate_email(),
                    previousStatus,
                    RecruitmentStatus.HIRED,
                    true,
                    true));

            return new AcceptOutcome(
                    new OfferStatusNotificationSnapshot(
                            savedOffer.getId(),
                            savedRecruitment.getId(),
                            savedRecruitment.getCompany_id(),
                            savedRecruitment.getCandidate_email(),
                            savedOffer.getPosition(),
                            "ACCEPTED",
                            null),
                    OfferResponse.from(savedOffer));
        }));

        runAsync(() -> notifyHrOfferStatusChanged(outcome.notification()));
        return outcome.response();
    }

    public OfferResponse declineOffer(UUID offerId, DeclineOfferRequest request, UserPrincipal candidate) {
        if (request == null || !StringUtils.hasText(request.reason())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Lý do từ chối offer là bắt buộc", "REASON_REQUIRED");
        }
        Offer precheckOffer = offerRepository.findByIdAndCandidateId(offerId, candidate.id())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found"));

        Instant precheckNow = clock.instant();
        if (precheckOffer.getStatus() == OfferStatus.EXPIRED || !precheckOffer.getResponseDeadline().isAfter(precheckNow)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Offer đã quá hạn phản hồi",
                    "OFFER_EXPIRED");
        }
        if (precheckOffer.getStatus() != OfferStatus.SENT) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Offer không còn ở trạng thái chờ phản hồi (SENT)",
                    "OFFER_ALREADY_RESPONDED");
        }
        Recruitment precheckRecruitment = precheckOffer.getRecruitment();
        if (precheckRecruitment == null || precheckRecruitment.getStatus() != RecruitmentStatus.OFFER) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Đơn ứng tuyển không ở trạng thái OFFER",
                    "INVALID_APPLICATION_STATUS");
        }
        if (precheckRecruitment.getJob_id() != null) {
            JobServiceClient.JobDetails job = JobServiceClient.getJobInternalFailOpen(
                    jobServiceClient, precheckRecruitment.getJob_id());
            JobServiceClient.ensureJobNotClosed(job);
        }

        String trimmedReason = request.reason().trim();
        record DeclineOutcome(OfferStatusNotificationSnapshot notification, OfferResponse response) {}
        DeclineOutcome outcome = runInTx(() -> {
            Offer offer = offerRepository.findByIdAndCandidateId(offerId, candidate.id())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found"));
            Instant now = clock.instant();
            if (offer.getStatus() == OfferStatus.EXPIRED || !offer.getResponseDeadline().isAfter(now)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Offer đã quá hạn phản hồi",
                        "OFFER_EXPIRED");
            }
            if (offer.getStatus() != OfferStatus.SENT) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Offer không còn ở trạng thái chờ phản hồi (SENT)",
                        "OFFER_ALREADY_RESPONDED");
            }
            Recruitment recruitment = offer.getRecruitment();
            if (recruitment == null || recruitment.getStatus() != RecruitmentStatus.OFFER) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Đơn ứng tuyển không ở trạng thái OFFER",
                        "INVALID_APPLICATION_STATUS");
            }

            OfferStatus previousOfferStatus = offer.getStatus();
            offer.setStatus(OfferStatus.DECLINED);
            offer.setRespondedAt(now);
            offer.setDeclineReason(trimmedReason);
            Offer savedOffer = offerRepository.save(offer);
            if (offerMetricsService != null) {
                offerMetricsService.recordStatusTransition(
                        savedOffer.getId(),
                        recruitment.getId(),
                        previousOfferStatus,
                        OfferStatus.DECLINED);
            }

            RecruitmentStatus previousStatus = recruitment.getStatus();
            recruitment.setStatus(RecruitmentStatus.REJECTED);
            Recruitment savedRecruitment = recruitmentRepository.save(recruitment);
            recordStatus(savedRecruitment, candidate.id(), previousStatus, "Ứng viên từ chối offer: " + trimmedReason);

            eventPublisher.publishEvent(new RecruitmentStatusChangedEvent(
                    savedRecruitment.getId(),
                    savedRecruitment.getCompany_id(),
                    savedRecruitment.getUser_id(),
                    savedRecruitment.getCandidate_email(),
                    previousStatus,
                    RecruitmentStatus.REJECTED,
                    true,
                    true));

            return new DeclineOutcome(
                    new OfferStatusNotificationSnapshot(
                            savedOffer.getId(),
                            savedRecruitment.getId(),
                            savedRecruitment.getCompany_id(),
                            savedRecruitment.getCandidate_email(),
                            savedOffer.getPosition(),
                            "DECLINED",
                            trimmedReason),
                    OfferResponse.from(savedOffer));
        });

        runAsync(() -> notifyHrOfferStatusChanged(outcome.notification()));
        return outcome.response();
    }

    public EmploymentRecordResponse confirmOnboard(
            UUID applicationId,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        Recruitment precheck = recruitmentRepository.findById(applicationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Application not found"));
        verifyHrOwnership(precheck, actor, authorization, userId, userRole);

        record ConfirmOutcome(OnboardConfirmedSnapshot notification, EmploymentRecordResponse response) {}
        ConfirmOutcome outcome = runInTx(() -> {
            Recruitment recruitment = recruitmentRepository.findById(applicationId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Application not found"));

            Offer offer = offerRepository.findByRecruitment_Id(applicationId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Offer not found for this application"));

            if (offer.getStatus() != OfferStatus.ACCEPTED || recruitment.getStatus() != RecruitmentStatus.HIRED) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Chỉ có thể xác nhận đi làm khi ứng viên đã chấp nhận offer (HIRED)",
                        "OFFER_NOT_ACCEPTED");
            }

            EmploymentRecord record = employmentRecordRepository.findByApplicationId(applicationId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Employment record not found"));

            if (record.getConfirmedAt() != null) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Đã xác nhận ứng viên đi làm trước đó",
                        "ALREADY_CONFIRMED");
            }

            record.setConfirmedAt(clock.instant());
            EmploymentRecord saved = employmentRecordRepository.save(record);
            return new ConfirmOutcome(
                    new OnboardConfirmedSnapshot(
                            offer.getId(),
                            recruitment.getId(),
                            recruitment.getUser_id(),
                            offer.getCompanyName(),
                            offer.getPosition()),
                    EmploymentRecordResponse.from(saved));
        });

        runAsync(() -> notifyCandidateOnboardConfirmed(outcome.notification()));
        return outcome.response();
    }

    @Transactional(readOnly = true)
    public List<EmploymentRecordResponse> listMyEmploymentRecords(UserPrincipal candidate) {
        return employmentRecordRepository.findByUserIdOrderByStartDateDescCreatedAtDesc(candidate.id())
                .stream()
                .map(EmploymentRecordResponse::from)
                .toList();
    }

    public int expireOverdueOffers() {
        Instant now = clock.instant();
        List<Offer> overdueOffers = offerRepository.findOverdueOffers(OfferStatus.SENT, now);
        if (overdueOffers.isEmpty()) {
            return 0;
        }
        java.util.Set<UUID> closedJobIds = JobServiceClient.findClosedJobIds(
                jobServiceClient,
                overdueOffers.stream()
                        .map(o -> o.getRecruitment() != null ? o.getRecruitment().getJob_id() : null)
                        .filter(java.util.Objects::nonNull)
                        .toList());
        int expiredCount = 0;
        for (Offer overdue : overdueOffers) {
            UUID jobId = overdue.getRecruitment() != null ? overdue.getRecruitment().getJob_id() : null;
            if (jobId != null && closedJobIds.contains(jobId)) {
                continue;
            }
            try {
                boolean processed = expireSingleOfferInNewTx(overdue);
                if (processed) {
                    expiredCount++;
                }
            } catch (Exception ex) {
                org.slf4j.LoggerFactory.getLogger(OfferService.class)
                        .warn("Failed expiring overdue offer {}: {}", overdue.getId(), ex.getMessage());
            }
        }
        return expiredCount;
    }

    private boolean expireSingleOfferInNewTx(Offer candidateOffer) {
        record ExpireOutcome(Recruitment recruitment, Offer offer) {}
        java.util.function.Supplier<ExpireOutcome> work = () -> {
            Offer offer = offerRepository.findById(candidateOffer.getId()).orElse(candidateOffer);
            if (offer.getStatus() != OfferStatus.SENT) {
                return null;
            }
            OfferStatus previousOfferStatus = offer.getStatus();
            offer.setStatus(OfferStatus.EXPIRED);
            Offer savedOffer = offerRepository.save(offer);
            if (offerMetricsService != null) {
                offerMetricsService.recordStatusTransition(
                        savedOffer.getId(),
                        savedOffer.getRecruitment() != null ? savedOffer.getRecruitment().getId() : null,
                        previousOfferStatus,
                        OfferStatus.EXPIRED);
            }

            Recruitment recruitment = savedOffer.getRecruitment();
            if (recruitment != null && recruitment.getStatus() == RecruitmentStatus.OFFER) {
                RecruitmentStatus previous = recruitment.getStatus();
                recruitment.setStatus(RecruitmentStatus.REJECTED);
                Recruitment saved = recruitmentRepository.save(recruitment);
                recordStatus(saved, saved.getUser_id(), previous, "Offer hết hạn phản hồi (EXPIRED)");
                eventPublisher.publishEvent(new RecruitmentStatusChangedEvent(
                        saved.getId(),
                        saved.getCompany_id(),
                        saved.getUser_id(),
                        saved.getCandidate_email(),
                        previous,
                        RecruitmentStatus.REJECTED,
                        true,
                        false));
                return new ExpireOutcome(saved, savedOffer);
            }
            return new ExpireOutcome(null, savedOffer);
        };

        ExpireOutcome outcome = requiresNewTxTemplate != null
                ? requiresNewTxTemplate.execute(status -> work.get())
                : work.get();
        if (outcome == null) {
            return false;
        }
        if (outcome.recruitment() != null) {
            notifyCandidateOfferExpired(outcome.recruitment(), outcome.offer());
            notifyHrOfferStatusChanged(outcome.recruitment(), outcome.offer(), "EXPIRED", null);
        }
        return true;
    }

    private JobServiceClient.JobDetails verifyHrOwnership(
            Recruitment recruitment,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        if (!"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ HR của doanh nghiệp sở hữu tin mới có quyền thực hiện");
        }
        var job = jobServiceClient.getJob(recruitment.getJob_id(), userId, userRole, authorization);
        if (!actor.companyId().equals(job.companyId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Application not found");
        }
        JobServiceClient.verifyHrCanAccessJob(job, actor);
        JobServiceClient.ensureJobNotClosed(job);
        return job;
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

    private void notifyHrOfferStatusChanged(
            Recruitment recruitment,
            Offer offer,
            String status,
            String reason) {
        if (recruitment == null || offer == null) {
            return;
        }
        notifyHrOfferStatusChanged(new OfferStatusNotificationSnapshot(
                offer.getId(),
                recruitment.getId(),
                recruitment.getCompany_id(),
                recruitment.getCandidate_email(),
                offer.getPosition(),
                status,
                reason));
    }

    private void notifyHrOfferStatusChanged(OfferStatusNotificationSnapshot snapshot) {
        if (snapshot == null || notificationClient == null || authHrClient == null || snapshot.companyId() == null) {
            return;
        }
        String candidateLabel = StringUtils.hasText(snapshot.candidateEmail())
                ? snapshot.candidateEmail()
                : "Ứng viên";
        String position = StringUtils.hasText(snapshot.position()) ? snapshot.position() : "vị trí đã ứng tuyển";
        String status = snapshot.status();
        String reason = snapshot.reason();
        String title = switch (status) {
            case "ACCEPTED" -> "Ứng viên đã chấp nhận offer";
            case "EXPIRED" -> "Offer đã hết hạn phản hồi";
            default -> "Ứng viên đã từ chối offer";
        };
        String body = switch (status) {
            case "ACCEPTED" -> candidateLabel + " đã chấp nhận offer cho vị trí " + position + ".";
            case "EXPIRED" -> "Offer gửi tới " + candidateLabel + " cho vị trí " + position
                    + " đã quá hạn phản hồi và tự động đóng.";
            default -> candidateLabel + " đã từ chối offer cho vị trí " + position
                    + (StringUtils.hasText(reason) ? " (Lý do: " + reason + ")." : ".");
        };
        Map<String, String> metadata = Map.of(
                "offerId", snapshot.offerId().toString(),
                "recruitmentId", snapshot.recruitmentId().toString(),
                "status", status);
        List<AuthHrClient.HrAccount> hrAccounts = authHrClient.findActiveHrAccountsByCompany(snapshot.companyId());
        if (hrAccounts != null && !hrAccounts.isEmpty()) {
            List<UUID> hrIds = hrAccounts.stream()
                    .filter(hr -> hr != null && hr.id() != null)
                    .map(AuthHrClient.HrAccount::id)
                    .distinct()
                    .toList();
            if (hrIds.size() == 1) {
                UUID hrId = hrIds.get(0);
                notificationClient.sendNotification(
                        hrId,
                        "HR",
                        "OFFER_STATUS_CHANGED",
                        title,
                        body,
                        "/hr/applications/" + snapshot.recruitmentId(),
                        metadata,
                        "offer-status-hr:" + snapshot.offerId() + ":" + status + ":" + hrId);
            } else if (!hrIds.isEmpty()) {
                List<NotificationClient.BatchNotificationItem> batch = hrIds.stream()
                        .map(hrId -> new NotificationClient.BatchNotificationItem(
                                hrId,
                                "HR",
                                "OFFER_STATUS_CHANGED",
                                title,
                                body,
                                "/hr/applications/" + snapshot.recruitmentId(),
                                metadata,
                                "offer-status-hr:" + snapshot.offerId() + ":" + status + ":" + hrId))
                        .toList();
                notificationClient.sendNotificationsBatch(batch);
            }
            if (emailNotifier != null) {
                List<String> hrEmails = hrAccounts.stream()
                        .map(AuthHrClient.HrAccount::email)
                        .filter(StringUtils::hasText)
                        .distinct()
                        .toList();
                emailNotifier.sendHrOfferStatusEmail(hrEmails, title, body, snapshot.offerId());
            }
        } else {
            List<UUID> fallbackHrIds = authHrClient.findActiveHrUserIdsByCompany(snapshot.companyId());
            if (fallbackHrIds.size() == 1) {
                UUID hrUserId = fallbackHrIds.get(0);
                notificationClient.sendNotification(
                        hrUserId,
                        "HR",
                        "OFFER_STATUS_CHANGED",
                        title,
                        body,
                        "/hr/applications/" + snapshot.recruitmentId(),
                        metadata,
                        "offer-status-hr:" + snapshot.offerId() + ":" + status + ":" + hrUserId);
            } else if (!fallbackHrIds.isEmpty()) {
                List<NotificationClient.BatchNotificationItem> batch = fallbackHrIds.stream()
                        .map(hrUserId -> new NotificationClient.BatchNotificationItem(
                                hrUserId,
                                "HR",
                                "OFFER_STATUS_CHANGED",
                                title,
                                body,
                                "/hr/applications/" + snapshot.recruitmentId(),
                                metadata,
                                "offer-status-hr:" + snapshot.offerId() + ":" + status + ":" + hrUserId))
                        .toList();
                notificationClient.sendNotificationsBatch(batch);
            }
        }
    }

    private void notifyCandidateOfferExpired(Recruitment recruitment, Offer offer) {
        if (notificationClient == null || recruitment.getUser_id() == null) {
            return;
        }
        String company = StringUtils.hasText(offer.getCompanyName()) ? offer.getCompanyName() : "nhà tuyển dụng";
        String position = StringUtils.hasText(offer.getPosition()) ? offer.getPosition() : "vị trí đã ứng tuyển";
        notificationClient.sendNotification(
                recruitment.getUser_id(),
                "CANDIDATE",
                "OFFER_STATUS_CHANGED",
                "Offer đã hết hạn phản hồi",
                "Offer từ " + company + " cho vị trí " + position + " đã quá hạn phản hồi và tự động đóng.",
                "/candidate/offers",
                Map.of(
                        "offerId", offer.getId().toString(),
                        "recruitmentId", recruitment.getId().toString(),
                        "status", "EXPIRED"),
                "offer-status-expired:" + offer.getId());
    }

    private void notifyCandidateOnboardConfirmed(OnboardConfirmedSnapshot snapshot) {
        if (snapshot == null || notificationClient == null || snapshot.candidateUserId() == null) {
            return;
        }
        String company = StringUtils.hasText(snapshot.companyName()) ? snapshot.companyName() : "Nhà tuyển dụng";
        String position = StringUtils.hasText(snapshot.position()) ? snapshot.position() : "vị trí đã ứng tuyển";
        notificationClient.sendNotification(
                snapshot.candidateUserId(),
                "CANDIDATE",
                "OFFER_STATUS_CHANGED",
                "Chúc mừng! Bạn đã được xác nhận nhận việc",
                company + " đã xác nhận bạn đã nhận việc cho vị trí " + position + ".",
                "/candidate/offers",
                Map.of(
                        "offerId", snapshot.offerId().toString(),
                        "recruitmentId", snapshot.recruitmentId().toString(),
                        "status", "ONBOARDED"),
                "offer-onboarded:" + snapshot.offerId());
    }
}
