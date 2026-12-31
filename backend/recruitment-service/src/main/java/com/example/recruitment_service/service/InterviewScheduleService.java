package com.example.recruitment_service.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;

import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import com.example.recruitment_service.config.AsyncContextSupport;

import com.example.recruitment_service.dto.CandidateInterviewResponse;
import com.example.recruitment_service.dto.CompanyInterviewInvitationResponse;
import com.example.recruitment_service.dto.CompanyInterviewResponse;
import com.example.recruitment_service.dto.InterviewConfirmationResponse;
import com.example.recruitment_service.dto.InterviewRoomAccessResponse;
import com.example.recruitment_service.dto.InterviewRoundSummary;
import com.example.recruitment_service.dto.InterviewScheduleResponse;
import com.example.recruitment_service.dto.InterviewSlotInput;
import com.example.recruitment_service.dto.InterviewSlotResponse;
import com.example.recruitment_service.dto.QuickScheduleRequest;
import com.example.recruitment_service.dto.QuickScheduleResponse;
import com.example.recruitment_service.dto.RescheduleResponse;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.entity.InterviewSlot;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.entity.RecruitmentStatusHistory;
import com.example.recruitment_service.enums.InterviewConfirmationStatus;
import com.example.recruitment_service.enums.InterviewInvitationStatus;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.InterviewSlotStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AuthHrClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.integration.RikkeiMeetClient;
import com.example.recruitment_service.metrics.InterviewMetricsService;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.repository.InterviewSlotRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.InterviewRoomTokenService;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.websocket.InterviewRoomSignalingHandler;

@Service
public class InterviewScheduleService {
    private static final int MIN_SLOTS = 1;
    private static final int MAX_SLOTS = 5;
    private static final Logger log = LoggerFactory.getLogger(InterviewScheduleService.class);
    private static final long MIN_DURATION_MINUTES = 30;
    private static final long CONFIRMATION_DEADLINE_HOURS = 2;
    public static final int MAX_EXPIRATIONS_BEFORE_AUTO_REJECT = 3;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final DateTimeFormatter VIETNAM_DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final InterviewRoundRepository roundRepository;
    private final InterviewSlotRepository slotRepository;
    private final InterviewScheduleRepository scheduleRepository;
    private final RecruitmentRepository recruitmentRepository;
    private final RecruitmentStatusHistoryRepository historyRepository;
    private final JobServiceClient jobServiceClient;
    private final RikkeiMeetClient rikkeiMeetClient;
    private final NotificationClient notificationClient;
    private final AuthHrClient authHrClient;
    private final InterviewRoomTokenService roomTokenService;
    private final InterviewConfirmationEmailService confirmationEmailService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;
    private InterviewRoomSignalingHandler signalingHandler;
    private InterviewMetricsService interviewMetricsService;
    private RecruitmentEmailNotifier emailNotifier;
    private PlatformTransactionManager transactionManager;
    private Executor asyncExecutor;

