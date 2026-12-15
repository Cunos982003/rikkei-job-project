package com.example.recruitment_service.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import com.example.recruitment_service.dto.CreateInterviewRoundRequest;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.entity.InterviewSlot;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.InterviewSlotStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AiCareerServiceClient;
import com.example.recruitment_service.integration.AuthHrClient;
import com.example.recruitment_service.integration.CvServiceClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.integration.RikkeiMeetClient;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.repository.InterviewSlotRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.storage.CvSnapshotStorage;
import com.example.recruitment_service.service.InterviewScheduleService;
import com.example.recruitment_service.service.RecruitmentService;
import com.example.recruitment_service.service.RecruitmentTransitionPolicy;

class InterviewMetricsTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-14T08:00:00Z");

    private SimpleMeterRegistry meterRegistry;
    private InterviewMetricsService metricsService;

    private InterviewRoundRepository roundRepository;
    private InterviewSlotRepository slotRepository;
    private InterviewScheduleRepository scheduleRepository;
    private RecruitmentRepository recruitmentRepository;
    private RecruitmentStatusHistoryRepository historyRepository;
    private JobServiceClient jobServiceClient;
    private RikkeiMeetClient rikkeiMeetClient;
    private NotificationClient notificationClient;
    private AuthHrClient authHrClient;
    private ApplicationEventPublisher eventPublisher;

    private InterviewScheduleService interviewScheduleService;
    private RecruitmentService recruitmentService;

    private ListAppender<ILoggingEvent> logAppender;
    private Logger scheduleLogger;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        metricsService = new InterviewMetricsService(meterRegistry);

        roundRepository = mock(InterviewRoundRepository.class);
        slotRepository = mock(InterviewSlotRepository.class);
        scheduleRepository = mock(InterviewScheduleRepository.class);
        recruitmentRepository = mock(RecruitmentRepository.class);
        historyRepository = mock(RecruitmentStatusHistoryRepository.class);
        jobServiceClient = mock(JobServiceClient.class);
        rikkeiMeetClient = mock(RikkeiMeetClient.class);
        notificationClient = mock(NotificationClient.class);
        authHrClient = mock(AuthHrClient.class);
        eventPublisher = mock(ApplicationEventPublisher.class);

        interviewScheduleService = new InterviewScheduleService(
                roundRepository,
                slotRepository,
                scheduleRepository,
                recruitmentRepository,
                historyRepository,
                jobServiceClient,
                rikkeiMeetClient,
                notificationClient,
                authHrClient,
                eventPublisher,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
        interviewScheduleService.setInterviewMetricsService(metricsService);

        recruitmentService = new RecruitmentService(
                recruitmentRepository,
                historyRepository,
                roundRepository,
                slotRepository,
                scheduleRepository,
                null,
                null,
                new RecruitmentTransitionPolicy(),
                jobServiceClient,
                mock(AiCareerServiceClient.class),
                mock(CvServiceClient.class),
                mock(CvSnapshotStorage.class),
                eventPublisher,
                meterRegistry);
        recruitmentService.setInterviewMetricsService(metricsService);

        scheduleLogger = (Logger) LoggerFactory.getLogger(InterviewScheduleService.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        scheduleLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
        if (scheduleLogger != null && logAppender != null) {
            scheduleLogger.detachAppender(logAppender);
        }
    }

    @Test
    void createRound_incrementsInterviewRoundCreatedCounter() {
        UUID companyId = UUID.randomUUID();
        UUID recruitmentId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();
        UserPrincipal hr = new UserPrincipal(hrId, "HR", companyId, "hr@rikkeijobs.test");

        Recruitment recruitment = new Recruitment();
        recruitment.setId(recruitmentId);
        recruitment.setCompany_id(companyId);
        recruitment.setJob_id(UUID.randomUUID());
        recruitment.setUser_id(UUID.randomUUID());
        recruitment.setCandidate_email("candidate@rikkeijobs.test");
        recruitment.setStatus(RecruitmentStatus.INTERVIEW);

        when(recruitmentRepository.findById(recruitmentId)).thenReturn(Optional.of(recruitment));
        when(roundRepository.findByRecruitment_IdOrderByRoundNoAsc(recruitmentId)).thenReturn(List.of());
        when(roundRepository.save(any(InterviewRound.class))).thenAnswer(inv -> {
            InterviewRound r = inv.getArgument(0);
            r.setId(UUID.randomUUID());
            return r;
        });

        recruitmentService.createRound(
                recruitmentId,
                new CreateInterviewRoundRequest("Technical Round", "interviewer@rikkeijobs.test", null),
                hr,
                "Bearer token",
                hrId.toString(),
                "HR");

        Counter roundCounter = meterRegistry.find(InterviewMetricsService.METRIC_INTERVIEW_ROUND_CREATED).counter();
        assertNotNull(roundCounter);
        assertEquals(1.0, roundCounter.count());
    }

    @Test
    void pickSlot_recordsSuccessAndMeetFailureMetricsAndLogsTraceId() {
        UUID candidateId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID recruitmentId = UUID.randomUUID();
        UserPrincipal candidate = new UserPrincipal(candidateId, "CANDIDATE", null, "candidate@rikkeijobs.test");

        Recruitment recruitment = new Recruitment();
        recruitment.setId(recruitmentId);
        recruitment.setCompany_id(companyId);
        recruitment.setJob_id(jobId);
        recruitment.setUser_id(candidateId);
        recruitment.setCandidate_email("candidate@rikkeijobs.test");
        recruitment.setStatus(RecruitmentStatus.INTERVIEW);

        // --- Case 1: Successful schedule + Meet room creation ---
        UUID round1Id = UUID.randomUUID();
        UUID slot1Id = UUID.randomUUID();
        InterviewRound round1 = buildRound(round1Id, recruitment, 1, "Culture Fit");
        InterviewSlot slot1 = buildOpenSlot(slot1Id, round1, FIXED_NOW.plus(2, ChronoUnit.DAYS));

        when(roundRepository.findById(round1Id)).thenReturn(Optional.of(round1));
        when(slotRepository.findByIdAndRound_Id(slot1Id, round1Id)).thenReturn(Optional.of(slot1));
        when(slotRepository.findByRound_IdOrderByStartAtAsc(round1Id)).thenReturn(List.of(slot1));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(eq(round1Id), any()))
                .thenReturn(Optional.empty());
        when(rikkeiMeetClient.isInternalMode()).thenReturn(false);
        when(rikkeiMeetClient.createRoom(any(), any(), any())).thenReturn("https://meet.rikkei.test/room-1");
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> {
            InterviewSchedule s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(UUID.randomUUID());
            }
            return s;
        });
        when(jobServiceClient.getJob(eq(jobId), any(), any()))
                .thenReturn(new JobServiceClient.JobDetails("APPROVED", FIXED_NOW.plus(30, ChronoUnit.DAYS), companyId, List.of("hr@rikkeijobs.test")));
        when(authHrClient.findActiveHrUserIdsByCompany(companyId)).thenReturn(List.of());

        interviewScheduleService.pickSlot(round1Id, slot1Id, candidate, "Bearer token", candidateId.toString(), "CANDIDATE");

        Counter scheduleSuccess = meterRegistry.find(InterviewMetricsService.METRIC_INTERVIEW_SCHEDULE)
                .tag("result", InterviewMetricsService.RESULT_SUCCESS).counter();
        Counter meetSuccess = meterRegistry.find(InterviewMetricsService.METRIC_MEET_ROOM_CREATE)
                .tag("result", InterviewMetricsService.RESULT_SUCCESS).counter();
        Timer meetSuccessTimer = meterRegistry.find(InterviewMetricsService.METRIC_MEET_ROOM_CREATE_DURATION)
                .tag("result", InterviewMetricsService.RESULT_SUCCESS).timer();

        assertNotNull(scheduleSuccess);
        assertNotNull(meetSuccess);
        assertNotNull(meetSuccessTimer);
        assertEquals(1.0, scheduleSuccess.count());
        assertEquals(1.0, meetSuccess.count());
        assertEquals(1L, meetSuccessTimer.count());
        assertEquals(1.0, metricsService.getScheduleSuccessRate(), 0.0001);

        // --- Case 2: Simulated Rikkei Meet failure ---
        UUID round2Id = UUID.randomUUID();
        UUID slot2Id = UUID.randomUUID();
        InterviewRound round2 = buildRound(round2Id, recruitment, 2, "Technical");
        InterviewSlot slot2 = buildOpenSlot(slot2Id, round2, FIXED_NOW.plus(3, ChronoUnit.DAYS));

        when(roundRepository.findById(round2Id)).thenReturn(Optional.of(round2));
        when(slotRepository.findByIdAndRound_Id(slot2Id, round2Id)).thenReturn(Optional.of(slot2));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(eq(round2Id), any()))
                .thenReturn(Optional.empty());
        when(rikkeiMeetClient.createRoom(any(), any(), any())).thenThrow(
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Meet service unavailable", "SERVICE_UNAVAILABLE"));

        String expectedTraceId = "trace-rec02-99887766";
        MDC.put("traceId", expectedTraceId);

        assertThrows(ApiException.class, () -> interviewScheduleService.pickSlot(
                round2Id, slot2Id, candidate, "Bearer token", candidateId.toString(), "CANDIDATE"));

        Counter scheduleFailure = meterRegistry.find(InterviewMetricsService.METRIC_INTERVIEW_SCHEDULE)
                .tag("result", InterviewMetricsService.RESULT_FAILURE).counter();
        Counter meetFailure = meterRegistry.find(InterviewMetricsService.METRIC_MEET_ROOM_CREATE)
                .tag("result", InterviewMetricsService.RESULT_FAILURE).counter();
        Timer meetFailureTimer = meterRegistry.find(InterviewMetricsService.METRIC_MEET_ROOM_CREATE_DURATION)
                .tag("result", InterviewMetricsService.RESULT_FAILURE).timer();

        assertNotNull(scheduleFailure);
        assertNotNull(meetFailure);
        assertNotNull(meetFailureTimer);
        assertEquals(1.0, scheduleFailure.count());
        assertEquals(1.0, meetFailure.count());
        assertEquals(1L, meetFailureTimer.count());
        assertEquals(0.5, metricsService.getScheduleSuccessRate(), 0.0001);

        boolean hasErrorLogWithIds = logAppender.list.stream()
                .anyMatch(event -> event.getLevel() == Level.ERROR
                        && event.getFormattedMessage().contains("interviewId=" + round2Id)
                        && event.getFormattedMessage().contains("traceId=" + expectedTraceId));
        assertTrue(hasErrorLogWithIds, "Expected ERROR log containing both interviewId and traceId");
    }

    private InterviewRound buildRound(UUID id, Recruitment recruitment, int roundNo, String name) {
        InterviewRound round = new InterviewRound();
        round.setId(id);
        round.setRecruitment(recruitment);
        round.setRoundNo(roundNo);
        round.setName(name);
        round.setResult(InterviewRoundResult.PENDING);
        round.setInterviewerEmail("interviewer@rikkeijobs.test");
        return round;
    }

    private InterviewSlot buildOpenSlot(UUID id, InterviewRound round, Instant startAt) {
        InterviewSlot slot = new InterviewSlot();
        slot.setId(id);
        slot.setRound(round);
        slot.setStartAt(startAt);
        slot.setEndAt(startAt.plus(1, ChronoUnit.HOURS));
        slot.setStatus(InterviewSlotStatus.OPEN);
        return slot;
    }
}