    @Autowired(required = false)
    public void setAsyncExecutor(@Qualifier("recruitmentAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    private void runAsync(Runnable task) {
        AsyncContextSupport.execute(asyncExecutor, task);
    }

    private record SlotsProposedSnapshot(
            UUID roundId,
            int roundNo,
            String roundName,
            Instant slotsResponseDeadline,
            UUID recruitmentId,
            UUID candidateUserId,
            String candidateEmail,
            int slotsCount,
            boolean isResendAfterExpiry,
            boolean isReschedule,
            UUID firstSlotId) {}

    private record HrSlotConfirmedSnapshot(
            UUID roundId,
            int roundNo,
            String roundName,
            UUID invitedByUserId,
            UUID recruitmentId,
            UUID companyId,
            UUID candidateUserId,
            String candidateEmail,
            Instant slotStartAt,
            Instant slotEndAt,
            UUID scheduleId) {}

    private record AttendanceNotificationSnapshot(
            UUID roundId,
            int roundNo,
            String roundName,
            UUID invitedByUserId,
            UUID recruitmentId,
            UUID companyId,
            UUID candidateUserId,
            String candidateEmail,
            UUID scheduleId,
            boolean confirmed,
            String roundLabel,
            String candidateRejectionMessage,
            String notificationKind) {}

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    private <T> T runInTx(boolean readOnly, java.util.function.Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        template.setReadOnly(readOnly);
        return template.execute(status -> action.get());
    }

    @Autowired(required = false)
    public void setSignalingHandler(InterviewRoomSignalingHandler signalingHandler) {
        this.signalingHandler = signalingHandler;
    }

    @Autowired(required = false)
    public void setInterviewMetricsService(InterviewMetricsService interviewMetricsService) {
        this.interviewMetricsService = interviewMetricsService;
    }

    @Autowired(required = false)
    public void setEmailNotifier(RecruitmentEmailNotifier emailNotifier) {
        this.emailNotifier = emailNotifier;
    }

    @Value("${app.interview.stun-urls:stun:stun.l.google.com:19302,stun:stun1.l.google.com:19302}")
    private String stunUrls = "stun:stun.l.google.com:19302,stun:stun1.l.google.com:19302";

    @Value("${app.interview.turn-urls:}")
    private String turnUrls = "";

    @Value("${app.interview.turn-username:}")
    private String turnUsername = "";

    @Value("${app.interview.turn-credential:}")
    private String turnCredential = "";

    @Value("${app.frontend.base-url:}")
    private String frontendBaseUrl = "";

    public InterviewScheduleService(
            InterviewRoundRepository roundRepository,
            InterviewSlotRepository slotRepository,
            InterviewScheduleRepository scheduleRepository,
            JobServiceClient jobServiceClient,
            RikkeiMeetClient rikkeiMeetClient,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this(
                roundRepository,
                slotRepository,
                scheduleRepository,
                null,
                null,
                jobServiceClient,
                rikkeiMeetClient,
                null,
                null,
                null,
                null,
                eventPublisher,
                clock);
    }

    public InterviewScheduleService(
            InterviewRoundRepository roundRepository,
            InterviewSlotRepository slotRepository,
            InterviewScheduleRepository scheduleRepository,
            RecruitmentRepository recruitmentRepository,
            RecruitmentStatusHistoryRepository historyRepository,
            JobServiceClient jobServiceClient,
            RikkeiMeetClient rikkeiMeetClient,
            NotificationClient notificationClient,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this(
                roundRepository,
                slotRepository,
                scheduleRepository,
                recruitmentRepository,
                historyRepository,
                jobServiceClient,
                rikkeiMeetClient,
                notificationClient,
                null,
                null,
                null,
                eventPublisher,
                clock);
    }

    public InterviewScheduleService(
            InterviewRoundRepository roundRepository,
            InterviewSlotRepository slotRepository,
            InterviewScheduleRepository scheduleRepository,
            RecruitmentRepository recruitmentRepository,
            RecruitmentStatusHistoryRepository historyRepository,
            JobServiceClient jobServiceClient,
            RikkeiMeetClient rikkeiMeetClient,
            NotificationClient notificationClient,
            AuthHrClient authHrClient,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this(
                roundRepository,
                slotRepository,
                scheduleRepository,
                recruitmentRepository,
                historyRepository,
                jobServiceClient,
                rikkeiMeetClient,
                notificationClient,
                authHrClient,
                null,
                null,
                eventPublisher,
                clock);
    }

    public InterviewScheduleService(
            InterviewRoundRepository roundRepository,
            InterviewSlotRepository slotRepository,
            InterviewScheduleRepository scheduleRepository,
            RecruitmentRepository recruitmentRepository,
            RecruitmentStatusHistoryRepository historyRepository,
            JobServiceClient jobServiceClient,
            RikkeiMeetClient rikkeiMeetClient,
            NotificationClient notificationClient,
            AuthHrClient authHrClient,
            InterviewRoomTokenService roomTokenService,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this(
                roundRepository,
                slotRepository,
                scheduleRepository,
                recruitmentRepository,
                historyRepository,
                jobServiceClient,
                rikkeiMeetClient,
                notificationClient,
                authHrClient,
                roomTokenService,
                null,
                eventPublisher,
                clock);
    }

    @Autowired
    public InterviewScheduleService(
            InterviewRoundRepository roundRepository,
            InterviewSlotRepository slotRepository,
            InterviewScheduleRepository scheduleRepository,
            RecruitmentRepository recruitmentRepository,
            RecruitmentStatusHistoryRepository historyRepository,
            JobServiceClient jobServiceClient,
            RikkeiMeetClient rikkeiMeetClient,
            NotificationClient notificationClient,
            AuthHrClient authHrClient,
            InterviewRoomTokenService roomTokenService,
            InterviewConfirmationEmailService confirmationEmailService,
            ApplicationEventPublisher eventPublisher,
            Clock clock) {
        this.roundRepository = roundRepository;
        this.slotRepository = slotRepository;
        this.scheduleRepository = scheduleRepository;
        this.recruitmentRepository = recruitmentRepository;
        this.historyRepository = historyRepository;
        this.jobServiceClient = jobServiceClient;
        this.rikkeiMeetClient = rikkeiMeetClient;
        this.notificationClient = notificationClient;
        this.authHrClient = authHrClient;
        this.roomTokenService = roomTokenService;
        this.confirmationEmailService = confirmationEmailService;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    public QuickScheduleResponse quickSchedule(
            QuickScheduleRequest request,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        if (actor == null || !"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR with a valid company can schedule interviews");
        }
        if (request == null || request.applicationId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "applicationId là bắt buộc", "INVALID_REQUEST");
        }
        if (request.roundId() == null && !StringUtils.hasText(request.roundName())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Vui lòng nhập tên vòng phỏng vấn", "ROUND_NAME_REQUIRED");
        }
        validateSlotInputs(request.slots());
        Instant now = Instant.now(clock);
        validateResponseDeadline(request.responseDeadline(), now);

        Recruitment precheck = runInTx(true, () -> {
            if (recruitmentRepository == null) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found");
            }
            Recruitment rec = recruitmentRepository.findById(request.applicationId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found"));
            rec.getCompany_id();
            rec.getJob_id();
            return rec;
        });
        JobServiceClient.JobDetails job = verifyHrOwnsRecruitment(precheck, actor, authorization, userId, userRole);
        JobServiceClient.ensureJobNotClosed(job);

        record QuickScheduleOutcome(
                QuickScheduleResponse response,
                SlotsProposedSnapshot notificationSnapshot,
                boolean createdNewRound,
                String interviewerEmail,
                String roundLabel,
                String candidateEmail,
                UUID roundId) {}

        QuickScheduleOutcome outcome = runInTx(false, () -> {
            Recruitment recruitment = recruitmentRepository.findByIdForUpdate(request.applicationId())
                    .or(() -> recruitmentRepository.findById(request.applicationId()))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Recruitment not found"));

            if (!StringUtils.hasText(recruitment.getCandidate_email())) {
                throw new ApiException(HttpStatus.CONFLICT, "Candidate email must be backfilled before scheduling");
            }

            RecruitmentStatus currentStatus = recruitment.getStatus();
            if (currentStatus == RecruitmentStatus.SUBMITTED) {
                advanceQuickScheduleStatus(
                        recruitment,
                        actor.id(),
                        RecruitmentStatus.SCREENING,
                        "Chuyển sang sàng lọc trước khi đặt lịch phỏng vấn");
                advanceQuickScheduleStatus(
                        recruitment,
                        actor.id(),
                        RecruitmentStatus.INTERVIEW,
                        "Chuyển sang phỏng vấn để gửi khung giờ cho ứng viên");
            } else if (currentStatus == RecruitmentStatus.SCREENING) {
                advanceQuickScheduleStatus(
                        recruitment,
                        actor.id(),
                        RecruitmentStatus.INTERVIEW,
                        "Chuyển sang phỏng vấn để gửi khung giờ cho ứng viên");
            } else if (currentStatus != RecruitmentStatus.INTERVIEW) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Chỉ có thể đặt lịch phỏng vấn cho đơn ở trạng thái SUBMITTED, SCREENING hoặc INTERVIEW",
                        "INVALID_STATUS");
            }

            InterviewRound round;
            boolean createdNewRound = false;
            if (request.roundId() != null) {
                round = roundRepository.findByIdForUpdate(request.roundId())
                        .or(() -> roundRepository.findById(request.roundId()))
                        .filter(r -> r.getRecruitment() != null
                                && request.applicationId().equals(r.getRecruitment().getId()))
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));
                if (round.getResult() != null && round.getResult() != InterviewRoundResult.PENDING) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "Vòng phỏng vấn này đã có kết quả đánh giá, không thể đề xuất thêm khung giờ",
                            "ROUND_ALREADY_SCORED");
                }
                if (scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                        round.getId(), InterviewScheduleStatus.SCHEDULED).isPresent()) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "This round already has a scheduled interview. Use reschedule to propose new slots.",
                            "ROUND_ALREADY_SCHEDULED");
                }
                ensureNoOverlapWithExistingOpenSlots(round.getId(), request.slots());
            } else {
                List<InterviewRound> existingRounds =
                        roundRepository.findByRecruitment_IdOrderByRoundNoAsc(request.applicationId());
                int nextRoundNo = existingRounds.stream()
                        .map(InterviewRound::getRoundNo)
                        .filter(Objects::nonNull)
                        .mapToInt(Integer::intValue)
                        .max()
                        .orElse(0) + 1;
                InterviewRound newRound = new InterviewRound();
                newRound.setRecruitment(recruitment);
                newRound.setRoundNo(nextRoundNo);
                newRound.setResult(InterviewRoundResult.PENDING);
                newRound.setName(request.roundName().trim());
                newRound.setInterviewerEmail(StringUtils.hasText(request.interviewerEmail())
                        ? request.interviewerEmail().trim() : null);
                round = roundRepository.save(newRound);
                createdNewRound = true;
                if (interviewMetricsService != null) {
                    interviewMetricsService.recordRoundCreated();
                }
            }

            ensureNoScheduleConflictsForSlots(round, request.slots());

            boolean hadPreviousExpiryWithoutPending = !round.isPendingInvitation()
                    && recruitment.getInterviewExpiredCount() > 0;
            if (!round.isPendingInvitation() || request.responseDeadline() != null) {
                round.setSlotsResponseDeadline(request.responseDeadline());
            }
            round.setPendingInvitation(true);
            round.setInvitedByUserId(actor.id());
            round = roundRepository.save(round);

            List<InterviewSlot> savedSlots = saveOpenSlots(round, request.slots());
            List<InterviewSlotResponse> slotResponses = savedSlots.stream()
                    .map(InterviewSlotResponse::from)
                    .toList();
            InterviewRoundSummary roundSummary = InterviewRoundSummary.from(round, slotResponses, null);

            SlotsProposedSnapshot snapshot = new SlotsProposedSnapshot(
                    round.getId(),
                    round.getRoundNo() != null ? round.getRoundNo() : 0,
                    round.getName(),
                    round.getSlotsResponseDeadline(),
                    recruitment.getId(),
                    recruitment.getUser_id(),
                    recruitment.getCandidate_email(),
                    savedSlots.size(),
                    hadPreviousExpiryWithoutPending,
                    false,
                    savedSlots.isEmpty() ? null : savedSlots.get(0).getId());
            String roundLabel = "Vòng " + round.getRoundNo() + " - " + round.getName();
            return new QuickScheduleOutcome(
                    new QuickScheduleResponse(
                            recruitment.getId(),
                            recruitment.getStatus(),
                            roundSummary,
                            slotResponses),
                    snapshot,
                    createdNewRound,
                    StringUtils.hasText(round.getInterviewerEmail()) ? round.getInterviewerEmail().trim() : null,
                    roundLabel,
                    recruitment.getCandidate_email(),
                    round.getId());
        });

        runAsync(() -> {
            notifyCandidateSlotsProposed(outcome.notificationSnapshot());
            if (outcome.createdNewRound()
                    && emailNotifier != null
                    && StringUtils.hasText(outcome.interviewerEmail())) {
                emailNotifier.sendInterviewerEmail(
                        outcome.interviewerEmail(),
                        "Bạn được phân công phỏng vấn: " + outcome.roundLabel(),
                        "Nhà tuyển dụng vừa phân công bạn làm người phỏng vấn cho " + outcome.roundLabel()
                                + (StringUtils.hasText(outcome.candidateEmail())
                                        ? " (Ứng viên: " + outcome.candidateEmail() + ")" : "")
                                + ".\nVui lòng theo dõi lịch phỏng vấn trên Rikkei Jobs.",
                        outcome.roundId());
            }
        });
        return outcome.response();
    }

    private void advanceQuickScheduleStatus(
            Recruitment recruitment,
            UUID actorId,
            RecruitmentStatus nextStatus,
            String note) {
        RecruitmentStatus previousStatus = recruitment.getStatus();
        recruitment.setStatus(nextStatus);
        recruitmentRepository.save(recruitment);
        if (historyRepository != null) {
            RecruitmentStatusHistory history = new RecruitmentStatusHistory();
            history.setRecruitment_id(recruitment.getId());
            history.setFrom_status(previousStatus);
            history.setTo_status(nextStatus);
            history.setActor_id(actorId);
            history.setNote(note);
            historyRepository.save(history);
        }
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new RecruitmentStatusChangedEvent(
                    recruitment.getId(),
                    recruitment.getCompany_id(),
                    recruitment.getUser_id(),
                    recruitment.getCandidate_email(),
                    previousStatus,
                    nextStatus,
                    true,
                    true));
        }
    }

    public List<InterviewSlotResponse> proposeSlots(
            UUID roundId,
            List<InterviewSlotInput> inputs,
            UserPrincipal actor,
            String authorization) {
        return proposeSlots(roundId, inputs, null, actor, authorization, null, null);
    }

    public List<InterviewSlotResponse> proposeSlots(
            UUID roundId,
            List<InterviewSlotInput> inputs,
            Instant responseDeadline,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        if (!"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR with a valid company can manage interview slots");
        }
        validateSlotInputs(inputs);
        Instant now = Instant.now(clock);
        validateResponseDeadline(responseDeadline, now);

        Recruitment roundRecruitment = runInTx(true, () -> {
            InterviewRound r = roundRepository.findById(roundId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));
            r.getRecruitment().getCompany_id();
            r.getRecruitment().getJob_id();
            return r.getRecruitment();
        });
        JobServiceClient.JobDetails job = verifyHrOwnsRecruitment(roundRecruitment, actor, authorization, userId, userRole);
        JobServiceClient.ensureJobNotClosed(job);

        record ProposeResult(
                SlotsProposedSnapshot notificationSnapshot,
                List<InterviewSlotResponse> responses) {}

        ProposeResult result = runInTx(false, () -> {
            InterviewRound round = roundRepository.findByIdForUpdate(roundId)
                    .or(() -> roundRepository.findById(roundId))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));
            ensureRecruitmentInInterview(round.getRecruitment());

            if (scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                    roundId, InterviewScheduleStatus.SCHEDULED).isPresent()) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "This round already has a scheduled interview. Use reschedule to propose new slots.",
                        "ROUND_ALREADY_SCHEDULED");
            }

            ensureNoOverlapWithExistingOpenSlots(roundId, inputs);
            ensureNoScheduleConflictsForSlots(round, inputs);

            boolean hadPreviousExpiryWithoutPending = !round.isPendingInvitation()
                    && round.getRecruitment().getInterviewExpiredCount() > 0;
            if (!round.isPendingInvitation() || responseDeadline != null) {
                round.setSlotsResponseDeadline(responseDeadline);
            }
            round.setPendingInvitation(true);
            round.setInvitedByUserId(actor.id());
            roundRepository.save(round);

            List<InterviewSlot> saved = saveOpenSlots(round, inputs);
            Recruitment rec = round.getRecruitment();
            SlotsProposedSnapshot snapshot = rec == null ? null : new SlotsProposedSnapshot(
                    round.getId(),
                    round.getRoundNo() != null ? round.getRoundNo() : 0,
                    round.getName(),
                    round.getSlotsResponseDeadline(),
                    rec.getId(),
                    rec.getUser_id(),
                    rec.getCandidate_email(),
                    saved.size(),
                    hadPreviousExpiryWithoutPending,
                    false,
                    saved.isEmpty() ? null : saved.get(0).getId());
            return new ProposeResult(
                    snapshot,
                    saved.stream().map(InterviewSlotResponse::from).toList());
        });

        runAsync(() -> notifyCandidateSlotsProposed(result.notificationSnapshot()));
        return result.responses();
    }

    @Transactional(readOnly = true)
    public List<InterviewSlotResponse> listRoundSlots(
            UUID roundId,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        InterviewRound round = roundRepository.findById(roundId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));
        if ("HR".equals(actor.role())) {
            verifyHrOwnsRecruitment(round.getRecruitment(), actor, authorization, userId, userRole);
        } else if (!"STAFF".equals(actor.role()) && !"ADMIN".equals(actor.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR, STAFF or ADMIN can view round slots");
        }
        return slotRepository.findByRound_IdOrderByStartAtAsc(roundId).stream()
                .map(InterviewSlotResponse::from)
                .toList();
    }

    public RescheduleResponse reschedule(
            UUID roundId,
            List<InterviewSlotInput> newInputs,
            UserPrincipal actor,
            String authorization) {
        return reschedule(roundId, newInputs, null, actor, authorization, null, null);
    }

    public RescheduleResponse reschedule(
            UUID roundId,
            List<InterviewSlotInput> newInputs,
            Instant responseDeadline,
            UserPrincipal actor,
            String authorization,
            String userId,
            String userRole) {
        if (!"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR with a valid company can manage interview slots");
        }
        Recruitment roundRecruitment = runInTx(true, () -> {
            InterviewRound r = roundRepository.findById(roundId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));
            r.getRecruitment().getCompany_id();
            r.getRecruitment().getJob_id();
            return r.getRecruitment();
        });
        JobServiceClient.JobDetails job = verifyHrOwnsRecruitment(roundRecruitment, actor, authorization, userId, userRole);
        JobServiceClient.ensureJobNotClosed(job);

        validateSlotInputs(newInputs);
        Instant now = Instant.now(clock);
        validateResponseDeadline(responseDeadline, now);

        record RescheduleOutcome(
                RescheduleResponse response,
                List<UUID> cancelledScheduleIds,
                SlotsProposedSnapshot notificationSnapshot,
                String interviewerEmail,
                String roundLabel,
                int createdSlotsCount,
                UUID roundId) {}

        RescheduleOutcome outcome = runInTx(false, () -> {
            InterviewRound round = roundRepository.findByIdForUpdate(roundId)
                    .or(() -> roundRepository.findById(roundId))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));
            ensureRecruitmentInInterview(round.getRecruitment());
            ensureNoScheduleConflictsForSlots(round, newInputs);

            List<InterviewSchedule> activeSchedules =
                    scheduleRepository.findByRound_IdAndStatus(roundId, InterviewScheduleStatus.SCHEDULED);
            List<UUID> cancelledScheduleIds = new ArrayList<>(activeSchedules.size());
            for (InterviewSchedule schedule : activeSchedules) {
                schedule.setStatus(InterviewScheduleStatus.CANCELLED);
                cancelledScheduleIds.add(schedule.getId());
            }
            if (!activeSchedules.isEmpty()) {
                scheduleRepository.saveAll(activeSchedules);
            }

            List<InterviewSlot> existingSlots = slotRepository.findByRound_IdOrderByStartAtAsc(roundId);
            int cancelledSlots = 0;
            for (InterviewSlot slot : existingSlots) {
                if (slot.getStatus() == InterviewSlotStatus.OPEN || slot.getStatus() == InterviewSlotStatus.PICKED) {
                    slot.setStatus(InterviewSlotStatus.CANCELLED);
                    cancelledSlots++;
                }
            }
            if (!existingSlots.isEmpty()) {
                slotRepository.saveAll(existingSlots);
            }

            boolean hadExpiredSlots = existingSlots.stream()
                    .anyMatch(slot -> slot.getStatus() == InterviewSlotStatus.EXPIRED);
            round.setScheduledAt(null);
            round.setSlotsResponseDeadline(responseDeadline);
            round.setPendingInvitation(true);
            round.setInvitedByUserId(actor.id());
            roundRepository.save(round);

            List<InterviewSlot> createdSlots = saveOpenSlots(round, newInputs);
            boolean reschedulingAfterExpiry = hadExpiredSlots || round.getRecruitment().getInterviewExpiredCount() > 0;
            int createdSlotsCount = createdSlots.size();
            String interviewerEmail = round.getInterviewerEmail();
            String roundLabel = "Vòng " + round.getRoundNo() + " - " + round.getName();
            Recruitment rec = round.getRecruitment();
            SlotsProposedSnapshot snapshot = rec == null ? null : new SlotsProposedSnapshot(
                    round.getId(),
                    round.getRoundNo() != null ? round.getRoundNo() : 0,
                    round.getName(),
                    round.getSlotsResponseDeadline(),
                    rec.getId(),
                    rec.getUser_id(),
                    rec.getCandidate_email(),
                    createdSlotsCount,
                    reschedulingAfterExpiry,
                    true,
                    createdSlots.isEmpty() ? null : createdSlots.get(0).getId());
            RescheduleResponse response = new RescheduleResponse(
                    roundId,
                    activeSchedules.size(),
                    cancelledSlots,
                    createdSlots.stream().map(InterviewSlotResponse::from).toList());
            return new RescheduleOutcome(
                    response,
                    cancelledScheduleIds,
                    snapshot,
                    interviewerEmail,
                    roundLabel,
                    createdSlotsCount,
                    round.getId());
        });

        if (signalingHandler != null && !outcome.cancelledScheduleIds().isEmpty()) {
            for (UUID sid : outcome.cancelledScheduleIds()) {
                try {
                    signalingHandler.closeRoom(sid, "Lịch phỏng vấn đã được dời lại");
                } catch (Exception ex) {
                    log.warn("Không thể đóng phòng phỏng vấn {}: {}", sid, ex.getMessage());
                }
            }
        }
        runAsync(() -> {
            notifyCandidateSlotsProposed(outcome.notificationSnapshot());
            if (!outcome.cancelledScheduleIds().isEmpty()
                    && emailNotifier != null
                    && StringUtils.hasText(outcome.interviewerEmail())) {
                emailNotifier.sendInterviewerEmail(
                        outcome.interviewerEmail(),
                        "Lịch phỏng vấn đã được dời lại: " + outcome.roundLabel(),
                        "Nhà tuyển dụng đã hủy lịch phỏng vấn cũ của " + outcome.roundLabel()
                                + " và gửi " + outcome.createdSlotsCount() + " khung giờ mới cho ứng viên chọn lại.",
                        outcome.roundId());
            }
        });
        return outcome.response();
    }

    @Transactional(readOnly = true)
    public List<CandidateInterviewResponse> listCandidateInterviews(UserPrincipal candidate) {
        if (!"CANDIDATE".equals(candidate.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only candidates can view their interviews");
        }
        List<InterviewRound> rounds = roundRepository.findByCandidateUserId(candidate.id());
        if (rounds.isEmpty()) {
            return List.of();
        }
        List<UUID> roundIds = rounds.stream().map(InterviewRound::getId).toList();
        Map<UUID, String> jobStatuses = jobServiceClient != null
                ? jobServiceClient.getJobStatusesBatch(rounds.stream()
                        .map(r -> r.getRecruitment() != null ? r.getRecruitment().getJob_id() : null)
                        .filter(java.util.Objects::nonNull)
                        .toList())
                : Map.of();

        Map<UUID, List<InterviewSlotResponse>> slotsByRound = new LinkedHashMap<>();
        for (InterviewSlot slot : slotRepository.findByRound_IdInOrderByStartAtAsc(roundIds)) {
            slotsByRound.computeIfAbsent(slot.getRound().getId(), k -> new ArrayList<>())
                    .add(InterviewSlotResponse.from(slot));
        }

        Map<UUID, InterviewScheduleResponse> scheduleByRound = new LinkedHashMap<>();
        for (InterviewSchedule schedule : scheduleRepository.findAllWithDetailsByRoundIds(roundIds)) {
            UUID rId = schedule.getRound().getId();
            if (!scheduleByRound.containsKey(rId)
                    || (schedule.getStatus() == InterviewScheduleStatus.SCHEDULED
                    && scheduleByRound.get(rId).status() != InterviewScheduleStatus.SCHEDULED)) {
                scheduleByRound.put(rId, InterviewScheduleResponse.from(schedule));
            }
        }

        List<CandidateInterviewResponse> results = new ArrayList<>();
        for (InterviewRound round : rounds) {
            List<InterviewSlotResponse> roundSlots = slotsByRound.getOrDefault(round.getId(), List.of());
            InterviewScheduleResponse schedule = scheduleByRound.get(round.getId());
            if (roundSlots.isEmpty() && schedule == null) {
                continue;
            }
            Recruitment recruitment = round.getRecruitment();
            results.add(new CandidateInterviewResponse(
                    round.getId(),
                    recruitment.getId(),
                    recruitment.getJob_id(),
                    recruitment.getCompany_id(),
                    round.getRoundNo(),
                    round.getName(),
                    round.getInterviewerEmail(),
                    round.getResult(),
                    round.getScore(),
                    round.getNote(),
                    recruitment.getStatus(),
                    round.getSlotsResponseDeadline(),
                    recruitment.getInterviewExpiredCount(),
                    roundSlots,
                    schedule,
                    jobStatuses.get(recruitment.getJob_id())));
        }
        return results;
    }

    public InterviewScheduleResponse pickSlot(
            UUID roundId,
            UUID slotId,
            UserPrincipal candidate,
            String authorization,
            String userId,
            String userRole) {
        try {
            if (!"CANDIDATE".equals(candidate.role())) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Only candidates can pick an interview slot");
            }

            record RoundJobInfo(
                    UUID jobId,
                    String interviewerEmail,
                    int roundNo,
                    String roundName) {}

            RoundJobInfo roundJobInfo = runInTx(true, () -> {
                InterviewRound round = roundRepository.findById(roundId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));
                Recruitment recruitment = round.getRecruitment();
                if (!candidate.id().equals(recruitment.getUser_id())) {
                    throw new ApiException(HttpStatus.NOT_FOUND, "Interview round not found");
                }
                if (recruitment.getStatus() != RecruitmentStatus.INTERVIEW) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "Chỉ có thể chọn khung giờ khi đơn ứng tuyển đang ở trạng thái INTERVIEW",
                            "RECRUITMENT_NOT_IN_INTERVIEW");
                }
                return new RoundJobInfo(
                        recruitment.getJob_id(),
                        round.getInterviewerEmail(),
                        round.getRoundNo(),
                        round.getName());
            });

            // M3-14: Fail-closed job status outside DB lock/transaction
            JobServiceClient.JobDetails job = null;
            if (jobServiceClient != null && roundJobInfo.jobId() != null) {
                job = jobServiceClient.getJobInternal(roundJobInfo.jobId());
                JobServiceClient.ensureJobNotClosed(job);
            }

            List<String> hrRecipients = resolveHrRecipients(
                    roundJobInfo.interviewerEmail(), roundJobInfo.jobId(), job);

            String roomTitle = "Phỏng vấn Vòng " + roundJobInfo.roundNo() + " - " + roundJobInfo.roundName();
            boolean internalMeet = rikkeiMeetClient.isInternalMode();
            Timer.Sample meetRoomSample = interviewMetricsService != null
                    ? interviewMetricsService.startMeetRoomTimer()
                    : null;
            String precreatedMeetUrl;
            if (internalMeet) {
                precreatedMeetUrl = "/interviews/room/pending";
            } else {
                record PickPrecheck(Instant slotStartAt, Instant slotEndAt) {}
                PickPrecheck precheck = runInTx(true, () -> {
                    InterviewRound round = roundRepository.findById(roundId)
                            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));
                    InterviewSlot chosenSlot = slotRepository.findByIdAndRound_Id(slotId, roundId)
                            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview slot not found"));
                    validatePickableSlot(round, chosenSlot);
                    ensureNoScheduleConflict(round, chosenSlot.getStartAt(), chosenSlot.getEndAt());
                    return new PickPrecheck(chosenSlot.getStartAt(), chosenSlot.getEndAt());
                });
                try {
                    precreatedMeetUrl = rikkeiMeetClient.createRoom(roomTitle, precheck.slotStartAt(), precheck.slotEndAt());
                    if (interviewMetricsService != null) {
                        interviewMetricsService.recordMeetRoomCreateSuccess(meetRoomSample);
                    }
                } catch (RuntimeException ex) {
                    if (interviewMetricsService != null) {
                        interviewMetricsService.recordMeetRoomCreateFailure(meetRoomSample);
                    }
                    String traceId = MDC.get("traceId");
                    log.error(
                            "Failed to create Rikkei Meet room: interviewId={}, slotId={}, traceId={}, error={}",
                            roundId,
                            slotId,
                            StringUtils.hasText(traceId) ? traceId : "-",
                            ex.getMessage(),
                            ex);
                    throw ex;
                }
            }

            record PickCommitOutcome(
                    HrSlotConfirmedSnapshot notificationSnapshot,
                    InterviewScheduleResponse response) {}

            PickCommitOutcome outcome = runInTx(false, () -> {
                InterviewRound round = roundRepository.findByIdForUpdate(roundId)
                        .or(() -> roundRepository.findById(roundId))
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview round not found"));
                Recruitment recruitment = round.getRecruitment();
                if (!candidate.id().equals(recruitment.getUser_id())) {
                    throw new ApiException(HttpStatus.NOT_FOUND, "Interview round not found");
                }
                if (recruitment.getStatus() != RecruitmentStatus.INTERVIEW) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "Chỉ có thể chọn khung giờ khi đơn ứng tuyển đang ở trạng thái INTERVIEW",
                            "RECRUITMENT_NOT_IN_INTERVIEW");
                }
                InterviewSlot chosenSlot = slotRepository.findByIdAndRound_Id(slotId, roundId)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview slot not found"));
                validatePickableSlot(round, chosenSlot);
                ensureNoScheduleConflict(round, chosenSlot.getStartAt(), chosenSlot.getEndAt());

                List<InterviewSlot> allSlots = slotRepository.findByRound_IdOrderByStartAtAsc(roundId);
                for (InterviewSlot slot : allSlots) {
                    if (slot.getId().equals(chosenSlot.getId())) {
                        slot.setStatus(InterviewSlotStatus.PICKED);
                    } else if (slot.getStatus() == InterviewSlotStatus.OPEN) {
                        slot.setStatus(InterviewSlotStatus.CANCELLED);
                    }
                }
                slotRepository.saveAll(allSlots);

                round.setPendingInvitation(false);
                round.setScheduledAt(LocalDateTime.ofInstant(chosenSlot.getStartAt(), ZoneOffset.UTC));
                roundRepository.save(round);

                InterviewSchedule schedule = new InterviewSchedule();
                schedule.setRound(round);
                schedule.setSlot(chosenSlot);
                schedule.setMeetUrl(precreatedMeetUrl);
                schedule.setStatus(InterviewScheduleStatus.SCHEDULED);
                InterviewSchedule savedSchedule;
                try {
                    savedSchedule = scheduleRepository.save(schedule);
                } catch (DataIntegrityViolationException ex) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "An interview schedule is already confirmed for this round or slot",
                            "ROUND_ALREADY_SCHEDULED");
                }
                String meetUrl = precreatedMeetUrl;
                if (internalMeet) {
                    try {
                        meetUrl = rikkeiMeetClient.buildInternalRoomPath(savedSchedule.getId());
                        savedSchedule.setMeetUrl(meetUrl);
                        savedSchedule = scheduleRepository.save(savedSchedule);
                        if (interviewMetricsService != null) {
                            interviewMetricsService.recordMeetRoomCreateSuccess(meetRoomSample);
                        }
                    } catch (RuntimeException ex) {
                        if (interviewMetricsService != null) {
                            interviewMetricsService.recordMeetRoomCreateFailure(meetRoomSample);
                        }
                        String traceId = MDC.get("traceId");
                        log.error(
                                "Failed to create Rikkei Meet room: interviewId={}, slotId={}, traceId={}, error={}",
                                savedSchedule.getId(),
                                slotId,
                                StringUtils.hasText(traceId) ? traceId : "-",
                                ex.getMessage(),
                                ex);
                        throw ex;
                    }
                }

                String externalMeetUrl = resolvePublicMeetUrl(meetUrl);
                String icsContent = IcsCalendarBuilder.buildInterviewInvite(
                        savedSchedule.getId(),
                        roomTitle,
                        "Phỏng vấn trực tuyến qua Rikkei Meet: " + externalMeetUrl,
                        externalMeetUrl,
                        chosenSlot.getStartAt(),
                        chosenSlot.getEndAt(),
                        Instant.now(clock));

                eventPublisher.publishEvent(new InterviewScheduledEvent(
                        savedSchedule.getId(),
                        round.getId(),
                        recruitment.getId(),
                        round.getName(),
                        recruitment.getCandidate_email(),
                        hrRecipients,
                        chosenSlot.getStartAt(),
                        chosenSlot.getEndAt(),
                        externalMeetUrl,
                        icsContent));

                HrSlotConfirmedSnapshot notificationSnapshot = new HrSlotConfirmedSnapshot(
                        round.getId(),
                        round.getRoundNo() != null ? round.getRoundNo() : 0,
                        round.getName(),
                        round.getInvitedByUserId(),
                        recruitment.getId(),
                        recruitment.getCompany_id(),
                        recruitment.getUser_id(),
                        recruitment.getCandidate_email(),
                        chosenSlot.getStartAt(),
                        chosenSlot.getEndAt(),
                        savedSchedule.getId());
                return new PickCommitOutcome(notificationSnapshot, InterviewScheduleResponse.from(savedSchedule));
            });

            runAsync(() -> notifyHrSlotConfirmed(outcome.notificationSnapshot()));

            if (interviewMetricsService != null) {
                interviewMetricsService.recordScheduleSuccess();
            }
            return outcome.response();
        } catch (RuntimeException ex) {
            if (interviewMetricsService != null) {
                interviewMetricsService.recordScheduleFailure();
            }
            throw ex;
        }
    }

    private void validatePickableSlot(InterviewRound round, InterviewSlot chosenSlot) {
        if (chosenSlot.getStatus() == InterviewSlotStatus.EXPIRED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Khung giờ phỏng vấn đã quá hạn phản hồi",
                    "SLOT_EXPIRED");
        }
        if (chosenSlot.getStatus() != InterviewSlotStatus.OPEN) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Interview slot is no longer available (status: " + chosenSlot.getStatus() + ")",
                    "SLOT_NOT_OPEN");
        }
        Instant now = Instant.now(clock);
        if (!chosenSlot.getStartAt().isAfter(now)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Khung giờ phỏng vấn đã qua thời gian bắt đầu và không thể chọn",
                    "SLOT_EXPIRED");
        }
        if (round.getSlotsResponseDeadline() != null && !round.getSlotsResponseDeadline().isAfter(now)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Lời mời chọn khung giờ phỏng vấn đã quá hạn phản hồi",
                    "SLOT_EXPIRED");
        }
        if (scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                round.getId(), InterviewScheduleStatus.SCHEDULED).isPresent()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "An interview schedule is already confirmed for this round",
                    "ROUND_ALREADY_SCHEDULED");
        }
    }

    public List<CompanyInterviewResponse> listCompanyInterviews(
            UserPrincipal actor,
            Instant from,
            Instant to) {
        if (!"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR with a valid company can view company interviews");
        }
        Instant effectiveFrom = from;
        Instant effectiveTo = to;
        if (effectiveFrom == null || effectiveTo == null) {
            LocalDateTime nowUtc = LocalDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
            LocalDateTime mondayStart = nowUtc.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .toLocalDate().atStartOfDay();
            effectiveFrom = effectiveFrom != null ? effectiveFrom : mondayStart.toInstant(ZoneOffset.UTC);
            effectiveTo = effectiveTo != null ? effectiveTo : mondayStart.plusDays(7).toInstant(ZoneOffset.UTC);
        }
        if (effectiveTo.isBefore(effectiveFrom)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "'to' must be after or equal to 'from'", "INVALID_DATE_RANGE");
        }

        Set<UUID> excludedJobIds = jobServiceClient != null
                ? jobServiceClient.findRestrictedPrivateJobIdsForHr(actor.companyId(), actor.id())
                : Set.of();

        final Instant rangeFrom = effectiveFrom;
        final Instant rangeTo = effectiveTo;
        List<CompanyInterviewResponse> items = runInTx(true, () -> scheduleRepository
                .findCompanySchedulesInRange(actor.companyId(), rangeFrom, rangeTo)
                .stream()
                .filter(s -> s.getRound() == null || s.getRound().getRecruitment() == null
                        || !excludedJobIds.contains(s.getRound().getRecruitment().getJob_id()))
                .map(CompanyInterviewResponse::from)
                .toList());
        return enrichCompanyInterviewsWithJobStatus(items);
    }

    public List<CompanyInterviewResponse> listCompanyInterviewHistory(
            UserPrincipal actor,
            InterviewRoundResult result,
            String q) {
        if (!"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only HR with a valid company can view interview history");
        }
        String keyword = StringUtils.hasText(q) ? q.trim().toLowerCase() : null;
        Set<UUID> excludedJobIds = jobServiceClient != null
                ? jobServiceClient.findRestrictedPrivateJobIdsForHr(actor.companyId(), actor.id())
                : Set.of();
        List<CompanyInterviewResponse> items = runInTx(true, () -> scheduleRepository
                .findCompanyHistoryByCompanyId(actor.companyId())
                .stream()
                .filter(s -> s.getStatus() != InterviewScheduleStatus.CANCELLED)
                .filter(s -> s.getRound() == null || s.getRound().getRecruitment() == null
                        || !excludedJobIds.contains(s.getRound().getRecruitment().getJob_id()))
                .filter(s -> result == null || s.getRound().getResult() == result)
                .filter(s -> {
                    if (keyword == null) return true;
                    String email = s.getRound().getRecruitment().getCandidate_email();
                    String roundName = s.getRound().getName();
                    String interviewer = s.getRound().getInterviewerEmail();
                    return (email != null && email.toLowerCase().contains(keyword))
                            || (roundName != null && roundName.toLowerCase().contains(keyword))
                            || (interviewer != null && interviewer.toLowerCase().contains(keyword));
                })
                .map(CompanyInterviewResponse::from)
                .toList());
        return enrichCompanyInterviewsWithJobStatus(items);
    }

    private List<CompanyInterviewResponse> enrichCompanyInterviewsWithJobStatus(List<CompanyInterviewResponse> items) {
        if (items.isEmpty() || jobServiceClient == null) {
            return items;
        }
        Map<UUID, String> statuses = jobServiceClient.getJobStatusesBatch(
                items.stream().map(CompanyInterviewResponse::jobId).filter(Objects::nonNull).distinct().toList());
        if (statuses == null || statuses.isEmpty()) {
            return items;
        }
        return items.stream()
                .map(item -> {
                    String jobStatus = item.jobId() != null ? statuses.get(item.jobId()) : null;
                    return jobStatus == null ? item : new CompanyInterviewResponse(
                            item.scheduleId(), item.roundId(), item.recruitmentId(), item.jobId(),
                            item.candidateId(), item.candidateEmail(), item.roundNo(), item.roundName(),
                            item.interviewerEmail(), item.startAt(), item.endAt(), item.meetUrl(),
                            item.status(), item.reminded24hAt(), item.reminded1hAt(), item.roundResult(),
                            item.roundScore(), item.roundNote(), item.recordingStatus(),
                            item.recordingDurationSeconds(), item.recordingSizeBytes(), item.recordedAt(),
                            item.roundScoreEditCount(), item.maxRoundScoreEdits(), item.roundScoreLocked(),
                            item.recruitmentStatus(), jobStatus);
                })
                .toList();
    }

    public List<CompanyInterviewInvitationResponse> listCompanyInterviewInvitations(
            UserPrincipal actor,
            InterviewInvitationStatus statusFilter,
            String searchQuery) {
        if (!"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Only HR with a valid company can view company interview invitations");
        }

        Set<UUID> excludedJobIds = jobServiceClient != null
                ? jobServiceClient.findRestrictedPrivateJobIdsForHr(actor.companyId(), actor.id())
                : Set.of();

        List<CompanyInterviewInvitationResponse> baseInvitations = runInTx(true, () -> {
            List<InterviewRound> rounds = roundRepository.findCompanyRoundsWithSlots(actor.companyId());
            if (rounds.isEmpty()) {
                return List.of();
            }
            if (!excludedJobIds.isEmpty()) {
                rounds = rounds.stream()
                        .filter(r -> r.getRecruitment() == null || !excludedJobIds.contains(r.getRecruitment().getJob_id()))
                        .toList();
                if (rounds.isEmpty()) {
                    return List.of();
                }
            }

            List<UUID> roundIds = rounds.stream().map(InterviewRound::getId).toList();
            Map<UUID, List<InterviewSlot>> slotsByRound = new LinkedHashMap<>();
            for (InterviewSlot slot : slotRepository.findByRound_IdInOrderByStartAtAsc(roundIds)) {
                slotsByRound.computeIfAbsent(slot.getRound().getId(), k -> new ArrayList<>()).add(slot);
            }

            Map<UUID, InterviewSchedule> bestScheduleByRound = new LinkedHashMap<>();
            for (InterviewSchedule schedule : scheduleRepository.findAllWithDetailsByRoundIds(roundIds)) {
                UUID roundId = schedule.getRound().getId();
                bestScheduleByRound.merge(roundId, schedule, this::pickPreferredSchedule);
            }

            Instant now = Instant.now(clock);
            String normalizedQuery = StringUtils.hasText(searchQuery)
                    ? searchQuery.trim().toLowerCase(Locale.ROOT)
                    : null;

            List<CompanyInterviewInvitationResponse> invitations = new ArrayList<>(rounds.size());
            for (InterviewRound round : rounds) {
                List<InterviewSlot> roundSlots = slotsByRound.getOrDefault(round.getId(), List.of());
                if (roundSlots.isEmpty()) {
                    continue;
                }
                CompanyInterviewInvitationResponse response = CompanyInterviewInvitationResponse.from(
                        round,
                        roundSlots,
                        bestScheduleByRound.get(round.getId()),
                        now);
                if (statusFilter != null && response.invitationStatus() != statusFilter) {
                    continue;
                }
                if (normalizedQuery != null && !matchesInvitationQuery(response, normalizedQuery)) {
                    continue;
                }
                invitations.add(response);
            }

            invitations.sort(Comparator.comparing(
                    CompanyInterviewInvitationResponse::sentAt,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            return invitations;
        });

        if (baseInvitations.isEmpty() || jobServiceClient == null) {
            return baseInvitations;
        }
        Map<UUID, String> jobStatuses = jobServiceClient.getJobStatusesBatch(
                baseInvitations.stream()
                        .map(CompanyInterviewInvitationResponse::jobId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList());
        if (jobStatuses == null || jobStatuses.isEmpty()) {
            return baseInvitations;
        }
        return baseInvitations.stream()
                .map(inv -> {
                    String jobStatus = inv.jobId() != null ? jobStatuses.get(inv.jobId()) : null;
                    return jobStatus == null ? inv : new CompanyInterviewInvitationResponse(
                            inv.roundId(), inv.recruitmentId(), inv.jobId(), inv.candidateId(),
                            inv.candidateEmail(), inv.applicationStatus(), inv.roundNo(), inv.roundName(),
                            inv.interviewerEmail(), inv.invitationStatus(), inv.sentAt(),
                            inv.slotsResponseDeadline(), inv.interviewExpiredCount(),
                            inv.totalSlotsCount(), inv.openSlotsCount(), inv.slots(),
                            inv.schedule(), jobStatus);
                })
                .toList();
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

    private InterviewSchedule pickPreferredSchedule(InterviewSchedule existing, InterviewSchedule candidate) {
        if (scheduleRank(candidate.getStatus()) > scheduleRank(existing.getStatus())) {
            return candidate;
        }
        return existing;
    }

    private int scheduleRank(InterviewScheduleStatus status) {
        return switch (status) {
            case SCHEDULED -> 3;
            case DONE -> 2;
            case CANCELLED -> 1;
        };
    }

    private boolean matchesInvitationQuery(CompanyInterviewInvitationResponse item, String normalizedQuery) {
        return (item.candidateEmail() != null
                && item.candidateEmail().toLowerCase(Locale.ROOT).contains(normalizedQuery))
                || (item.interviewerEmail() != null
                && item.interviewerEmail().toLowerCase(Locale.ROOT).contains(normalizedQuery))
                || (item.roundName() != null
                && item.roundName().toLowerCase(Locale.ROOT).contains(normalizedQuery));
    }

    private record ConfirmationDispatchPlan(
            InterviewSchedule schedule,
            UUID jobId,
            boolean eligible,
            String rawToken,
            String candidateEmail,
            String hrEmail,
            String roundLabel,
            String startDisplay,
            String endDisplay,
            String deadlineDisplay,
            String confirmUrl,
            String declineUrl
    ) {}

    public ReminderRunResult sendDueReminders() {
        Instant now = Instant.now(clock);
        Instant oneHourLater = now.plus(Duration.ofHours(1));
        Instant twentyFourHoursLater = now.plus(Duration.ofHours(24));

        List<ConfirmationDispatchPlan> due24hPlans = runInTx(true, () -> {
            List<InterviewSchedule> due24h = scheduleRepository.findDueFor24hReminder(oneHourLater, twentyFourHoursLater);
            List<ConfirmationDispatchPlan> plans = new ArrayList<>(due24h.size());
            for (InterviewSchedule schedule : due24h) {
                boolean eligible = confirmationEmailService != null
                        && schedule.getConfirmationSentAt() == null
                        && schedule.getConfirmationStatus() == InterviewConfirmationStatus.NOT_REQUIRED;
                InterviewSlot slot = schedule.getSlot();
                Instant deadline = slot != null ? slot.getStartAt().minus(Duration.ofHours(CONFIRMATION_DEADLINE_HOURS)) : null;
                if (eligible && (deadline == null || !deadline.isAfter(now))) {
                    eligible = false;
                }
                InterviewRound round = schedule.getRound();
                Recruitment recruitment = round != null ? round.getRecruitment() : null;
                UUID jobId = recruitment != null ? recruitment.getJob_id() : null;
                if (eligible) {
                    String rawToken = generateConfirmationToken();
                    String baseUrl = resolveFrontendBaseUrl();
                    String confirmUrl = baseUrl + "/interviews/confirm?token=" + rawToken + "&action=CONFIRM";
                    String declineUrl = baseUrl + "/interviews/confirm?token=" + rawToken + "&action=DECLINE";
                    String roundLabel = "Vòng " + round.getRoundNo() + " - " + round.getName();
                    String candidateEmail = recruitment != null ? recruitment.getCandidate_email() : null;
                    plans.add(new ConfirmationDispatchPlan(
                            schedule,
                            jobId,
                            true,
                            rawToken,
                            candidateEmail,
                            round.getInterviewerEmail(),
                            roundLabel,
                            VIETNAM_DATE_TIME_FORMAT.format(slot.getStartAt()),
                            VIETNAM_DATE_TIME_FORMAT.format(slot.getEndAt()),
                            VIETNAM_DATE_TIME_FORMAT.format(deadline),
                            confirmUrl,
                            declineUrl));
                } else {
                    plans.add(new ConfirmationDispatchPlan(schedule, jobId, false, null, null, null, null, null, null, null, null, null));
                }
            }
            return plans;
        });

        Set<UUID> closed24hJobIds = JobServiceClient.findClosedJobIds(
                jobServiceClient,
                due24hPlans.stream().map(ConfirmationDispatchPlan::jobId).filter(Objects::nonNull).toList());

        List<InterviewReminderEvent> eventsToPublish = new ArrayList<>();
        int sent24h = 0;

        for (ConfirmationDispatchPlan plan : due24hPlans) {
            if (plan.jobId() != null && closed24hJobIds.contains(plan.jobId())) {
                continue;
            }
            boolean confirmDispatched = true;
            if (plan.eligible()) {
                confirmDispatched = confirmationEmailService.sendConfirmationEmail(
                        plan.candidateEmail(),
                        plan.candidateEmail(),
                        plan.hrEmail(),
                        plan.roundLabel(),
                        "Vị trí ứng tuyển",
                        plan.startDisplay(),
                        plan.endDisplay(),
                        plan.deadlineDisplay(),
                        plan.confirmUrl(),
                        plan.declineUrl());
            }

            final boolean dispatched = confirmDispatched;
            InterviewReminderEvent event = runInTx(false, () -> {
                InterviewSchedule schedule = plan.schedule();
                if (!dispatched) {
                    return buildReminderEvent(schedule, "24 giờ", true, true);
                }
                if (plan.eligible()) {
                    schedule.setConfirmationTokenHash(hashConfirmationToken(plan.rawToken()));
                    schedule.setConfirmationStatus(InterviewConfirmationStatus.PENDING);
                    schedule.setConfirmationSentAt(now);
                }
                schedule.setReminded24hAt(now);
                scheduleRepository.save(schedule);
                boolean sentConfirmMail = confirmationEmailService != null
                        && schedule.getConfirmationStatus() == InterviewConfirmationStatus.PENDING;
                return buildReminderEvent(schedule, "24 giờ", false, sentConfirmMail);
            });

            if (event != null) {
                eventsToPublish.add(event);
            }
            if (confirmDispatched) {
                sent24h++;
            }
        }

        List<InterviewSchedule> due1hCandidates = runInTx(true, () -> {
            List<InterviewSchedule> list = scheduleRepository.findDueFor1hReminder(now, oneHourLater);
            for (InterviewSchedule s : list) {
                if (s.getRound() != null && s.getRound().getRecruitment() != null) {
                    s.getRound().getRecruitment().getJob_id();
                }
            }
            return list;
        });
        Set<UUID> closed1hJobIds = JobServiceClient.findClosedJobIds(
                jobServiceClient,
                due1hCandidates.stream()
                        .map(s -> s.getRound() != null && s.getRound().getRecruitment() != null
                                ? s.getRound().getRecruitment().getJob_id()
                                : null)
                        .filter(Objects::nonNull)
                        .toList());
        List<InterviewSchedule> activeDue1h = due1hCandidates.stream()
                .filter(s -> {
                    UUID jobId = s.getRound() != null && s.getRound().getRecruitment() != null
                            ? s.getRound().getRecruitment().getJob_id()
                            : null;
                    return jobId == null || !closed1hJobIds.contains(jobId);
                })
                .toList();

        List<InterviewReminderEvent> oneHourEvents = activeDue1h.isEmpty()
                ? List.of()
                : runInTx(false, () -> {
                    List<InterviewReminderEvent> events = new ArrayList<>(activeDue1h.size());
                    for (InterviewSchedule schedule : activeDue1h) {
                        schedule.setReminded1hAt(now);
                        scheduleRepository.save(schedule);
                        InterviewReminderEvent evt = buildReminderEvent(schedule, "1 giờ", false, false);
                        if (evt != null) {
                            events.add(evt);
                        }
                    }
                    return events;
                });
        int sent1h = oneHourEvents.size();
        eventsToPublish.addAll(oneHourEvents);

        for (InterviewReminderEvent evt : eventsToPublish) {
            eventPublisher.publishEvent(evt);
        }

        return new ReminderRunResult(sent24h, sent1h);
    }

    private InterviewReminderEvent buildReminderEvent(
            InterviewSchedule schedule,
            String milestone,
            boolean inAppOnly,
            boolean skipCandidateEmail) {
        InterviewRound round = schedule.getRound();
        Recruitment recruitment = round.getRecruitment();
        if (recruitment != null && (recruitment.getStatus() == RecruitmentStatus.WITHDRAWN
                || recruitment.getStatus() == RecruitmentStatus.REJECTED)) {
            return null;
        }
        InterviewSlot slot = schedule.getSlot();
        List<String> hrRecipients = StringUtils.hasText(round.getInterviewerEmail())
                ? List.of(round.getInterviewerEmail().trim())
                : List.of();
        return new InterviewReminderEvent(
                schedule.getId(),
                round.getId(),
                recruitment.getUser_id(),
                recruitment.getCompany_id(),
                round.getName(),
                milestone,
                recruitment.getCandidate_email(),
                hrRecipients,
                slot.getStartAt(),
                slot.getEndAt(),
                schedule.getMeetUrl(),
                inAppOnly,
                skipCandidateEmail);
    }

    private UUID resolveRecruitmentCompanyId(Recruitment recruitment, UserPrincipal actor) {
        if (recruitment.getCompany_id() != null) {
            return recruitment.getCompany_id();
        }
        var job = jobServiceClient.getJobInternal(recruitment.getJob_id());
        return job != null ? job.companyId() : null;
    }

    private JobServiceClient.JobDetails verifyHrOwnsRecruitment(Recruitment recruitment, UserPrincipal actor, String authorization, String userId, String userRole) {
        if (actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Only the job's HR can manage this recruitment");
        }
        JobServiceClient.JobDetails job = jobServiceClient != null
                ? jobServiceClient.getJobInternal(recruitment.getJob_id())
                : null;
        if (recruitment.getCompany_id() != null) {
            if (!actor.companyId().equals(recruitment.getCompany_id())) {
                throw new ApiException(HttpStatus.NOT_FOUND, "Interview round not found");
            }
            if (job != null) {
                JobServiceClient.verifyHrCanAccessJob(job, actor);
            }
            return job;
        }
        if (job == null || !actor.companyId().equals(job.companyId())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Interview round not found");
        }
        JobServiceClient.verifyHrCanAccessJob(job, actor);
        return job;
    }

    private void ensureJobNotClosed(Recruitment recruitment) {
        if (recruitment != null) {
            ensureJobNotClosed(recruitment.getJob_id());
        }
    }

    private void ensureJobNotClosed(UUID jobId) {
        JobServiceClient.JobDetails job = JobServiceClient.getJobInternalFailOpen(jobServiceClient, jobId);
        JobServiceClient.ensureJobNotClosed(job);
    }

    private void ensureRecruitmentInInterview(Recruitment recruitment) {
        if (recruitment.getStatus() != RecruitmentStatus.INTERVIEW) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Interview slots can only be proposed while recruitment is in INTERVIEW status",
                    "INVALID_STATUS");
        }
    }

    private void validateSlotInputs(List<InterviewSlotInput> inputs) {
        if (inputs == null || inputs.size() < MIN_SLOTS || inputs.size() > MAX_SLOTS) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Must propose between " + MIN_SLOTS + " and " + MAX_SLOTS + " interview slots",
                    "INVALID_SLOT_COUNT");
        }
        Instant now = Instant.now(clock);
        List<InterviewSlotInput> sorted = inputs.stream()
                .sorted(Comparator.comparing(
                        InterviewSlotInput::startAt,
                        Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();

        for (int i = 0; i < sorted.size(); i++) {
            InterviewSlotInput slot = sorted.get(i);
            if (slot == null || slot.startAt() == null || slot.endAt() == null) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Each slot must specify both startAt and endAt",
                        "INVALID_SLOT_TIME");
            }
            if (!slot.startAt().isAfter(now)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Interview slot startAt must be in the future",
                        "SLOT_IN_PAST");
            }
            if (!slot.endAt().isAfter(slot.startAt())) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Interview slot endAt must be after startAt",
                        "INVALID_SLOT_RANGE");
            }
            long durationMinutes = Duration.between(slot.startAt(), slot.endAt()).toMinutes();
            if (durationMinutes < MIN_DURATION_MINUTES) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Each interview slot must be at least 30 minutes long",
                        "SLOT_TOO_SHORT");
            }
            if (i > 0) {
                InterviewSlotInput prev = sorted.get(i - 1);
                if (prev.endAt().isAfter(slot.startAt())) {
                    throw new ApiException(
                            HttpStatus.BAD_REQUEST,
                            "Proposed interview slots must not overlap",
                            "OVERLAPPING_SLOTS");
                }
            }
        }
    }

    private List<InterviewSlot> saveOpenSlots(InterviewRound round, List<InterviewSlotInput> inputs) {
        List<InterviewSlot> entities = new ArrayList<>(inputs.size());
        for (InterviewSlotInput input : inputs) {
            InterviewSlot slot = new InterviewSlot();
            slot.setRound(round);
            slot.setStartAt(input.startAt());
            slot.setEndAt(input.endAt());
            slot.setStatus(InterviewSlotStatus.OPEN);
            entities.add(slot);
        }
        List<InterviewSlot> saved = slotRepository.saveAll(entities);
        saved.sort(Comparator.comparing(InterviewSlot::getStartAt));
        return saved;
    }

    private void ensureNoOverlapWithExistingOpenSlots(UUID roundId, List<InterviewSlotInput> inputs) {
        List<InterviewSlot> existingOpen = slotRepository.findByRound_IdAndStatus(roundId, InterviewSlotStatus.OPEN);
        if (existingOpen.isEmpty()) {
            return;
        }
        for (InterviewSlotInput candidateInput : inputs) {
            for (InterviewSlot existing : existingOpen) {
                if (existing.getStartAt().isBefore(candidateInput.endAt())
                        && existing.getEndAt().isAfter(candidateInput.startAt())) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "Khung giờ đề xuất bị trùng với khung giờ đang mở của vòng phỏng vấn này",
                            "SLOT_OVERLAP_EXISTING");
                }
            }
        }
    }

    private void ensureNoScheduleConflictsForSlots(InterviewRound round, List<InterviewSlotInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return;
        }
        if (inputs.size() == 1) {
            InterviewSlotInput single = inputs.get(0);
            ensureNoScheduleConflict(round, single.startAt(), single.endAt());
            return;
        }

        Instant minStart = inputs.stream()
                .map(InterviewSlotInput::startAt)
                .min(Instant::compareTo)
                .orElseThrow();
        Instant maxEnd = inputs.stream()
                .map(InterviewSlotInput::endAt)
                .max(Instant::compareTo)
                .orElseThrow();

        Recruitment recruitment = round.getRecruitment();
        List<InterviewSchedule> candidateConflicts = scheduleRepository.findConflictingCandidateSchedules(
                recruitment.getUser_id(), round.getId(), minStart, maxEnd);
        if (!candidateConflicts.isEmpty()) {
            for (InterviewSlotInput input : inputs) {
                for (InterviewSchedule conflict : candidateConflicts) {
                    if (conflict.getSlot() != null
                            && conflict.getSlot().getStartAt().isBefore(input.endAt())
                            && conflict.getSlot().getEndAt().isAfter(input.startAt())) {
                        throw new ApiException(
                                HttpStatus.CONFLICT,
                                "Khung giờ bị trùng với lịch phỏng vấn khác của ứng viên ("
                                        + conflict.getRound().getName() + ": "
                                        + formatConflictWindow(conflict.getSlot().getStartAt(), conflict.getSlot().getEndAt()) + ")",
                                "CANDIDATE_SCHEDULE_CONFLICT");
                    }
                }
            }
        }

        if (StringUtils.hasText(round.getInterviewerEmail())) {
            List<InterviewSchedule> interviewerConflicts = scheduleRepository.findConflictingInterviewerSchedules(
                    round.getInterviewerEmail().trim(), round.getId(), minStart, maxEnd);
            if (!interviewerConflicts.isEmpty()) {
                for (InterviewSlotInput input : inputs) {
                    for (InterviewSchedule conflict : interviewerConflicts) {
                        if (conflict.getSlot() == null
                                || !conflict.getSlot().getStartAt().isBefore(input.endAt())
                                || !conflict.getSlot().getEndAt().isAfter(input.startAt())) {
                            continue;
                        }
                        UUID conflictCompanyId = conflict.getRound() != null && conflict.getRound().getRecruitment() != null
                                ? conflict.getRound().getRecruitment().getCompany_id()
                                : null;
                        if (conflictCompanyId == null || !Objects.equals(conflictCompanyId, recruitment.getCompany_id())) {
                            throw new ApiException(
                                    HttpStatus.CONFLICT,
                                    "Người phỏng vấn (" + round.getInterviewerEmail().trim()
                                            + ") đã có lịch phỏng vấn trùng khung giờ ở công ty khác ("
                                            + conflict.getRound().getName() + ": "
                                            + formatConflictWindow(conflict.getSlot().getStartAt(), conflict.getSlot().getEndAt()) + ")",
                                    "INTERVIEWER_SCHEDULE_CONFLICT");
                        }
                    }
                }
            }
        }
    }

    private void ensureNoScheduleConflict(InterviewRound round, Instant startAt, Instant endAt) {
        Recruitment recruitment = round.getRecruitment();
        List<InterviewSchedule> candidateConflicts = scheduleRepository.findConflictingCandidateSchedules(
                recruitment.getUser_id(), round.getId(), startAt, endAt);
        if (!candidateConflicts.isEmpty()) {
            InterviewSchedule conflict = candidateConflicts.get(0);
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "Khung giờ bị trùng với lịch phỏng vấn khác của ứng viên ("
                            + conflict.getRound().getName() + ": "
                            + formatConflictWindow(conflict.getSlot().getStartAt(), conflict.getSlot().getEndAt()) + ")",
                    "CANDIDATE_SCHEDULE_CONFLICT");
        }

        if (StringUtils.hasText(round.getInterviewerEmail())) {
            List<InterviewSchedule> interviewerConflicts = scheduleRepository.findConflictingInterviewerSchedules(
                    round.getInterviewerEmail().trim(), round.getId(), startAt, endAt);
            for (InterviewSchedule conflict : interviewerConflicts) {
                UUID conflictCompanyId = conflict.getRound() != null && conflict.getRound().getRecruitment() != null
                        ? conflict.getRound().getRecruitment().getCompany_id()
                        : null;
                if (conflictCompanyId == null || !Objects.equals(conflictCompanyId, recruitment.getCompany_id())) {
                    throw new ApiException(
                            HttpStatus.CONFLICT,
                            "Người phỏng vấn (" + round.getInterviewerEmail().trim()
                                    + ") đã có lịch phỏng vấn trùng khung giờ ở công ty khác ("
                                    + conflict.getRound().getName() + ": "
                                    + formatConflictWindow(conflict.getSlot().getStartAt(), conflict.getSlot().getEndAt()) + ")",
                            "INTERVIEWER_SCHEDULE_CONFLICT");
                }
            }
        }
    }

    private String formatConflictWindow(Instant startAt, Instant endAt) {
        if (startAt == null && endAt == null) {
            return "";
        }
        java.time.ZoneId vnZone = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
        java.time.format.DateTimeFormatter dateTimeFmt =
                java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        java.time.format.DateTimeFormatter timeFmt =
                java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        if (startAt != null && endAt != null) {
            java.time.ZonedDateTime startVn = startAt.atZone(vnZone);
            java.time.ZonedDateTime endVn = endAt.atZone(vnZone);
            if (startVn.toLocalDate().equals(endVn.toLocalDate())) {
                return startVn.format(dateTimeFmt) + " - " + endVn.format(timeFmt) + " (GMT+7)";
            }
            return startVn.format(dateTimeFmt) + " - " + endVn.format(dateTimeFmt) + " (GMT+7)";
        }
        Instant only = startAt != null ? startAt : endAt;
        return only.atZone(vnZone).format(dateTimeFmt) + " (GMT+7)";
    }

    private List<String> resolveHrRecipients(
            String interviewerEmail,
            UUID jobId,
            JobServiceClient.JobDetails preloadedJob) {
        Set<String> emails = new LinkedHashSet<>();
        if (StringUtils.hasText(interviewerEmail)) {
            emails.add(interviewerEmail.trim());
        }
        try {
            var job = preloadedJob != null
                    ? preloadedJob
                    : (jobServiceClient != null && jobId != null ? jobServiceClient.getJobInternal(jobId) : null);
            if (job != null && job.hrEmails() != null) {
                for (String email : job.hrEmails()) {
                    if (StringUtils.hasText(email)) {
                        emails.add(email.trim());
                    }
                }
            }
        } catch (Exception ignored) {
            // Job service HR email lookup is best-effort when interviewer email is already recorded
        }
        return new ArrayList<>(emails);
    }

    public ExpirationRunResult expireOverdueInterviewInvitations() {
        List<InterviewRound> pendingRounds = runInTx(true, () -> {
            List<InterviewRound> rounds = roundRepository.findPendingInvitationRounds();
            for (InterviewRound round : rounds) {
                if (round.getRecruitment() != null) {
                    round.getRecruitment().getJob_id();
                }
            }
            return rounds;
        });
        Set<UUID> closedInvitationJobIds = JobServiceClient.findClosedJobIds(
                jobServiceClient,
                pendingRounds.stream()
                        .map(r -> r.getRecruitment() != null ? r.getRecruitment().getJob_id() : null)
                        .filter(Objects::nonNull)
                        .toList());
        List<InterviewRound> activePendingRounds = pendingRounds.stream()
                .filter(r -> r.getRecruitment() == null
                        || r.getRecruitment().getJob_id() == null
                        || !closedInvitationJobIds.contains(r.getRecruitment().getJob_id()))
                .toList();

        ExpirationRunResult invitationResult = activePendingRounds.isEmpty()
                ? new ExpirationRunResult(0, 0, 0)
                : runInTx(false, () -> syncOverdueInvitationsForRounds(activePendingRounds));

        Instant cutoff = Instant.now(clock).plus(Duration.ofHours(CONFIRMATION_DEADLINE_HOURS));
        List<InterviewSchedule> overdueSchedules = runInTx(true, () -> {
            List<InterviewSchedule> list = scheduleRepository.findUnconfirmedSchedulesStartingBefore(cutoff);
            for (InterviewSchedule schedule : list) {
                if (schedule.getRound() != null && schedule.getRound().getRecruitment() != null) {
                    schedule.getRound().getRecruitment().getJob_id();
                }
            }
            return list;
        });
        Set<UUID> closedAttendanceJobIds = JobServiceClient.findClosedJobIds(
                jobServiceClient,
                overdueSchedules.stream()
                        .map(s -> s.getRound() != null && s.getRound().getRecruitment() != null
                                ? s.getRound().getRecruitment().getJob_id()
                                : null)
                        .filter(Objects::nonNull)
                        .toList());
        List<InterviewSchedule> activeOverdueSchedules = overdueSchedules.stream()
                .filter(s -> {
                    UUID jobId = s.getRound() != null && s.getRound().getRecruitment() != null
                            ? s.getRound().getRecruitment().getJob_id()
                            : null;
                    return jobId == null || !closedAttendanceJobIds.contains(jobId);
                })
                .toList();

        int unconfirmedRejected = activeOverdueSchedules.isEmpty()
                ? 0
                : runInTx(false, () -> expireUnconfirmedAttendanceSchedules(activeOverdueSchedules));
        return new ExpirationRunResult(
                invitationResult.expiredSlotsCount(),
                invitationResult.expiredInvitationsCount(),
                invitationResult.autoRejectedCount() + unconfirmedRejected);
    }

    public InterviewConfirmationResponse confirmAttendance(String rawToken, String actionParam) {
        if (!StringUtils.hasText(rawToken)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Thiếu mã xác nhận lịch phỏng vấn");
        }
        String normalizedAction = actionParam == null ? "" : actionParam.trim().toUpperCase(Locale.ROOT);
        if (!"CONFIRM".equals(normalizedAction) && !"DECLINE".equals(normalizedAction)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Hành động xác nhận không hợp lệ (chỉ hỗ trợ CONFIRM hoặc DECLINE)");
        }

        String tokenHash = hashConfirmationToken(rawToken.trim());
        UUID jobId = runInTx(true, () -> {
            InterviewSchedule precheck = scheduleRepository.findByConfirmationTokenHash(tokenHash)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Liên kết xác nhận không hợp lệ hoặc đã hết hạn"));
            Recruitment rec = precheck.getRound() != null ? precheck.getRound().getRecruitment() : null;
            return rec != null ? rec.getJob_id() : null;
        });
        ensureJobNotClosed(jobId);

        record ConfirmAttendanceOutcome(
                InterviewConfirmationResponse response,
                AttendanceNotificationSnapshot notification) {}

        ConfirmAttendanceOutcome outcome = runInTx(false, () -> {
            InterviewSchedule schedule = scheduleRepository.findByConfirmationTokenHash(tokenHash)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Liên kết xác nhận không hợp lệ hoặc đã hết hạn"));

            InterviewRound round = schedule.getRound();
            InterviewSlot slot = schedule.getSlot();
            Recruitment recruitment = round.getRecruitment();
            String roundLabel = "Vòng " + round.getRoundNo() + " - " + round.getName();
            String jobTitle = "Vị trí ứng tuyển";
            Instant now = Instant.now(clock);
            Instant deadline = slot.getStartAt().minus(Duration.ofHours(CONFIRMATION_DEADLINE_HOURS));

            if ("CONFIRM".equals(normalizedAction) && schedule.getConfirmationStatus() == InterviewConfirmationStatus.CONFIRMED) {
                return new ConfirmAttendanceOutcome(new InterviewConfirmationResponse(
                        schedule.getId(),
                        schedule.getConfirmationStatus(),
                        roundLabel,
                        jobTitle,
                        slot.getStartAt(),
                        slot.getEndAt(),
                        resolvePublicMeetUrl(schedule.getMeetUrl()),
                        "Bạn đã xác nhận tham gia buổi phỏng vấn này trước đó."), null);
            }
            if ("DECLINE".equals(normalizedAction) && schedule.getConfirmationStatus() == InterviewConfirmationStatus.DECLINED) {
                return new ConfirmAttendanceOutcome(new InterviewConfirmationResponse(
                        schedule.getId(),
                        schedule.getConfirmationStatus(),
                        roundLabel,
                        jobTitle,
                        slot.getStartAt(),
                        slot.getEndAt(),
                        null,
                        "Bạn đã từ chối tham gia buổi phỏng vấn này trước đó."), null);
            }

            if (schedule.getConfirmationStatus() == InterviewConfirmationStatus.EXPIRED
                    || schedule.getStatus() != InterviewScheduleStatus.SCHEDULED
                    || !now.isBefore(deadline)) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "Đã quá thời hạn xác nhận (trước giờ phỏng vấn 2 tiếng) hoặc lịch phỏng vấn không còn hiệu lực.");
            }

            if ("CONFIRM".equals(normalizedAction)) {
                schedule.setConfirmationStatus(InterviewConfirmationStatus.CONFIRMED);
                schedule.setConfirmedAt(now);
                scheduleRepository.save(schedule);
                AttendanceNotificationSnapshot snapshot = recruitment == null ? null : new AttendanceNotificationSnapshot(
                        round.getId(),
                        round.getRoundNo() != null ? round.getRoundNo() : 0,
                        round.getName(),
                        round.getInvitedByUserId(),
                        recruitment.getId(),
                        recruitment.getCompany_id(),
                        recruitment.getUser_id(),
                        recruitment.getCandidate_email(),
                        schedule.getId(),
                        true,
                        roundLabel,
                        null,
                        null);
                return new ConfirmAttendanceOutcome(new InterviewConfirmationResponse(
                        schedule.getId(),
                        schedule.getConfirmationStatus(),
                        roundLabel,
                        jobTitle,
                        slot.getStartAt(),
                        slot.getEndAt(),
                        resolvePublicMeetUrl(schedule.getMeetUrl()),
                        "Xác nhận tham gia phỏng vấn thành công! Hẹn gặp bạn đúng giờ."), snapshot);
            }

            schedule.setConfirmationStatus(InterviewConfirmationStatus.DECLINED);
            schedule.setConfirmedAt(now);
            schedule.setStatus(InterviewScheduleStatus.CANCELLED);
            scheduleRepository.save(schedule);
            if (slot.getStatus() == InterviewSlotStatus.PICKED) {
                slot.setStatus(InterviewSlotStatus.EXPIRED);
                slotRepository.save(slot);
            }
            String declineCandidateMessage = "Bạn đã từ chối tham gia buổi phỏng vấn (" + roundLabel
                    + "). Đơn ứng tuyển đã chuyển sang trạng thái Từ chối.";
            boolean rejectedInDb = rejectRecruitmentForConfirmationDbOnly(
                    schedule,
                    "Ứng viên từ chối xác nhận tham gia phỏng vấn (" + roundLabel + ")");
            AttendanceNotificationSnapshot snapshot = recruitment == null ? null : new AttendanceNotificationSnapshot(
                    round.getId(),
                    round.getRoundNo() != null ? round.getRoundNo() : 0,
                    round.getName(),
                    round.getInvitedByUserId(),
                    recruitment.getId(),
                    recruitment.getCompany_id(),
                    recruitment.getUser_id(),
                    recruitment.getCandidate_email(),
                    schedule.getId(),
                    false,
                    roundLabel,
                    rejectedInDb ? declineCandidateMessage : null,
                    rejectedInDb ? "INTERVIEW_CONFIRMATION_DECLINED" : null);

            return new ConfirmAttendanceOutcome(new InterviewConfirmationResponse(
                    schedule.getId(),
                    schedule.getConfirmationStatus(),
                    roundLabel,
                    jobTitle,
                    slot.getStartAt(),
                    slot.getEndAt(),
                    null,
                    "Bạn đã xác nhận không thể tham gia buổi phỏng vấn. Đơn ứng tuyển đã được cập nhật."), snapshot);
        });

        if (outcome.notification() != null) {
            runAsync(() -> dispatchAttendanceNotifications(outcome.notification()));
        }
        return outcome.response();
    }

    private int expireUnconfirmedAttendanceSchedules(List<InterviewSchedule> overdueSchedules) {
        int rejectedCount = 0;

        for (InterviewSchedule schedule : overdueSchedules) {
            schedule.setConfirmationStatus(InterviewConfirmationStatus.EXPIRED);
            schedule.setStatus(InterviewScheduleStatus.CANCELLED);
            scheduleRepository.save(schedule);

            InterviewSlot slot = schedule.getSlot();
            if (slot != null && slot.getStatus() == InterviewSlotStatus.PICKED) {
                slot.setStatus(InterviewSlotStatus.EXPIRED);
                slotRepository.save(slot);
            }

            InterviewRound round = schedule.getRound();
            String roundLabel = round != null
                    ? "Vòng " + round.getRoundNo() + " - " + round.getName()
                    : "Phỏng vấn";
            if (rejectRecruitmentForConfirmation(
                    schedule,
                    "Tự động loại bỏ đơn do ứng viên không xác nhận tham gia phỏng vấn trước 2 giờ (" + roundLabel + ")",
                    "Bạn chưa xác nhận tham gia buổi phỏng vấn trước thời hạn 2 giờ (" + roundLabel
                            + "). Lịch phỏng vấn đã bị hủy và đơn ứng tuyển tự động chuyển sang trạng thái Từ chối.",
                    "INTERVIEW_CONFIRMATION_AUTO_REJECTED")) {
                rejectedCount++;
            }
        }
        return rejectedCount;
    }

    private boolean rejectRecruitmentForConfirmationDbOnly(
            InterviewSchedule schedule,
            String historyNote) {
        InterviewRound round = schedule.getRound();
        Recruitment recruitment = round != null ? round.getRecruitment() : null;
        if (recruitment == null || recruitment.getStatus() != RecruitmentStatus.INTERVIEW) {
            return false;
        }
        RecruitmentStatus previousStatus = recruitment.getStatus();
        recruitment.setStatus(RecruitmentStatus.REJECTED);
        if (recruitmentRepository != null) {
            recruitmentRepository.save(recruitment);
        }
        if (historyRepository != null) {
            RecruitmentStatusHistory history = new RecruitmentStatusHistory();
            history.setRecruitment_id(recruitment.getId());
            history.setFrom_status(previousStatus);
            history.setTo_status(RecruitmentStatus.REJECTED);
            history.setActor_id(recruitment.getUser_id());
            history.setNote(historyNote);
            historyRepository.save(history);
        }
        if (eventPublisher != null) {
            eventPublisher.publishEvent(new RecruitmentStatusChangedEvent(
                    recruitment.getId(),
                    recruitment.getCandidate_email(),
                    previousStatus,
                    RecruitmentStatus.REJECTED));
        }
        return true;
    }

    private void dispatchAttendanceNotifications(AttendanceNotificationSnapshot snapshot) {
        if (snapshot == null || notificationClient == null) {
            return;
        }
        if (StringUtils.hasText(snapshot.candidateRejectionMessage()) && snapshot.candidateUserId() != null) {
            notificationClient.sendNotification(
                    snapshot.candidateUserId(),
                    "CANDIDATE",
                    "APPLICATION_STATUS_CHANGED",
                    "Đơn ứng tuyển đã tự động bị từ chối",
                    snapshot.candidateRejectionMessage(),
                    "/candidate/recruitments",
                    Map.of(
                            "kind", snapshot.notificationKind(),
                            "recruitmentId", snapshot.recruitmentId().toString(),
                            "scheduleId", snapshot.scheduleId().toString()));
        }
        List<UUID> hrUserIds = resolveHrUserIds(snapshot.invitedByUserId(), snapshot.companyId());
        if (hrUserIds.isEmpty()) {
            return;
        }
        String candidateDisplay = StringUtils.hasText(snapshot.candidateEmail())
                ? snapshot.candidateEmail()
                : "Ứng viên";
        String title = snapshot.confirmed()
                ? "Ứng viên xác nhận tham gia phỏng vấn"
                : "Ứng viên từ chối tham gia phỏng vấn";
        String body = snapshot.confirmed()
                ? candidateDisplay + " đã xác nhận tham gia " + snapshot.roundLabel() + "."
                : candidateDisplay + " đã từ chối tham gia " + snapshot.roundLabel() + ". Đơn ứng tuyển đã tự động đóng.";
        String kind = snapshot.confirmed() ? "INTERVIEW_ATTENDANCE_CONFIRMED" : "INTERVIEW_ATTENDANCE_DECLINED";
        String keyPrefix = "interview-attendance:" + (snapshot.confirmed() ? "CONFIRM:" : "DECLINE:") + snapshot.scheduleId() + ":";
        Map<String, String> metadata = Map.of(
                "kind", kind,
                "scheduleId", snapshot.scheduleId().toString(),
                "roundId", snapshot.roundId().toString(),
                "recruitmentId", snapshot.recruitmentId().toString());
        if (hrUserIds.size() == 1) {
            UUID hrUserId = hrUserIds.get(0);
            notificationClient.sendNotification(
                    hrUserId,
                    "HR",
                    "INTERVIEW_SCHEDULED",
                    title,
                    body,
                    "/hr/interviews",
                    metadata,
                    keyPrefix + hrUserId);
        } else {
            List<NotificationClient.BatchNotificationItem> batch = hrUserIds.stream()
                    .map(hrUserId -> new NotificationClient.BatchNotificationItem(
                            hrUserId,
                            "HR",
                            "INTERVIEW_SCHEDULED",
                            title,
                            body,
                            "/hr/interviews",
                            metadata,
                            keyPrefix + hrUserId))
                    .toList();
            notificationClient.sendNotificationsBatch(batch);
        }
    }

    private boolean rejectRecruitmentForConfirmation(
            InterviewSchedule schedule,
            String historyNote,
            String notificationMessage,
            String notificationKind) {
        if (!rejectRecruitmentForConfirmationDbOnly(schedule, historyNote)) {
            return false;
        }
        InterviewRound round = schedule.getRound();
        Recruitment recruitment = round.getRecruitment();
        if (notificationClient != null) {
            notificationClient.sendNotification(
                    recruitment.getUser_id(),
                    "CANDIDATE",
                    "APPLICATION_STATUS_CHANGED",
                    "Đơn ứng tuyển đã tự động bị từ chối",
                    notificationMessage,
                    "/candidate/recruitments",
                    Map.of(
                            "kind", notificationKind,
                            "recruitmentId", recruitment.getId().toString(),
                            "scheduleId", schedule.getId().toString()));
            if (!"INTERVIEW_CONFIRMATION_DECLINED".equals(notificationKind)) {
                String candidateDisplay = StringUtils.hasText(recruitment.getCandidate_email())
                        ? recruitment.getCandidate_email()
                        : "Ứng viên";
                String roundLabel = "Vòng " + round.getRoundNo() + " - " + round.getName();
                notifyHrAutoRejected(
                        round,
                        recruitment,
                        schedule.getId(),
                        notificationKind,
                        "Đơn ứng tuyển tự động đóng do quá hạn xác nhận",
                        candidateDisplay + " đã quá hạn xác nhận tham gia " + roundLabel
                                + ". Lịch phỏng vấn và đơn ứng tuyển đã tự động đóng.",
                        "auto-reject-confirm:" + schedule.getId());
            }
        }
        return true;
    }

    private String generateConfirmationToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hashConfirmationToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    private String resolveFrontendBaseUrl() {
        if (StringUtils.hasText(frontendBaseUrl)) {
            return frontendBaseUrl.trim().replaceAll("/+$", "");
        }
        return "http://localhost:5173";
    }

    private ExpirationRunResult syncOverdueInvitationsForRounds(List<InterviewRound> rounds) {
        if (rounds == null || rounds.isEmpty()) {
            return new ExpirationRunResult(0, 0, 0);
        }
        List<InterviewRound> pendingRounds = rounds.stream()
                .filter(InterviewRound::isPendingInvitation)
                .toList();
        if (pendingRounds.isEmpty()) {
            return new ExpirationRunResult(0, 0, 0);
        }

        List<UUID> roundIds = pendingRounds.stream().map(InterviewRound::getId).toList();
        Map<UUID, List<InterviewSlot>> slotsByRound = new LinkedHashMap<>();
        for (InterviewSlot slot : slotRepository.findByRound_IdInOrderByStartAtAsc(roundIds)) {
            slotsByRound.computeIfAbsent(slot.getRound().getId(), k -> new ArrayList<>()).add(slot);
        }
        Map<UUID, InterviewSchedule> bestScheduleByRound = new LinkedHashMap<>();
        for (InterviewSchedule schedule : scheduleRepository.findAllWithDetailsByRoundIds(roundIds)) {
            bestScheduleByRound.merge(schedule.getRound().getId(), schedule, this::pickPreferredSchedule);
        }

        Instant now = Instant.now(clock);
        List<InterviewSlot> expiredSlotsToSave = new ArrayList<>();
        int expiredInvitationsCount = 0;
        int autoRejectedCount = 0;

        for (InterviewRound round : pendingRounds) {
            InterviewSchedule bestSchedule = bestScheduleByRound.get(round.getId());
            if (bestSchedule != null && (bestSchedule.getStatus() == InterviewScheduleStatus.SCHEDULED
                    || bestSchedule.getStatus() == InterviewScheduleStatus.DONE)) {
                roundRepository.claimPendingInvitationExpiration(round.getId());
                round.setPendingInvitation(false);
                continue;
            }

            List<InterviewSlot> roundSlots = slotsByRound.getOrDefault(round.getId(), List.of());
            boolean hasActiveOpenSlot = false;
            boolean hasAnyOpenOrExpired = false;

            for (InterviewSlot slot : roundSlots) {
                if (slot.getStatus() == InterviewSlotStatus.EXPIRED) {
                    hasAnyOpenOrExpired = true;
                } else if (slot.getStatus() == InterviewSlotStatus.OPEN) {
                    hasAnyOpenOrExpired = true;
                    if (CompanyInterviewInvitationResponse.isSlotValidOpen(
                            slot, round.getSlotsResponseDeadline(), now)) {
                        hasActiveOpenSlot = true;
                    } else {
                        slot.setStatus(InterviewSlotStatus.EXPIRED);
                        expiredSlotsToSave.add(slot);
                    }
                }
            }

            if (hasActiveOpenSlot || !hasAnyOpenOrExpired) {
                continue;
            }

            int claimed = roundRepository.claimPendingInvitationExpiration(round.getId());
            if (claimed > 0) {
                round.setPendingInvitation(false);
                expiredInvitationsCount++;
                if (handleInvitationWaveExpired(round)) {
                    autoRejectedCount++;
                }
            }
        }

        if (!expiredSlotsToSave.isEmpty()) {
            slotRepository.saveAll(expiredSlotsToSave);
        }
        return new ExpirationRunResult(expiredSlotsToSave.size(), expiredInvitationsCount, autoRejectedCount);
    }

    private boolean handleInvitationWaveExpired(InterviewRound round) {
        Recruitment recruitment = round.getRecruitment();
        if (recruitment == null) {
            return false;
        }
        int newExpiredCount = recruitment.getInterviewExpiredCount() + 1;
        recruitment.setInterviewExpiredCount(newExpiredCount);

        String roundLabel = "Vòng " + round.getRoundNo() + " - " + round.getName();
        boolean autoRejected = newExpiredCount >= MAX_EXPIRATIONS_BEFORE_AUTO_REJECT
                && recruitment.getStatus() == RecruitmentStatus.INTERVIEW;

        if (autoRejected) {
            RecruitmentStatus previousStatus = recruitment.getStatus();
            recruitment.setStatus(RecruitmentStatus.REJECTED);
            if (recruitmentRepository != null) {
                recruitmentRepository.save(recruitment);
            }
            if (historyRepository != null) {
                RecruitmentStatusHistory history = new RecruitmentStatusHistory();
                history.setRecruitment_id(recruitment.getId());
                history.setFrom_status(previousStatus);
                history.setTo_status(RecruitmentStatus.REJECTED);
                history.setActor_id(recruitment.getUser_id());
                history.setNote("Tự động từ chối đơn do quá hạn phản hồi lịch phỏng vấn "
                        + newExpiredCount + " lần");
                historyRepository.save(history);
            }
            eventPublisher.publishEvent(new RecruitmentStatusChangedEvent(
                    recruitment.getId(),
                    recruitment.getCandidate_email(),
                    previousStatus,
                    RecruitmentStatus.REJECTED));
            if (notificationClient != null) {
                notificationClient.sendNotification(
                        recruitment.getUser_id(),
                        "CANDIDATE",
                        "APPLICATION_STATUS_CHANGED",
                        "Đơn ứng tuyển đã tự động bị từ chối",
                        "Bạn đã quá hạn phản hồi lịch phỏng vấn " + newExpiredCount + "/"
                                + MAX_EXPIRATIONS_BEFORE_AUTO_REJECT + " lần (" + roundLabel
                                + "). Đơn ứng tuyển đã tự động chuyển sang trạng thái Từ chối.",
                        "/candidate/recruitments",
                        Map.of(
                                "kind", "INTERVIEW_INVITATION_AUTO_REJECTED",
                                "recruitmentId", recruitment.getId().toString(),
                                "roundId", round.getId().toString(),
                                "expiredCount", String.valueOf(newExpiredCount)));
                String candidateDisplay = StringUtils.hasText(recruitment.getCandidate_email())
                        ? recruitment.getCandidate_email()
                        : "Ứng viên";
                notifyHrAutoRejected(
                        round,
                        recruitment,
                        null,
                        "INTERVIEW_INVITATION_AUTO_REJECTED",
                        "Đơn ứng tuyển tự động đóng do quá hạn chọn lịch",
                        candidateDisplay + " đã quá hạn chọn khung giờ phỏng vấn " + newExpiredCount + "/"
                                + MAX_EXPIRATIONS_BEFORE_AUTO_REJECT + " lần (" + roundLabel
                                + "). Đơn ứng tuyển đã tự động đóng.",
                        "auto-reject-slot:" + round.getId() + ":" + newExpiredCount);
            }
            return true;
        }

        if (recruitmentRepository != null) {
            recruitmentRepository.save(recruitment);
        }
        if (notificationClient != null) {
            int remainingChances = Math.max(0, MAX_EXPIRATIONS_BEFORE_AUTO_REJECT - newExpiredCount);
            String warningSuffix = remainingChances > 0
                    ? " Còn " + remainingChances + " lần trước khi đơn tự động bị từ chối."
                    : "";
            notificationClient.sendNotification(
                    recruitment.getUser_id(),
                    "CANDIDATE",
                    "INTERVIEW_INVITATION",
                    "Lịch phỏng vấn đã quá hạn phản hồi (Lần " + newExpiredCount + "/"
                            + MAX_EXPIRATIONS_BEFORE_AUTO_REJECT + ")",
                    "Lời mời chọn khung giờ " + roundLabel
                            + " đã hết thời gian phản hồi. Vui lòng chờ nhà tuyển dụng gửi lại khung giờ mới."
                            + warningSuffix,
                    "/candidate/interviews",
                    Map.of(
                            "kind", "INTERVIEW_INVITATION_EXPIRED",
                            "recruitmentId", recruitment.getId().toString(),
                            "roundId", round.getId().toString(),
                            "expiredCount", String.valueOf(newExpiredCount)));

            List<UUID> hrUserIds = resolveHrUserIds(round, recruitment);
            if (!hrUserIds.isEmpty()) {
                String candidateDisplay = StringUtils.hasText(recruitment.getCandidate_email())
                        ? recruitment.getCandidate_email()
                        : "Ứng viên";
                Map<String, String> hrMeta = Map.of(
                        "kind", "INTERVIEW_INVITATION_EXPIRED",
                        "recruitmentId", recruitment.getId().toString(),
                        "roundId", round.getId().toString(),
                        "expiredCount", String.valueOf(newExpiredCount));
                for (UUID hrUserId : hrUserIds) {
                    notificationClient.sendNotification(
                            hrUserId,
                            "HR",
                            "INTERVIEW_INVITATION",
                            "Ứng viên quá hạn chọn lịch phỏng vấn (Lần " + newExpiredCount + "/"
                                    + MAX_EXPIRATIONS_BEFORE_AUTO_REJECT + ")",
                            candidateDisplay + " đã quá hạn chọn khung giờ cho " + roundLabel
                                    + ". Vui lòng đề xuất khung giờ mới để tiếp tục phỏng vấn.",
                            "/hr/interviews",
                            hrMeta,
                            "interview-wave-expired-hr:" + round.getId() + ":" + newExpiredCount + ":" + hrUserId);
                }
            }
        }
        return false;
    }

    private void validateResponseDeadline(Instant responseDeadline, Instant now) {
        if (responseDeadline != null && !responseDeadline.isAfter(now)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Hạn phản hồi chọn khung giờ phải ở trong tương lai",
                    "INVALID_RESPONSE_DEADLINE");
        }
    }

    private void notifyCandidateSlotsProposed(SlotsProposedSnapshot snapshot) {
        if (snapshot == null || notificationClient == null) {
            return;
        }
        String roundLabel = "Vòng " + snapshot.roundNo() + " - " + snapshot.roundName();
        String title = snapshot.isResendAfterExpiry()
                ? "Nhà tuyển dụng đã gửi lại khung giờ phỏng vấn mới"
                : snapshot.isReschedule()
                ? "Lịch phỏng vấn đã được cập nhật khung giờ mới"
                : "Lời mời chọn khung giờ phỏng vấn";
        String deadlineText = snapshot.slotsResponseDeadline() != null
                ? " Hạn chọn khung trước "
                        + VIETNAM_DATE_TIME_FORMAT.format(snapshot.slotsResponseDeadline()) + "."
                : "";
        String body = roundLabel + " vừa có " + snapshot.slotsCount() + " khung giờ đề xuất mới."
                + deadlineText + " Vui lòng truy cập Lịch phỏng vấn để chọn khung giờ phù hợp.";

        String idempotencyKey = snapshot.firstSlotId() != null
                ? "interview-slots-proposed:" + snapshot.roundId() + ":" + snapshot.firstSlotId()
                : null;
        notificationClient.sendNotification(
                snapshot.candidateUserId(),
                "CANDIDATE",
                "INTERVIEW_INVITATION",
                title,
                body,
                "/candidate/interviews",
                Map.of(
                        "kind", snapshot.isReschedule() ? "INTERVIEW_SLOTS_RESCHEDULED" : "INTERVIEW_SLOTS_PROPOSED",
                        "recruitmentId", snapshot.recruitmentId().toString(),
                        "roundId", snapshot.roundId().toString(),
                        "slotsCount", String.valueOf(snapshot.slotsCount())),
                idempotencyKey);
        if (emailNotifier != null && StringUtils.hasText(snapshot.candidateEmail())) {
            emailNotifier.sendSlotsProposedEmail(
                    snapshot.candidateEmail(),
                    title + ": " + roundLabel,
                    body,
                    snapshot.roundId());
        }
    }

    private void notifyHrSlotConfirmed(HrSlotConfirmedSnapshot snapshot) {
        if (snapshot == null || notificationClient == null) {
            return;
        }
        List<UUID> hrUserIds = resolveHrUserIds(snapshot.invitedByUserId(), snapshot.companyId());
        if (hrUserIds.isEmpty()) {
            return;
        }
        String candidateDisplay = StringUtils.hasText(snapshot.candidateEmail())
                ? snapshot.candidateEmail().trim()
                : "Ứng viên #" + snapshot.candidateUserId().toString().substring(0, 8);
        String roundLabel = "Vòng " + snapshot.roundNo() + " - " + snapshot.roundName();
        String startText = VIETNAM_DATE_TIME_FORMAT.format(snapshot.slotStartAt());
        String endText = VIETNAM_DATE_TIME_FORMAT.format(snapshot.slotEndAt());
        String body = candidateDisplay + " đã xác nhận lịch phỏng vấn " + roundLabel
                + " (" + startText + " - " + endText + "). Phòng Rikkei Meet đã sẵn sàng.";

        Map<String, String> metadata = Map.of(
                "kind", "INTERVIEW_SLOT_CONFIRMED",
                "scheduleId", snapshot.scheduleId().toString(),
                "roundId", snapshot.roundId().toString(),
                "recruitmentId", snapshot.recruitmentId().toString());

        if (hrUserIds.size() == 1) {
            UUID hrUserId = hrUserIds.get(0);
            notificationClient.sendNotification(
                    hrUserId,
                    "HR",
                    "INTERVIEW_SCHEDULED",
                    "Ứng viên đã xác nhận lịch phỏng vấn",
                    body,
                    "/hr/interviews",
                    metadata,
                    "interview-slot-confirmed:" + snapshot.scheduleId() + ":" + hrUserId);
        } else {
            List<NotificationClient.BatchNotificationItem> batch = hrUserIds.stream()
                    .map(hrUserId -> new NotificationClient.BatchNotificationItem(
                            hrUserId,
                            "HR",
                            "INTERVIEW_SCHEDULED",
                            "Ứng viên đã xác nhận lịch phỏng vấn",
                            body,
                            "/hr/interviews",
                            metadata,
                            "interview-slot-confirmed:" + snapshot.scheduleId() + ":" + hrUserId))
                    .toList();
            notificationClient.sendNotificationsBatch(batch);
        }
    }

    private void notifyHrAutoRejected(
            InterviewRound round,
            Recruitment recruitment,
            UUID scheduleId,
            String kind,
            String title,
            String body,
            String idempotencyPrefix) {
        if (notificationClient == null || round == null || recruitment == null) {
            return;
        }
        List<UUID> hrUserIds = resolveHrUserIds(round, recruitment);
        if (hrUserIds.isEmpty()) {
            return;
        }
        Map<String, String> metadata = scheduleId != null
                ? Map.of(
                        "kind", kind,
                        "recruitmentId", recruitment.getId().toString(),
                        "roundId", round.getId().toString(),
                        "scheduleId", scheduleId.toString())
                : Map.of(
                        "kind", kind,
                        "recruitmentId", recruitment.getId().toString(),
                        "roundId", round.getId().toString());
        if (hrUserIds.size() == 1) {
            UUID hrUserId = hrUserIds.get(0);
            notificationClient.sendNotification(
                    hrUserId,
                    "HR",
                    "APPLICATION_STATUS_CHANGED",
                    title,
                    body,
                    "/hr/applications/" + recruitment.getId(),
                    metadata,
                    idempotencyPrefix + ":" + hrUserId);
        } else {
            List<NotificationClient.BatchNotificationItem> batch = hrUserIds.stream()
                    .map(hrUserId -> new NotificationClient.BatchNotificationItem(
                            hrUserId,
                            "HR",
                            "APPLICATION_STATUS_CHANGED",
                            title,
                            body,
                            "/hr/applications/" + recruitment.getId(),
                            metadata,
                            idempotencyPrefix + ":" + hrUserId))
                    .toList();
            notificationClient.sendNotificationsBatch(batch);
        }
    }

    private List<UUID> resolveHrUserIds(InterviewRound round, Recruitment recruitment) {
        return resolveHrUserIds(round.getInvitedByUserId(), recruitment.getCompany_id());
    }

    private List<UUID> resolveHrUserIds(UUID invitedByUserId, UUID companyId) {
        if (invitedByUserId != null) {
            return List.of(invitedByUserId);
        }
        if (authHrClient != null && companyId != null) {
            return authHrClient.findActiveHrUserIdsByCompany(companyId);
        }
        return List.of();
    }

    private record RoomAccessSnapshot(
            UUID scheduleId,
            UUID roundId,
            UUID recruitmentId,
            UUID jobId,
            UUID companyId,
            Integer roundNo,
            String roundName,
            String candidateEmail,
            String interviewerEmail,
            Instant startAt,
            Instant endAt,
            InterviewScheduleStatus status,
            String roleInRoom,
            String displayName,
            String meetUrl) {}

    public InterviewRoomAccessResponse getRoomAccess(UUID scheduleId, UserPrincipal actor) {
        if (actor == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        RoomAccessSnapshot snapshot = runInTx(true, () -> {
            InterviewSchedule schedule = scheduleRepository.findWithDetailsById(scheduleId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview schedule not found"));
            if (schedule.getStatus() == InterviewScheduleStatus.CANCELLED) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Lịch phỏng vấn này đã bị hủy",
                        "INTERVIEW_CANCELLED");
            }
            if (schedule.getStatus() == InterviewScheduleStatus.DONE) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Buổi phỏng vấn này đã kết thúc",
                        "INTERVIEW_COMPLETED");
            }

            InterviewRound round = schedule.getRound();
            Recruitment recruitment = round.getRecruitment();
            if (recruitment != null && (recruitment.getStatus() == RecruitmentStatus.WITHDRAWN
                    || recruitment.getStatus() == RecruitmentStatus.REJECTED)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Đơn ứng tuyển đã kết thúc hoặc bị từ chối",
                        "RECRUITMENT_TERMINAL");
            }
            InterviewSlot slot = schedule.getSlot();

            String roleInRoom;
            String displayName;
            if ("CANDIDATE".equals(actor.role())) {
                if (!actor.id().equals(recruitment.getUser_id())) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập phòng phỏng vấn này");
                }
                roleInRoom = "PARTICIPANT";
                displayName = StringUtils.hasText(actor.email())
                        ? actor.email()
                        : (StringUtils.hasText(recruitment.getCandidate_email())
                                ? recruitment.getCandidate_email()
                                : "Ứng viên");
            } else if ("HR".equals(actor.role())) {
                UUID ownerCompanyId = recruitment.getCompany_id();
                if (ownerCompanyId != null && (actor.companyId() == null || !actor.companyId().equals(ownerCompanyId))) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập phòng phỏng vấn này");
                }
                roleInRoom = "HOST";
                displayName = StringUtils.hasText(actor.email())
                        ? actor.email()
                        : (StringUtils.hasText(round.getInterviewerEmail())
                                ? round.getInterviewerEmail()
                                : "Nhà tuyển dụng");
            } else {
                throw new ApiException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập phòng phỏng vấn này");
            }

            return new RoomAccessSnapshot(
                    schedule.getId(),
                    round.getId(),
                    recruitment.getId(),
                    recruitment.getJob_id(),
                    recruitment.getCompany_id(),
                    round.getRoundNo(),
                    round.getName(),
                    recruitment.getCandidate_email(),
                    round.getInterviewerEmail(),
                    slot.getStartAt(),
                    slot.getEndAt(),
                    schedule.getStatus(),
                    roleInRoom,
                    displayName,
                    schedule.getMeetUrl());
        });

        // External job-service checks stay outside DB transactions
        if ("HR".equals(actor.role())) {
            JobServiceClient.JobDetails job = JobServiceClient.getJobInternalFailOpen(jobServiceClient, snapshot.jobId());
            UUID ownerCompanyId = snapshot.companyId() != null ? snapshot.companyId() : (job != null ? job.companyId() : null);
            if (actor.companyId() == null || !actor.companyId().equals(ownerCompanyId)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Bạn không có quyền truy cập phòng phỏng vấn này");
            }
            if (job != null) {
                JobServiceClient.verifyHrCanAccessJob(job, actor);
                JobServiceClient.ensureJobNotClosed(job);
            }
        } else {
            ensureJobNotClosed(snapshot.jobId());
        }

        String roomToken = roomTokenService != null
                ? roomTokenService.issueRoomToken(snapshot.scheduleId(), actor.id(), snapshot.roleInRoom(), snapshot.displayName())
                : "";

        List<InterviewRoomAccessResponse.IceServerConfig> iceServers = buildIceServers();

        return new InterviewRoomAccessResponse(
                snapshot.scheduleId(),
                snapshot.roundId(),
                snapshot.recruitmentId(),
                snapshot.roundNo(),
                snapshot.roundName(),
                snapshot.candidateEmail(),
                snapshot.interviewerEmail(),
                snapshot.startAt(),
                snapshot.endAt(),
                snapshot.status(),
                snapshot.roleInRoom(),
                snapshot.displayName(),
                snapshot.meetUrl(),
                "/ws/interviews",
                roomToken,
                iceServers);
    }

    public InterviewScheduleResponse completeInterview(UUID scheduleId, UserPrincipal actor) {
        if (actor == null || !"HR".equals(actor.role()) || actor.companyId() == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Chỉ HR thuộc doanh nghiệp mới có thể kết thúc buổi phỏng vấn");
        }
        Recruitment recruitment = runInTx(true, () -> {
            InterviewSchedule s = scheduleRepository.findWithDetailsById(scheduleId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview schedule not found"));
            Recruitment r = s.getRound().getRecruitment();
            r.getCompany_id();
            r.getJob_id();
            return r;
        });
        verifyHrCanAccessInterviewRoom(recruitment, actor, "Bạn không có quyền thao tác trên phòng phỏng vấn này");
        ensureJobNotClosed(recruitment);

        InterviewScheduleResponse response = runInTx(false, () -> {
            InterviewSchedule schedule = scheduleRepository.findWithDetailsById(scheduleId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Interview schedule not found"));
            if (schedule.getStatus() == InterviewScheduleStatus.CANCELLED) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "Không thể kết thúc lịch phỏng vấn đã bị hủy",
                        "INTERVIEW_CANCELLED");
            }
            if (schedule.getStatus() != InterviewScheduleStatus.DONE) {
                schedule.setStatus(InterviewScheduleStatus.DONE);
                schedule = scheduleRepository.save(schedule);
            }
            return InterviewScheduleResponse.from(schedule);
        });
        if (signalingHandler != null) {
            signalingHandler.closeRoom(scheduleId, "Buổi phỏng vấn đã kết thúc");
        }
        return response;
    }

    private void verifyHrCanAccessInterviewRoom(Recruitment recruitment, UserPrincipal actor, String forbiddenMessage) {
        UUID ownerCompanyId = recruitment.getCompany_id();
        if (ownerCompanyId != null && (actor.companyId() == null || !actor.companyId().equals(ownerCompanyId))) {
            throw new ApiException(HttpStatus.FORBIDDEN, forbiddenMessage);
        }
        JobServiceClient.JobDetails job = (jobServiceClient != null && recruitment.getJob_id() != null)
                ? jobServiceClient.getJobInternal(recruitment.getJob_id())
                : null;
        if (ownerCompanyId == null) {
            ownerCompanyId = job != null ? job.companyId() : null;
        }
        if (actor.companyId() == null || !actor.companyId().equals(ownerCompanyId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, forbiddenMessage);
        }
        if (job != null) {
            JobServiceClient.verifyHrCanAccessJob(job, actor);
        }
    }

    private List<InterviewRoomAccessResponse.IceServerConfig> buildIceServers() {
        List<InterviewRoomAccessResponse.IceServerConfig> servers = new ArrayList<>();
        List<String> stuns = parseCsvUrls(stunUrls);
        if (stuns.isEmpty()) {
            stuns = List.of("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302");
        }
        servers.add(new InterviewRoomAccessResponse.IceServerConfig(stuns, null, null));

        List<String> turns = parseCsvUrls(turnUrls);
        if (!turns.isEmpty()) {
            servers.add(new InterviewRoomAccessResponse.IceServerConfig(
                    turns,
                    StringUtils.hasText(turnUsername) ? turnUsername.trim() : null,
                    StringUtils.hasText(turnCredential) ? turnCredential.trim() : null));
        }
        return servers;
    }

    private static List<String> parseCsvUrls(String raw) {
        if (!StringUtils.hasText(raw)) {
            return List.of();
        }
        return java.util.Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
    }

    private String resolvePublicMeetUrl(String meetUrl) {
        if (!StringUtils.hasText(meetUrl)) {
            return meetUrl;
        }
        if (meetUrl.startsWith("/") && StringUtils.hasText(frontendBaseUrl)) {
            String base = frontendBaseUrl.replaceAll("/+$", "");
            return base + meetUrl;
        }
        return meetUrl;
    }

    public record ReminderRunResult(int sent24hCount, int sent1hCount) {
    }

    public record ExpirationRunResult(int expiredSlotsCount, int expiredInvitationsCount, int autoRejectedCount) {
    }
}
