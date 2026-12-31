package com.example.recruitment_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;

import com.example.recruitment_service.dto.InterviewConfirmationResponse;
import com.example.recruitment_service.dto.InterviewRoomAccessResponse;
import com.example.recruitment_service.dto.InterviewScheduleResponse;
import com.example.recruitment_service.dto.InterviewSlotInput;
import com.example.recruitment_service.dto.QuickScheduleRequest;
import com.example.recruitment_service.dto.QuickScheduleResponse;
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
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.repository.InterviewSlotRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.InterviewRoomTokenService;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.RecruitmentStatusChangedEvent;

class InterviewScheduleServiceTest {
    private static final Instant FIXED_NOW = Instant.parse("2026-11-18T10:00:00Z");
    private static final UUID COMPANY_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID CANDIDATE_ID = UUID.fromString("ed854c07-f3eb-48f1-a186-4e7135f54645");
    private static final UUID OTHER_CANDIDATE_ID = UUID.fromString("797c5663-386b-4e96-9112-6d3e414b4449");
    private static final UUID HR_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa1");
    private static final UUID JOB_ID = UUID.fromString("d0000000-0000-4000-8000-000000000001");
    private static final UUID RECRUITMENT_ID = UUID.fromString("77060000-0000-4000-8000-000000000001");
    private static final UUID ROUND_ID = UUID.fromString("77062000-0000-4000-8000-000000000001");

    private InterviewRoundRepository roundRepository;
    private InterviewSlotRepository slotRepository;
    private InterviewScheduleRepository scheduleRepository;
    private RecruitmentRepository recruitmentRepository;
    private RecruitmentStatusHistoryRepository historyRepository;
    private JobServiceClient jobServiceClient;
    private RikkeiMeetClient rikkeiMeetClient;
    private NotificationClient notificationClient;
    private AuthHrClient authHrClient;
    private InterviewRoomTokenService roomTokenService;
    private InterviewConfirmationEmailService confirmationEmailService;
    private ApplicationEventPublisher eventPublisher;
    private InterviewScheduleService service;

    private UserPrincipal hrActor;
    private UserPrincipal candidateActor;

    @BeforeEach
    void setUp() {
        roundRepository = mock(InterviewRoundRepository.class);
        slotRepository = mock(InterviewSlotRepository.class);
        scheduleRepository = mock(InterviewScheduleRepository.class);
        recruitmentRepository = mock(RecruitmentRepository.class);
        historyRepository = mock(RecruitmentStatusHistoryRepository.class);
        jobServiceClient = mock(JobServiceClient.class);
        rikkeiMeetClient = mock(RikkeiMeetClient.class);
        notificationClient = mock(NotificationClient.class);
        authHrClient = mock(AuthHrClient.class);
        confirmationEmailService = mock(InterviewConfirmationEmailService.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        Clock clock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        roomTokenService = new InterviewRoomTokenService(
                "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
                clock);

        service = new InterviewScheduleService(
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
                confirmationEmailService,
                eventPublisher,
                clock);

        hrActor = new UserPrincipal(HR_ID, "HR", COMPANY_ID, "hr1@rikkeijobs.test");
        candidateActor = new UserPrincipal(CANDIDATE_ID, "CANDIDATE", null, "candidate1@rikkeijobs.test");
    }

    @Test
    void proposeSlots_rejectsPastSlotWith400() {
        InterviewRound round = sampleRound();
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));

        List<InterviewSlotInput> pastSlots = List.of(
                new InterviewSlotInput(FIXED_NOW.minus(1, ChronoUnit.HOURS), FIXED_NOW.plus(1, ChronoUnit.HOURS)));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.proposeSlots(ROUND_ID, pastSlots, FIXED_NOW.plus(12, ChronoUnit.HOURS), hrActor, "Bearer tok", HR_ID.toString(), "HR"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("SLOT_IN_PAST", ex.getCode());
    }

    @Test
    void proposeSlots_rejectsDurationShorterThan30MinutesWith400() {
        InterviewRound round = sampleRound();
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));

        List<InterviewSlotInput> shortSlots = List.of(
                new InterviewSlotInput(
                        FIXED_NOW.plus(2, ChronoUnit.HOURS),
                        FIXED_NOW.plus(2, ChronoUnit.HOURS).plus(29, ChronoUnit.MINUTES)));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.proposeSlots(ROUND_ID, shortSlots, FIXED_NOW.plus(12, ChronoUnit.HOURS), hrActor, "Bearer tok", HR_ID.toString(), "HR"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("SLOT_TOO_SHORT", ex.getCode());
    }

    @Test
    void proposeSlots_rejectsMoreThanFiveSlotsWith400() {
        InterviewRound round = sampleRound();
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));

        List<InterviewSlotInput> sixSlots = List.of(
                slotInput(2, 3), slotInput(4, 5), slotInput(6, 7),
                slotInput(8, 9), slotInput(10, 11), slotInput(12, 13));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.proposeSlots(ROUND_ID, sixSlots, FIXED_NOW.plus(12, ChronoUnit.HOURS), hrActor, "Bearer tok", HR_ID.toString(), "HR"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("INVALID_SLOT_COUNT", ex.getCode());
    }

    @Test
    void proposeSlots_savesValidOpenSlots() {
        InterviewRound round = sampleRound();
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(slotRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<InterviewSlot> list = inv.getArgument(0);
            for (InterviewSlot s : list) {
                if (s.getId() == null) s.setId(UUID.randomUUID());
            }
            return list;
        });

        var result = service.proposeSlots(ROUND_ID, List.of(slotInput(2, 3), slotInput(5, 6)), FIXED_NOW.plus(12, ChronoUnit.HOURS), hrActor, "Bearer tok", HR_ID.toString(), "HR");
        assertEquals(2, result.size());
        assertEquals(InterviewSlotStatus.OPEN, result.get(0).status());
        assertEquals(InterviewSlotStatus.OPEN, result.get(1).status());
    }

    @Test
    void pickSlot_createsMeetRoomCancelsOtherSlotsAndPublishesEmailWithIcs() {
        InterviewRound round = sampleRound();
        InterviewSlot slot1 = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        InterviewSlot slot2 = sampleSlot(round, FIXED_NOW.plus(48, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(slot1.getId(), ROUND_ID)).thenReturn(Optional.of(slot1));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(rikkeiMeetClient.createRoom(anyString(), eq(slot1.getStartAt()), eq(slot1.getEndAt())))
                .thenReturn("https://meet.rikkei.edu.vn/room-abc123");
        when(slotRepository.findByRound_IdOrderByStartAtAsc(ROUND_ID)).thenReturn(List.of(slot1, slot2));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> {
            InterviewSchedule s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });

        var response = service.pickSlot(ROUND_ID, slot1.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE");

        assertEquals("https://meet.rikkei.edu.vn/room-abc123", response.meetUrl());
        assertEquals(InterviewScheduleStatus.SCHEDULED, response.status());
        assertEquals(InterviewSlotStatus.PICKED, slot1.getStatus());
        assertEquals(InterviewSlotStatus.CANCELLED, slot2.getStatus());
        assertNotNull(round.getScheduledAt());

        ArgumentCaptor<InterviewScheduledEvent> eventCaptor = ArgumentCaptor.forClass(InterviewScheduledEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        InterviewScheduledEvent published = eventCaptor.getValue();
        assertEquals("candidate1@rikkeijobs.test", published.candidateEmail());
        assertTrue(published.hrRecipients().contains("mentor1@rikkeijobs.test"));
        assertTrue(published.icsContent().contains("BEGIN:VCALENDAR"));
        assertTrue(published.icsContent().contains("https://meet.rikkei.edu.vn/room-abc123"));
    }

    @Test
    void pickSlot_rejectsCancelledSlotWith409() {
        InterviewRound round = sampleRound();
        InterviewSlot cancelledSlot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.CANCELLED);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(cancelledSlot.getId(), ROUND_ID)).thenReturn(Optional.of(cancelledSlot));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.pickSlot(ROUND_ID, cancelledSlot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("SLOT_NOT_OPEN", ex.getCode());
        verify(rikkeiMeetClient, never()).createRoom(anyString(), any(), any());
    }

    @Test
    void pickSlot_rejectsOtherCandidateWith404() {
        InterviewRound round = sampleRound();
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        UserPrincipal otherCandidate = new UserPrincipal(OTHER_CANDIDATE_ID, "CANDIDATE", null, "candidate2@rikkeijobs.test");

        ApiException ex = assertThrows(ApiException.class,
                () -> service.pickSlot(ROUND_ID, UUID.randomUUID(), otherCandidate, "Bearer tok", OTHER_CANDIDATE_ID.toString(), "CANDIDATE"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void reschedule_cancelsOldScheduleAndSlotsAndCreatesNewOpenSlots() {
        InterviewRound round = sampleRound();
        InterviewSlot oldSlot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule oldSchedule = new InterviewSchedule();
        oldSchedule.setId(UUID.randomUUID());
        oldSchedule.setRound(round);
        oldSchedule.setSlot(oldSlot);
        oldSchedule.setMeetUrl("https://meet.rikkei.edu.vn/room-old");
        oldSchedule.setStatus(InterviewScheduleStatus.SCHEDULED);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(scheduleRepository.findByRound_IdAndStatus(ROUND_ID, InterviewScheduleStatus.SCHEDULED))
                .thenReturn(List.of(oldSchedule));
        when(slotRepository.findByRound_IdOrderByStartAtAsc(ROUND_ID)).thenReturn(List.of(oldSlot));
        when(slotRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<InterviewSlot> list = inv.getArgument(0);
            for (InterviewSlot s : list) {
                if (s.getId() == null) s.setId(UUID.randomUUID());
            }
            return list;
        });

        var result = service.reschedule(ROUND_ID, List.of(slotInput(72, 73)), FIXED_NOW.plus(12, ChronoUnit.HOURS), hrActor, "Bearer tok", HR_ID.toString(), "HR");

        assertEquals(1, result.cancelledSchedulesCount());
        assertEquals(1, result.cancelledSlotsCount());
        assertEquals(InterviewScheduleStatus.CANCELLED, oldSchedule.getStatus());
        assertEquals(InterviewSlotStatus.CANCELLED, oldSlot.getStatus());
        assertNull(round.getScheduledAt());
        assertEquals(1, result.slots().size());
        assertEquals(InterviewSlotStatus.OPEN, result.slots().get(0).status());
    }

    @Test
    void sendDueReminders_sendsExactlyOneReminderForOneHourAwayAndDoesNotDuplicateOnRerun() {
        InterviewRound round = sampleRound();
        InterviewSlot slotIn45Min = sampleSlot(round, FIXED_NOW.plus(45, ChronoUnit.MINUTES), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setRound(round);
        schedule.setSlot(slotIn45Min);
        schedule.setMeetUrl("https://meet.rikkei.edu.vn/room-1h");
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);

        // First run: 24h window empty, 1h window returns schedule (reminded1hAt == null)
        when(scheduleRepository.findDueFor24hReminder(any(), any())).thenReturn(List.of());
        when(scheduleRepository.findDueFor1hReminder(any(), any()))
                .thenReturn(List.of(schedule))
                .thenReturn(List.of()); // second run: reminded1hAt is already set

        var firstRun = service.sendDueReminders();
        assertEquals(0, firstRun.sent24hCount());
        assertEquals(1, firstRun.sent1hCount());
        assertEquals(FIXED_NOW, schedule.getReminded1hAt());
        assertNull(schedule.getReminded24hAt());

        var secondRun = service.sendDueReminders();
        assertEquals(0, secondRun.sent24hCount());
        assertEquals(0, secondRun.sent1hCount());

        verify(eventPublisher, times(1)).publishEvent(any(InterviewReminderEvent.class));
    }

    @Test
    void listCompanyInterviews_returnsScheduledItemsInRange() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(10, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setMeetUrl("https://meet.rikkei.edu.vn/room-week");
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);

        Instant from = FIXED_NOW;
        Instant to = FIXED_NOW.plus(7, ChronoUnit.DAYS);
        when(scheduleRepository.findCompanySchedulesInRange(COMPANY_ID, from, to)).thenReturn(List.of(schedule));

        var items = service.listCompanyInterviews(hrActor, from, to);
        assertEquals(1, items.size());
        assertEquals("https://meet.rikkei.edu.vn/room-week", items.get(0).meetUrl());
        assertEquals("candidate1@rikkeijobs.test", items.get(0).candidateEmail());
    }

    @Test
    void pickSlot_rejectsCandidateScheduleConflictWith409() {
        InterviewRound round = sampleRound();
        InterviewSlot chosenSlot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        InterviewRound otherRound = sampleRound();
        otherRound.setId(UUID.randomUUID());
        otherRound.setName("Other Interview Round");
        InterviewSlot otherSlot = sampleSlot(otherRound, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule existingSchedule = new InterviewSchedule();
        existingSchedule.setId(UUID.randomUUID());
        existingSchedule.setRound(otherRound);
        existingSchedule.setSlot(otherSlot);
        existingSchedule.setStatus(InterviewScheduleStatus.SCHEDULED);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(chosenSlot.getId(), ROUND_ID)).thenReturn(Optional.of(chosenSlot));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(scheduleRepository.findConflictingCandidateSchedules(
                CANDIDATE_ID, ROUND_ID, chosenSlot.getStartAt(), chosenSlot.getEndAt()))
                .thenReturn(List.of(existingSchedule));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.pickSlot(ROUND_ID, chosenSlot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("CANDIDATE_SCHEDULE_CONFLICT", ex.getCode());
        verify(rikkeiMeetClient, never()).createRoom(anyString(), any(), any());
    }

    @Test
    void pickSlot_rejectsInterviewerScheduleConflictWith409() {
        InterviewRound round = sampleRound();
        InterviewSlot chosenSlot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        InterviewRound otherRound = sampleRound();
        otherRound.setId(UUID.randomUUID());
        otherRound.getRecruitment().setCompany_id(UUID.randomUUID());
        otherRound.setName("Another Company Interview");
        InterviewSlot otherSlot = sampleSlot(otherRound, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule interviewerSchedule = new InterviewSchedule();
        interviewerSchedule.setId(UUID.randomUUID());
        interviewerSchedule.setRound(otherRound);
        interviewerSchedule.setSlot(otherSlot);
        interviewerSchedule.setStatus(InterviewScheduleStatus.SCHEDULED);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(chosenSlot.getId(), ROUND_ID)).thenReturn(Optional.of(chosenSlot));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(scheduleRepository.findConflictingCandidateSchedules(
                CANDIDATE_ID, ROUND_ID, chosenSlot.getStartAt(), chosenSlot.getEndAt()))
                .thenReturn(List.of());
        when(scheduleRepository.findConflictingInterviewerSchedules(
                "mentor1@rikkeijobs.test", ROUND_ID, chosenSlot.getStartAt(), chosenSlot.getEndAt()))
                .thenReturn(List.of(interviewerSchedule));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.pickSlot(ROUND_ID, chosenSlot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("INTERVIEWER_SCHEDULE_CONFLICT", ex.getCode());
        verify(rikkeiMeetClient, never()).createRoom(anyString(), any(), any());
    }

    @Test
    void proposeSlots_rejectsOverlapWithExistingOpenSlotWith409() {
        InterviewRound round = sampleRound();
        InterviewSlot existingOpen = sampleSlot(round, FIXED_NOW.plus(2, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(slotRepository.findByRound_IdAndStatus(ROUND_ID, InterviewSlotStatus.OPEN))
                .thenReturn(List.of(existingOpen));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.proposeSlots(ROUND_ID, List.of(slotInput(2, 3)), FIXED_NOW.plus(12, ChronoUnit.HOURS), hrActor, "Bearer tok", HR_ID.toString(), "HR"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("SLOT_OVERLAP_EXISTING", ex.getCode());
    }

    @Test
    void listCompanyInterviewInvitations_groupsByRoundDerivesStatusesAndSortsByLatestSent() {
        InterviewRound pendingRound = sampleRound();
        pendingRound.setId(UUID.randomUUID());
        pendingRound.setRoundNo(1);
        pendingRound.setName("Vòng 1 - Pending");
        InterviewSlot pendingSlot1 = sampleSlot(pendingRound, FIXED_NOW.plus(12, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        pendingSlot1.setCreatedAt(FIXED_NOW.minus(6, ChronoUnit.HOURS));
        InterviewSlot pendingSlot2 = sampleSlot(pendingRound, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        pendingSlot2.setCreatedAt(FIXED_NOW.minus(6, ChronoUnit.HOURS));

        InterviewRound expiredRound = sampleRound();
        expiredRound.setId(UUID.randomUUID());
        expiredRound.setRoundNo(2);
        expiredRound.setName("Vòng 2 - Expired");
        InterviewSlot expiredSlot = sampleSlot(expiredRound, FIXED_NOW.minus(2, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        expiredSlot.setCreatedAt(FIXED_NOW.minus(48, ChronoUnit.HOURS));

        InterviewRound scheduledRound = sampleRound();
        scheduledRound.setId(UUID.randomUUID());
        scheduledRound.setRoundNo(1);
        scheduledRound.setName("Vòng 1 - Scheduled");
        InterviewSlot pickedSlot = sampleSlot(scheduledRound, FIXED_NOW.plus(30, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        pickedSlot.setCreatedAt(FIXED_NOW.minus(1, ChronoUnit.HOURS));
        InterviewSchedule activeSchedule = new InterviewSchedule();
        activeSchedule.setId(UUID.randomUUID());
        activeSchedule.setRound(scheduledRound);
        activeSchedule.setSlot(pickedSlot);
        activeSchedule.setMeetUrl("https://meet.rikkei.edu.vn/room-active");
        activeSchedule.setStatus(InterviewScheduleStatus.SCHEDULED);

        InterviewRound cancelledRound = sampleRound();
        cancelledRound.setId(UUID.randomUUID());
        cancelledRound.setRoundNo(1);
        cancelledRound.setName("Vòng 1 - Cancelled");
        InterviewSlot cancelledSlot = sampleSlot(cancelledRound, FIXED_NOW.plus(36, ChronoUnit.HOURS), InterviewSlotStatus.CANCELLED);
        cancelledSlot.setCreatedAt(FIXED_NOW.minus(72, ChronoUnit.HOURS));
        InterviewSchedule cancelledSchedule = new InterviewSchedule();
        cancelledSchedule.setId(UUID.randomUUID());
        cancelledSchedule.setRound(cancelledRound);
        cancelledSchedule.setSlot(cancelledSlot);
        cancelledSchedule.setMeetUrl("https://meet.rikkei.edu.vn/room-cancelled");
        cancelledSchedule.setStatus(InterviewScheduleStatus.CANCELLED);

        List<InterviewRound> rounds = List.of(pendingRound, expiredRound, scheduledRound, cancelledRound);
        List<UUID> roundIds = rounds.stream().map(InterviewRound::getId).toList();
        when(roundRepository.findCompanyRoundsWithSlots(COMPANY_ID)).thenReturn(rounds);
        when(slotRepository.findByRound_IdInOrderByStartAtAsc(roundIds))
                .thenReturn(List.of(pendingSlot1, pendingSlot2, expiredSlot, pickedSlot, cancelledSlot));
        when(scheduleRepository.findAllWithDetailsByRoundIds(roundIds))
                .thenReturn(List.of(activeSchedule, cancelledSchedule));

        var result = service.listCompanyInterviewInvitations(hrActor, null, null);

        assertEquals(4, result.size());
        assertEquals(scheduledRound.getId(), result.get(0).roundId());
        assertEquals(InterviewInvitationStatus.SCHEDULED, result.get(0).invitationStatus());
        assertEquals("https://meet.rikkei.edu.vn/room-active", result.get(0).schedule().meetUrl());

        assertEquals(pendingRound.getId(), result.get(1).roundId());
        assertEquals(InterviewInvitationStatus.PENDING_CANDIDATE, result.get(1).invitationStatus());
        assertEquals(2, result.get(1).openSlotsCount());
        assertNull(result.get(1).schedule());

        assertEquals(expiredRound.getId(), result.get(2).roundId());
        assertEquals(InterviewInvitationStatus.EXPIRED, result.get(2).invitationStatus());
        assertEquals(0, result.get(2).openSlotsCount());

        assertEquals(cancelledRound.getId(), result.get(3).roundId());
        assertEquals(InterviewInvitationStatus.CANCELLED, result.get(3).invitationStatus());
        assertNull(result.get(3).schedule());
    }

    @Test
    void listCompanyInterviewInvitations_filtersByStatusAndQuery() {
        InterviewRound matchRound = sampleRound();
        matchRound.setId(UUID.randomUUID());
        matchRound.setInterviewerEmail("lead.tech@company.vn");
        InterviewSlot openSlot = sampleSlot(matchRound, FIXED_NOW.plus(10, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        openSlot.setCreatedAt(FIXED_NOW.minus(1, ChronoUnit.HOURS));

        InterviewRound otherRound = sampleRound();
        otherRound.setId(UUID.randomUUID());
        otherRound.setInterviewerEmail("other@company.vn");
        InterviewSlot otherOpen = sampleSlot(otherRound, FIXED_NOW.plus(12, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        otherOpen.setCreatedAt(FIXED_NOW.minus(2, ChronoUnit.HOURS));

        List<InterviewRound> rounds = List.of(matchRound, otherRound);
        List<UUID> roundIds = rounds.stream().map(InterviewRound::getId).toList();
        when(roundRepository.findCompanyRoundsWithSlots(COMPANY_ID)).thenReturn(rounds);
        when(slotRepository.findByRound_IdInOrderByStartAtAsc(roundIds)).thenReturn(List.of(openSlot, otherOpen));
        when(scheduleRepository.findAllWithDetailsByRoundIds(roundIds)).thenReturn(List.of());

        var filtered = service.listCompanyInterviewInvitations(
                hrActor, InterviewInvitationStatus.PENDING_CANDIDATE, "LEAD.TECH");

        assertEquals(1, filtered.size());
        assertEquals(matchRound.getId(), filtered.get(0).roundId());
    }

    @Test
    void listCompanyInterviewInvitations_rejectsNonHrOrMissingCompanyWith403() {
        ApiException candidateDenied = assertThrows(ApiException.class,
                () -> service.listCompanyInterviewInvitations(candidateActor, null, null));
        assertEquals(HttpStatus.FORBIDDEN, candidateDenied.getStatus());

        UserPrincipal hrWithoutCompany = new UserPrincipal(HR_ID, "HR", null, "hr@company.vn");
        ApiException missingCompany = assertThrows(ApiException.class,
                () -> service.listCompanyInterviewInvitations(hrWithoutCompany, null, null));
        assertEquals(HttpStatus.FORBIDDEN, missingCompany.getStatus());
    }

    @Test
    void pickSlot_rejectsSlotPastStartAtWith409SlotExpired() {
        InterviewRound round = sampleRound();
        InterviewSlot pastStartSlot = sampleSlot(round, FIXED_NOW.minus(1, ChronoUnit.MINUTES), InterviewSlotStatus.OPEN);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(pastStartSlot.getId(), ROUND_ID)).thenReturn(Optional.of(pastStartSlot));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.pickSlot(ROUND_ID, pastStartSlot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("SLOT_EXPIRED", ex.getCode());
        verify(rikkeiMeetClient, never()).createRoom(anyString(), any(), any());
    }

    @Test
    void pickSlot_rejectsInvitationPastResponseDeadlineWith409SlotExpired() {
        InterviewRound round = sampleRound();
        round.setSlotsResponseDeadline(FIXED_NOW.minus(5, ChronoUnit.MINUTES));
        InterviewSlot futureSlot = sampleSlot(round, FIXED_NOW.plus(48, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(futureSlot.getId(), ROUND_ID)).thenReturn(Optional.of(futureSlot));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.pickSlot(ROUND_ID, futureSlot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("SLOT_EXPIRED", ex.getCode());
        verify(rikkeiMeetClient, never()).createRoom(anyString(), any(), any());
    }

    @Test
    void proposeSlots_rejectsPastResponseDeadlineWith400() {
        InterviewRound round = sampleRound();
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));

        ApiException ex = assertThrows(ApiException.class, () -> service.proposeSlots(
                ROUND_ID,
                List.of(slotInput(24, 25)),
                FIXED_NOW.minus(1, ChronoUnit.MINUTES),
                hrActor,
                "Bearer tok", HR_ID.toString(), "HR"));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("INVALID_RESPONSE_DEADLINE", ex.getCode());
    }

    @Test
    void proposeSlots_setsPendingInvitationAndResponseDeadline() {
        InterviewRound round = sampleRound();
        Instant deadline = FIXED_NOW.plus(12, ChronoUnit.HOURS);
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(slotRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<InterviewSlot> list = inv.getArgument(0);
            for (InterviewSlot s : list) {
                if (s.getId() == null) s.setId(UUID.randomUUID());
            }
            return list;
        });

        service.proposeSlots(ROUND_ID, List.of(slotInput(24, 25)), deadline, hrActor, "Bearer tok", HR_ID.toString(), "HR");

        assertTrue(round.isPendingInvitation());
        assertEquals(deadline, round.getSlotsResponseDeadline());
        verify(roundRepository).save(round);
    }

    @Test
    void expireOverdueInterviewInvitations_keepsWavePendingWhileFutureOpenSlotRemains() {
        InterviewRound round = sampleRound();
        round.setPendingInvitation(true);
        InterviewSlot passedSlot = sampleSlot(round, FIXED_NOW.minus(30, ChronoUnit.MINUTES), InterviewSlotStatus.OPEN);
        InterviewSlot futureSlot = sampleSlot(round, FIXED_NOW.plus(6, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        when(roundRepository.findPendingInvitationRounds()).thenReturn(List.of(round));
        when(slotRepository.findByRound_IdInOrderByStartAtAsc(List.of(ROUND_ID)))
                .thenReturn(List.of(passedSlot, futureSlot));
        when(scheduleRepository.findAllWithDetailsByRoundIds(List.of(ROUND_ID))).thenReturn(List.of());

        var result = service.expireOverdueInterviewInvitations();

        assertEquals(1, result.expiredSlotsCount());
        assertEquals(0, result.expiredInvitationsCount());
        assertEquals(0, result.autoRejectedCount());
        assertEquals(InterviewSlotStatus.EXPIRED, passedSlot.getStatus());
        assertEquals(InterviewSlotStatus.OPEN, futureSlot.getStatus());
        assertEquals(0, round.getRecruitment().getInterviewExpiredCount());
        verify(roundRepository, never()).claimPendingInvitationExpiration(any());
        verify(notificationClient, never()).sendNotification(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void expireOverdueInterviewInvitations_marksExpiredNotifiesCandidateWithoutRejectingBeforeThirdStrike() {
        InterviewRound round = sampleRound();
        round.setPendingInvitation(true);
        round.getRecruitment().setInterviewExpiredCount(1);
        InterviewSlot expiredSlot = sampleSlot(round, FIXED_NOW.minus(1, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        when(roundRepository.findPendingInvitationRounds()).thenReturn(List.of(round));
        when(slotRepository.findByRound_IdInOrderByStartAtAsc(List.of(ROUND_ID))).thenReturn(List.of(expiredSlot));
        when(scheduleRepository.findAllWithDetailsByRoundIds(List.of(ROUND_ID))).thenReturn(List.of());
        when(roundRepository.claimPendingInvitationExpiration(ROUND_ID)).thenReturn(1);

        var result = service.expireOverdueInterviewInvitations();

        assertEquals(1, result.expiredSlotsCount());
        assertEquals(1, result.expiredInvitationsCount());
        assertEquals(0, result.autoRejectedCount());
        assertEquals(InterviewSlotStatus.EXPIRED, expiredSlot.getStatus());
        assertEquals(2, round.getRecruitment().getInterviewExpiredCount());
        assertEquals(RecruitmentStatus.INTERVIEW, round.getRecruitment().getStatus());
        verify(recruitmentRepository).save(round.getRecruitment());
        verify(notificationClient).sendNotification(
                eq(CANDIDATE_ID),
                eq("CANDIDATE"),
                eq("INTERVIEW_INVITATION"),
                anyString(),
                anyString(),
                eq("/candidate/interviews"),
                any());
        verify(historyRepository, never()).save(any());
    }

    @Test
    void expireOverdueInterviewInvitations_expiresEntireWaveWhenResponseDeadlinePassesEarly() {
        InterviewRound round = sampleRound();
        round.setPendingInvitation(true);
        round.setSlotsResponseDeadline(FIXED_NOW.minus(1, ChronoUnit.SECONDS));
        InterviewSlot futureSlot = sampleSlot(round, FIXED_NOW.plus(48, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        when(roundRepository.findPendingInvitationRounds()).thenReturn(List.of(round));
        when(slotRepository.findByRound_IdInOrderByStartAtAsc(List.of(ROUND_ID))).thenReturn(List.of(futureSlot));
        when(scheduleRepository.findAllWithDetailsByRoundIds(List.of(ROUND_ID))).thenReturn(List.of());
        when(roundRepository.claimPendingInvitationExpiration(ROUND_ID)).thenReturn(1);

        var result = service.expireOverdueInterviewInvitations();

        assertEquals(1, result.expiredSlotsCount());
        assertEquals(1, result.expiredInvitationsCount());
        assertEquals(InterviewSlotStatus.EXPIRED, futureSlot.getStatus());
        assertEquals(1, round.getRecruitment().getInterviewExpiredCount());
        verify(notificationClient).sendNotification(
                eq(CANDIDATE_ID),
                eq("CANDIDATE"),
                eq("INTERVIEW_INVITATION"),
                anyString(),
                anyString(),
                eq("/candidate/interviews"),
                any());
    }

    @Test
    void expireOverdueInterviewInvitations_autoRejectsRecruitmentOnThirdExpirationAndNotifiesCandidate() {
        InterviewRound round = sampleRound();
        round.setPendingInvitation(true);
        round.getRecruitment().setInterviewExpiredCount(2);
        InterviewSlot expiredSlot = sampleSlot(round, FIXED_NOW.minus(2, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        when(roundRepository.findPendingInvitationRounds()).thenReturn(List.of(round));
        when(slotRepository.findByRound_IdInOrderByStartAtAsc(List.of(ROUND_ID))).thenReturn(List.of(expiredSlot));
        when(scheduleRepository.findAllWithDetailsByRoundIds(List.of(ROUND_ID))).thenReturn(List.of());
        when(roundRepository.claimPendingInvitationExpiration(ROUND_ID)).thenReturn(1);

        var result = service.expireOverdueInterviewInvitations();

        assertEquals(1, result.expiredSlotsCount());
        assertEquals(1, result.expiredInvitationsCount());
        assertEquals(1, result.autoRejectedCount());
        assertEquals(3, round.getRecruitment().getInterviewExpiredCount());
        assertEquals(RecruitmentStatus.REJECTED, round.getRecruitment().getStatus());
        verify(recruitmentRepository).save(round.getRecruitment());
        verify(historyRepository).save(any(RecruitmentStatusHistory.class));
        verify(eventPublisher).publishEvent(any(RecruitmentStatusChangedEvent.class));
        verify(notificationClient).sendNotification(
                eq(CANDIDATE_ID),
                eq("CANDIDATE"),
                eq("APPLICATION_STATUS_CHANGED"),
                anyString(),
                anyString(),
                eq("/candidate/recruitments"),
                any());
    }

    @Test
    void proposeSlots_notifiesCandidateViaNotificationClient() {
        InterviewRound round = sampleRound();
        Instant deadline = FIXED_NOW.plus(12, ChronoUnit.HOURS);
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(slotRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<InterviewSlot> list = inv.getArgument(0);
            for (InterviewSlot s : list) {
                if (s.getId() == null) s.setId(UUID.randomUUID());
            }
            return list;
        });

        service.proposeSlots(ROUND_ID, List.of(slotInput(24, 25)), deadline, hrActor, "Bearer tok", HR_ID.toString(), "HR");

        verify(notificationClient).sendNotification(
                eq(CANDIDATE_ID),
                eq("CANDIDATE"),
                eq("INTERVIEW_INVITATION"),
                anyString(),
                anyString(),
                eq("/candidate/interviews"),
                any(),
                anyString());
    }

    @Test
    void reschedule_afterExpirationNotifiesCandidateWithNewSlots() {
        InterviewRound round = sampleRound();
        round.getRecruitment().setInterviewExpiredCount(1);
        InterviewSlot expiredSlot = sampleSlot(round, FIXED_NOW.minus(2, ChronoUnit.HOURS), InterviewSlotStatus.EXPIRED);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(scheduleRepository.findByRound_IdAndStatus(ROUND_ID, InterviewScheduleStatus.SCHEDULED))
                .thenReturn(List.of());
        when(slotRepository.findByRound_IdOrderByStartAtAsc(ROUND_ID)).thenReturn(List.of(expiredSlot));
        when(slotRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<InterviewSlot> list = inv.getArgument(0);
            for (InterviewSlot s : list) {
                if (s.getId() == null) s.setId(UUID.randomUUID());
            }
            return list;
        });

        Instant newDeadline = FIXED_NOW.plus(24, ChronoUnit.HOURS);
        var result = service.reschedule(ROUND_ID, List.of(slotInput(48, 49)), newDeadline, hrActor, "Bearer tok", HR_ID.toString(), "HR");

        assertEquals(InterviewSlotStatus.EXPIRED, expiredSlot.getStatus());
        assertEquals(0, result.cancelledSlotsCount());
        assertEquals(1, result.slots().size());
        verify(notificationClient).sendNotification(
                eq(CANDIDATE_ID),
                eq("CANDIDATE"),
                eq("INTERVIEW_INVITATION"),
                anyString(),
                anyString(),
                eq("/candidate/interviews"),
                any(),
                anyString());
    }

    @Test
    void pickSlot_notifiesInvitingHrViaNotificationClient() {
        InterviewRound round = sampleRound();
        round.setInvitedByUserId(HR_ID);
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(slot.getId(), ROUND_ID)).thenReturn(Optional.of(slot));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(rikkeiMeetClient.createRoom(anyString(), eq(slot.getStartAt()), eq(slot.getEndAt())))
                .thenReturn("https://meet.rikkei.edu.vn/room-hr-notify");
        when(slotRepository.findByRound_IdOrderByStartAtAsc(ROUND_ID)).thenReturn(List.of(slot));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> {
            InterviewSchedule s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });

        service.pickSlot(ROUND_ID, slot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE");

        verify(notificationClient).sendNotification(
                eq(HR_ID),
                eq("HR"),
                eq("INTERVIEW_SCHEDULED"),
                anyString(),
                anyString(),
                eq("/hr/interviews"),
                any(),
                anyString());
        verify(authHrClient, never()).findActiveHrUserIdsByCompany(any());
    }

    @Test
    void pickSlot_fallsBackToCompanyHrAccountsWhenInvitedByUserIdIsNull() {
        InterviewRound round = sampleRound();
        round.setInvitedByUserId(null);
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        UUID fallbackHrId = UUID.randomUUID();

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(slot.getId(), ROUND_ID)).thenReturn(Optional.of(slot));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(rikkeiMeetClient.createRoom(anyString(), eq(slot.getStartAt()), eq(slot.getEndAt())))
                .thenReturn("https://meet.rikkei.edu.vn/room-hr-fallback");
        when(slotRepository.findByRound_IdOrderByStartAtAsc(ROUND_ID)).thenReturn(List.of(slot));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> {
            InterviewSchedule s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });
        when(authHrClient.findActiveHrUserIdsByCompany(COMPANY_ID)).thenReturn(List.of(fallbackHrId));

        service.pickSlot(ROUND_ID, slot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE");

        verify(notificationClient).sendNotification(
                eq(fallbackHrId),
                eq("HR"),
                eq("INTERVIEW_SCHEDULED"),
                anyString(),
                anyString(),
                eq("/hr/interviews"),
                any(),
                anyString());
    }

    @Test
    void pickSlot_usesInternalRoomPathWhenRikkeiMeetInInternalMode() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        UUID scheduleId = UUID.randomUUID();

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(slot.getId(), ROUND_ID)).thenReturn(Optional.of(slot));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(rikkeiMeetClient.isInternalMode()).thenReturn(true);
        when(rikkeiMeetClient.buildInternalRoomPath(scheduleId)).thenReturn("/interviews/room/" + scheduleId);
        when(slotRepository.findByRound_IdOrderByStartAtAsc(ROUND_ID)).thenReturn(List.of(slot));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> {
            InterviewSchedule s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(scheduleId);
            }
            return s;
        });

        InterviewScheduleResponse response = service.pickSlot(ROUND_ID, slot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE");

        assertThat(response.meetUrl()).isEqualTo("/interviews/room/" + scheduleId);
        verify(rikkeiMeetClient, never()).createRoom(anyString(), any(), any());
    }

    @Test
    void getRoomAccess_returnsHostAccessAndValidRoomTokenForCompanyHr() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(2, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = sampleSchedule(round, slot, InterviewScheduleStatus.SCHEDULED);

        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));

        InterviewRoomAccessResponse access = service.getRoomAccess(schedule.getId(), hrActor);

        assertThat(access.roleInRoom()).isEqualTo("HOST");
        assertThat(access.wsPath()).isEqualTo("/ws/interviews");
        assertThat(access.iceServers()).isNotEmpty();
        var parsed = roomTokenService.parseRoomToken(access.roomToken());
        assertThat(parsed.scheduleId()).isEqualTo(schedule.getId());
        assertThat(parsed.userId()).isEqualTo(HR_ID);
        assertThat(parsed.roleInRoom()).isEqualTo("HOST");
    }

    @Test
    void getRoomAccess_returnsParticipantAccessForMatchingCandidate() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(2, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = sampleSchedule(round, slot, InterviewScheduleStatus.SCHEDULED);

        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));

        InterviewRoomAccessResponse access = service.getRoomAccess(schedule.getId(), candidateActor);

        assertThat(access.roleInRoom()).isEqualTo("PARTICIPANT");
        var parsed = roomTokenService.parseRoomToken(access.roomToken());
        assertThat(parsed.userId()).isEqualTo(CANDIDATE_ID);
        assertThat(parsed.roleInRoom()).isEqualTo("PARTICIPANT");
    }

    @Test
    void getRoomAccess_deniesUnrelatedCandidateOrHr() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(2, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = sampleSchedule(round, slot, InterviewScheduleStatus.SCHEDULED);
        UserPrincipal otherCandidate = new UserPrincipal(OTHER_CANDIDATE_ID, "CANDIDATE", null, "other@test.com");
        UserPrincipal otherHr = new UserPrincipal(UUID.randomUUID(), "HR", UUID.randomUUID(), "otherhr@test.com");

        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));

        assertThatThrownBy(() -> service.getRoomAccess(schedule.getId(), otherCandidate))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThatThrownBy(() -> service.getRoomAccess(schedule.getId(), otherHr))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void completeInterview_marksScheduleDoneForCompanyHrAndForbidsCandidate() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(2, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = sampleSchedule(round, slot, InterviewScheduleStatus.SCHEDULED);

        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThatThrownBy(() -> service.completeInterview(schedule.getId(), candidateActor))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);

        InterviewScheduleResponse completed = service.completeInterview(schedule.getId(), hrActor);
        assertThat(completed.status()).isEqualTo(InterviewScheduleStatus.DONE);
    }

    @Test
    void pickSlot_allowsMultipleCandidatesInSameCompanyAndSameInterviewerAtSameTime() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        Recruitment otherRecruitmentSameCompany = new Recruitment();
        otherRecruitmentSameCompany.setId(UUID.randomUUID());
        otherRecruitmentSameCompany.setUser_id(OTHER_CANDIDATE_ID);
        otherRecruitmentSameCompany.setCompany_id(COMPANY_ID);
        otherRecruitmentSameCompany.setCandidate_email("other@rikkeijobs.test");
        InterviewRound otherRoundSameCompany = new InterviewRound();
        otherRoundSameCompany.setId(UUID.randomUUID());
        otherRoundSameCompany.setRecruitment(otherRecruitmentSameCompany);
        otherRoundSameCompany.setName("Technical Interview");
        otherRoundSameCompany.setInterviewerEmail("mentor1@rikkeijobs.test");
        InterviewSchedule sameCompanySchedule = sampleSchedule(
                otherRoundSameCompany,
                sampleSlot(otherRoundSameCompany, slot.getStartAt(), InterviewSlotStatus.PICKED),
                InterviewScheduleStatus.SCHEDULED);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(slot.getId(), ROUND_ID)).thenReturn(Optional.of(slot));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(scheduleRepository.findConflictingCandidateSchedules(any(), any(), any(), any())).thenReturn(List.of());
        when(scheduleRepository.findConflictingInterviewerSchedules(
                eq("mentor1@rikkeijobs.test"), eq(ROUND_ID), eq(slot.getStartAt()), eq(slot.getEndAt())))
                .thenReturn(List.of(sameCompanySchedule));
        when(rikkeiMeetClient.isInternalMode()).thenReturn(true);
        when(rikkeiMeetClient.buildInternalRoomPath(any())).thenAnswer(inv -> "/interviews/room/" + inv.getArgument(0));
        when(slotRepository.findByRound_IdOrderByStartAtAsc(ROUND_ID)).thenReturn(List.of(slot));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> {
            InterviewSchedule s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(UUID.randomUUID());
            }
            return s;
        });

        InterviewScheduleResponse response = service.pickSlot(ROUND_ID, slot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE");
        assertThat(response.status()).isEqualTo(InterviewScheduleStatus.SCHEDULED);
    }

    @Test
    void pickSlot_blocksSameCandidateAcrossDifferentCompaniesAtSameTime() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        Recruitment otherCompanyRec = new Recruitment();
        otherCompanyRec.setId(UUID.randomUUID());
        otherCompanyRec.setUser_id(CANDIDATE_ID);
        otherCompanyRec.setCompany_id(UUID.randomUUID());
        InterviewRound otherCompanyRound = new InterviewRound();
        otherCompanyRound.setId(UUID.randomUUID());
        otherCompanyRound.setRecruitment(otherCompanyRec);
        otherCompanyRound.setName("HR Screening");
        InterviewSchedule otherCompanySchedule = sampleSchedule(
                otherCompanyRound,
                sampleSlot(otherCompanyRound, slot.getStartAt(), InterviewSlotStatus.PICKED),
                InterviewScheduleStatus.SCHEDULED);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(slot.getId(), ROUND_ID)).thenReturn(Optional.of(slot));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(scheduleRepository.findConflictingCandidateSchedules(
                eq(CANDIDATE_ID), eq(ROUND_ID), eq(slot.getStartAt()), eq(slot.getEndAt())))
                .thenReturn(List.of(otherCompanySchedule));

        assertThatThrownBy(() -> service.pickSlot(ROUND_ID, slot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo("CANDIDATE_SCHEDULE_CONFLICT");
    }

    @Test
    void pickSlot_blocksSameInterviewerAcrossDifferentCompaniesAtSameTime() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);

        Recruitment otherCompanyRec = new Recruitment();
        otherCompanyRec.setId(UUID.randomUUID());
        otherCompanyRec.setUser_id(OTHER_CANDIDATE_ID);
        otherCompanyRec.setCompany_id(UUID.randomUUID());
        InterviewRound otherCompanyRound = new InterviewRound();
        otherCompanyRound.setId(UUID.randomUUID());
        otherCompanyRound.setRecruitment(otherCompanyRec);
        otherCompanyRound.setName("Tech Round");
        otherCompanyRound.setInterviewerEmail("mentor1@rikkeijobs.test");
        InterviewSchedule otherCompanySchedule = sampleSchedule(
                otherCompanyRound,
                sampleSlot(otherCompanyRound, slot.getStartAt(), InterviewSlotStatus.PICKED),
                InterviewScheduleStatus.SCHEDULED);

        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(slot.getId(), ROUND_ID)).thenReturn(Optional.of(slot));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(scheduleRepository.findConflictingCandidateSchedules(any(), any(), any(), any())).thenReturn(List.of());
        when(scheduleRepository.findConflictingInterviewerSchedules(
                eq("mentor1@rikkeijobs.test"), eq(ROUND_ID), eq(slot.getStartAt()), eq(slot.getEndAt())))
                .thenReturn(List.of(otherCompanySchedule));

        assertThatThrownBy(() -> service.pickSlot(ROUND_ID, slot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo("INTERVIEWER_SCHEDULE_CONFLICT");
    }

    private InterviewSchedule sampleSchedule(
            InterviewRound round,
            InterviewSlot slot,
            InterviewScheduleStatus status) {
        UUID scheduleId = UUID.randomUUID();
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(scheduleId);
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setMeetUrl("/interviews/room/" + scheduleId);
        schedule.setStatus(status);
        return schedule;
    }

    @Test
    void sendDueReminders_dispatches24hConfirmationEmailAndSetsPending() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(23, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);
        schedule.setConfirmationStatus(InterviewConfirmationStatus.NOT_REQUIRED);

        when(scheduleRepository.findDueFor24hReminder(any(), any())).thenReturn(List.of(schedule));
        when(scheduleRepository.findDueFor1hReminder(any(), any())).thenReturn(List.of());
        when(confirmationEmailService.sendConfirmationEmail(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(true);

        var result = service.sendDueReminders();

        assertEquals(1, result.sent24hCount());
        assertEquals(InterviewConfirmationStatus.PENDING, schedule.getConfirmationStatus());
        assertNotNull(schedule.getConfirmationTokenHash());
        assertEquals(FIXED_NOW, schedule.getConfirmationSentAt());
        verify(confirmationEmailService).sendConfirmationEmail(
                eq("candidate1@rikkeijobs.test"),
                any(),
                eq("mentor1@rikkeijobs.test"),
                eq("Vòng 1 - Technical Interview"),
                anyString(),
                anyString(),
                anyString(),
                anyString(),
                org.mockito.ArgumentMatchers.contains("action=CONFIRM"),
                org.mockito.ArgumentMatchers.contains("action=DECLINE"));
    }

    @Test
    void sendDueReminders_doesNotMarkPendingWhenConfirmationEmailFails() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(23, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);
        schedule.setConfirmationStatus(InterviewConfirmationStatus.NOT_REQUIRED);

        when(scheduleRepository.findDueFor24hReminder(any(), any())).thenReturn(List.of(schedule));
        when(scheduleRepository.findDueFor1hReminder(any(), any())).thenReturn(List.of());
        when(confirmationEmailService.sendConfirmationEmail(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(false);

        var result = service.sendDueReminders();

        assertEquals(0, result.sent24hCount());
        assertEquals(InterviewConfirmationStatus.NOT_REQUIRED, schedule.getConfirmationStatus());
        assertNull(schedule.getConfirmationTokenHash());
        assertNull(schedule.getConfirmationSentAt());
        assertNull(schedule.getReminded24hAt());
    }

    @Test
    void confirmAttendance_confirmsScheduleWithValidToken() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(10, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);
        schedule.setConfirmationStatus(InterviewConfirmationStatus.PENDING);
        schedule.setMeetUrl("/interviews/room/" + schedule.getId());

        when(scheduleRepository.findByConfirmationTokenHash(anyString())).thenReturn(Optional.of(schedule));

        InterviewConfirmationResponse response = service.confirmAttendance("sample-raw-token", "CONFIRM");

        assertEquals(InterviewConfirmationStatus.CONFIRMED, response.confirmationStatus());
        assertEquals(InterviewConfirmationStatus.CONFIRMED, schedule.getConfirmationStatus());
        assertEquals(FIXED_NOW, schedule.getConfirmedAt());
        verify(scheduleRepository).save(schedule);
    }

    @Test
    void confirmAttendance_declinesScheduleAndRejectsRecruitment() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(10, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);
        schedule.setConfirmationStatus(InterviewConfirmationStatus.PENDING);

        when(scheduleRepository.findByConfirmationTokenHash(anyString())).thenReturn(Optional.of(schedule));

        InterviewConfirmationResponse response = service.confirmAttendance("sample-raw-token", "DECLINE");

        assertEquals(InterviewConfirmationStatus.DECLINED, response.confirmationStatus());
        assertEquals(InterviewScheduleStatus.CANCELLED, schedule.getStatus());
        assertEquals(RecruitmentStatus.REJECTED, round.getRecruitment().getStatus());
        verify(recruitmentRepository).save(round.getRecruitment());
        verify(historyRepository).save(any(RecruitmentStatusHistory.class));
        verify(eventPublisher).publishEvent(any(RecruitmentStatusChangedEvent.class));
    }

    @Test
    void expireOverdueInterviewInvitations_autoRejectsUnconfirmedWithinTwoHours() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(90, ChronoUnit.MINUTES), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);
        schedule.setConfirmationStatus(InterviewConfirmationStatus.PENDING);

        when(roundRepository.findPendingInvitationRounds()).thenReturn(List.of());
        when(scheduleRepository.findUnconfirmedSchedulesStartingBefore(FIXED_NOW.plus(2, ChronoUnit.HOURS)))
                .thenReturn(List.of(schedule));

        var result = service.expireOverdueInterviewInvitations();

        assertEquals(1, result.autoRejectedCount());
        assertEquals(InterviewConfirmationStatus.EXPIRED, schedule.getConfirmationStatus());
        assertEquals(InterviewScheduleStatus.CANCELLED, schedule.getStatus());
        assertEquals(InterviewSlotStatus.EXPIRED, slot.getStatus());
        assertEquals(RecruitmentStatus.REJECTED, round.getRecruitment().getStatus());
        verify(recruitmentRepository).save(round.getRecruitment());
        verify(historyRepository).save(any(RecruitmentStatusHistory.class));
        verify(eventPublisher).publishEvent(any(RecruitmentStatusChangedEvent.class));
    }

    @Test
    void closedJobBlocksProposeSlotsRescheduleAndPickSlot() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(24, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(jobServiceClient.getJobInternal(JOB_ID))
                .thenReturn(new JobServiceClient.JobDetails("CLOSED", FIXED_NOW.plus(48, ChronoUnit.HOURS), COMPANY_ID, List.of()));

        ApiException proposeEx = assertThrows(
                ApiException.class,
                () -> service.proposeSlots(
                        ROUND_ID,
                        List.of(slotInput(24, 25)),
                        FIXED_NOW.plus(12, ChronoUnit.HOURS),
                        hrActor,
                        "Bearer tok",
                        HR_ID.toString(),
                        "HR"));
        assertEquals(HttpStatus.CONFLICT, proposeEx.getStatus());
        assertEquals("JOB_CLOSED", proposeEx.getCode());

        ApiException rescheduleEx = assertThrows(
                ApiException.class,
                () -> service.reschedule(
                        ROUND_ID,
                        List.of(slotInput(48, 49)),
                        FIXED_NOW.plus(24, ChronoUnit.HOURS),
                        hrActor,
                        "Bearer tok",
                        HR_ID.toString(),
                        "HR"));
        assertEquals(HttpStatus.CONFLICT, rescheduleEx.getStatus());
        assertEquals("JOB_CLOSED", rescheduleEx.getCode());

        ApiException pickEx = assertThrows(
                ApiException.class,
                () -> service.pickSlot(ROUND_ID, slot.getId(), candidateActor, "Bearer tok", CANDIDATE_ID.toString(), "CANDIDATE"));
        assertEquals(HttpStatus.CONFLICT, pickEx.getStatus());
        assertEquals("JOB_CLOSED", pickEx.getCode());
    }

    @Test
    void closedJobBlocksConfirmAttendanceAndRoomAccessAndSkipsSchedulers() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(90, ChronoUnit.MINUTES), InterviewSlotStatus.PICKED);
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(UUID.randomUUID());
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);
        schedule.setConfirmationStatus(InterviewConfirmationStatus.PENDING);
        schedule.setMeetUrl("/interviews/room/" + schedule.getId());

        when(scheduleRepository.findByConfirmationTokenHash(anyString())).thenReturn(Optional.of(schedule));
        when(scheduleRepository.findWithDetailsById(schedule.getId())).thenReturn(Optional.of(schedule));
        when(jobServiceClient.getJobInternal(JOB_ID))
                .thenReturn(new JobServiceClient.JobDetails("CLOSED", FIXED_NOW.plus(48, ChronoUnit.HOURS), COMPANY_ID, List.of()));
        when(jobServiceClient.getJobStatusesBatch(anyCollection())).thenReturn(java.util.Map.of(JOB_ID, "CLOSED"));

        ApiException confirmEx = assertThrows(
                ApiException.class,
                () -> service.confirmAttendance("sample-raw-token", "CONFIRM"));
        assertEquals(HttpStatus.CONFLICT, confirmEx.getStatus());
        assertEquals("JOB_CLOSED", confirmEx.getCode());

        ApiException candidateRoomEx = assertThrows(
                ApiException.class,
                () -> service.getRoomAccess(schedule.getId(), candidateActor));
        assertEquals(HttpStatus.CONFLICT, candidateRoomEx.getStatus());
        assertEquals("JOB_CLOSED", candidateRoomEx.getCode());

        ApiException hrRoomEx = assertThrows(
                ApiException.class,
                () -> service.getRoomAccess(schedule.getId(), hrActor));
        assertEquals(HttpStatus.CONFLICT, hrRoomEx.getStatus());
        assertEquals("JOB_CLOSED", hrRoomEx.getCode());

        round.setPendingInvitation(true);
        when(roundRepository.findPendingInvitationRounds()).thenReturn(List.of(round));
        when(scheduleRepository.findUnconfirmedSchedulesStartingBefore(any())).thenReturn(List.of(schedule));
        var expirationResult = service.expireOverdueInterviewInvitations();
        assertEquals(0, expirationResult.expiredSlotsCount());
        assertEquals(0, expirationResult.expiredInvitationsCount());
        assertEquals(0, expirationResult.autoRejectedCount());
        verify(roundRepository, never()).claimPendingInvitationExpiration(any());

        schedule.setConfirmationStatus(InterviewConfirmationStatus.NOT_REQUIRED);
        when(scheduleRepository.findDueFor24hReminder(any(), any())).thenReturn(List.of(schedule));
        when(scheduleRepository.findDueFor1hReminder(any(), any())).thenReturn(List.of(schedule));
        var reminderResult = service.sendDueReminders();
        assertEquals(0, reminderResult.sent24hCount());
        assertEquals(0, reminderResult.sent1hCount());
        verify(scheduleRepository, never()).save(any());

        when(scheduleRepository.findCompanyHistoryByCompanyId(COMPANY_ID)).thenReturn(List.of(schedule));
        var history = service.listCompanyInterviewHistory(hrActor, null, null);
        assertEquals(1, history.size());
        assertEquals("CLOSED", history.get(0).jobStatus());
    }

    @Test
    void pickSlotFailsClosedWhenJobServiceUnavailable() {
        InterviewRound round = sampleRound();
        InterviewSlot slot = sampleSlot(round, FIXED_NOW.plus(5, ChronoUnit.HOURS), InterviewSlotStatus.OPEN);
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(slotRepository.findByIdAndRound_Id(slot.getId(), ROUND_ID)).thenReturn(Optional.of(slot));
        when(jobServiceClient.getJobInternal(JOB_ID))
                .thenThrow(new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Unavailable", "SERVICE_UNAVAILABLE"));

        ApiException ex = assertThrows(
                ApiException.class,
                () -> service.pickSlot(ROUND_ID, slot.getId(), candidateActor, null, null, null));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatus());
        verify(scheduleRepository, never()).save(any());
    }

    @Test
    void quickSchedule_autoAdvancesSubmittedApplicationCreatesRoundAndSlotsInOneCall() {
        Recruitment recruitment = new Recruitment();
        recruitment.setId(RECRUITMENT_ID);
        recruitment.setJob_id(JOB_ID);
        recruitment.setUser_id(CANDIDATE_ID);
        recruitment.setCompany_id(COMPANY_ID);
        recruitment.setCandidate_email("candidate1@rikkeijobs.test");
        recruitment.setStatus(RecruitmentStatus.SUBMITTED);

        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(Optional.of(recruitment));
        when(recruitmentRepository.findByIdForUpdate(RECRUITMENT_ID)).thenReturn(Optional.of(recruitment));
        when(recruitmentRepository.save(any(Recruitment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(
                new JobServiceClient.JobDetails("APPROVED", FIXED_NOW.plus(48, ChronoUnit.HOURS), COMPANY_ID, List.of()));
        when(roundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID)).thenReturn(List.of());
        when(roundRepository.save(any(InterviewRound.class))).thenAnswer(inv -> {
            InterviewRound r = inv.getArgument(0);
            if (r.getId() == null) r.setId(ROUND_ID);
            return r;
        });
        when(slotRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<InterviewSlot> list = inv.getArgument(0);
            for (InterviewSlot s : list) {
                if (s.getId() == null) s.setId(UUID.randomUUID());
            }
            return list;
        });

        QuickScheduleRequest req = new QuickScheduleRequest(
                RECRUITMENT_ID,
                null,
                "Vòng 1 - Kỹ thuật",
                "mentor1@rikkeijobs.test",
                List.of(slotInput(2, 3), slotInput(6, 7)),
                FIXED_NOW.plus(12, ChronoUnit.HOURS));

        QuickScheduleResponse response = service.quickSchedule(
                req, hrActor, "Bearer tok", HR_ID.toString(), "HR");

        assertEquals(RECRUITMENT_ID, response.applicationId());
        assertEquals(RecruitmentStatus.INTERVIEW, response.applicationStatus());
        assertEquals(RecruitmentStatus.INTERVIEW, recruitment.getStatus());
        assertEquals(2, response.slots().size());
        verify(historyRepository, times(2)).save(any(RecruitmentStatusHistory.class));

        ArgumentCaptor<RecruitmentStatusChangedEvent> statusCaptor = ArgumentCaptor.forClass(RecruitmentStatusChangedEvent.class);
        verify(eventPublisher, times(2)).publishEvent(statusCaptor.capture());
        assertTrue(statusCaptor.getAllValues().stream().allMatch(e -> e.skipCandidateEmail() && e.skipCandidateInApp()));
        verify(notificationClient, times(1)).sendNotification(
                eq(CANDIDATE_ID), eq("CANDIDATE"), eq("INTERVIEW_INVITATION"), anyString(), anyString(), anyString(), any(), anyString());
    }

    @Test
    void quickSchedule_rejectsAlreadyScoredRoundWith409() {
        InterviewRound scoredRound = sampleRound();
        scoredRound.setResult(InterviewRoundResult.PASS);
        Recruitment recruitment = scoredRound.getRecruitment();

        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(Optional.of(recruitment));
        when(recruitmentRepository.findByIdForUpdate(RECRUITMENT_ID)).thenReturn(Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(
                new JobServiceClient.JobDetails("APPROVED", FIXED_NOW.plus(48, ChronoUnit.HOURS), COMPANY_ID, List.of()));
        when(roundRepository.findByIdForUpdate(ROUND_ID)).thenReturn(Optional.of(scoredRound));

        QuickScheduleRequest req = new QuickScheduleRequest(
                RECRUITMENT_ID,
                ROUND_ID,
                null,
                null,
                List.of(slotInput(2, 3)),
                FIXED_NOW.plus(12, ChronoUnit.HOURS));

        ApiException ex = assertThrows(ApiException.class,
                () -> service.quickSchedule(req, hrActor, "Bearer tok", HR_ID.toString(), "HR"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("ROUND_ALREADY_SCORED", ex.getCode());
        verify(slotRepository, never()).saveAll(anyList());
    }

    @Test
    void proposeSlots_batchConflictCheckIgnoresGapBetweenSlotsAndRejectsActualOverlap() {
        InterviewRound round = sampleRound();
        when(roundRepository.findById(ROUND_ID)).thenReturn(Optional.of(round));
        when(scheduleRepository.findFirstByRound_IdAndStatusOrderByCreatedAtDesc(
                ROUND_ID, InterviewScheduleStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(slotRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<InterviewSlot> list = inv.getArgument(0);
            for (InterviewSlot s : list) {
                if (s.getId() == null) s.setId(UUID.randomUUID());
            }
            return list;
        });

        // Existing interview sits strictly in the gap (+4h to +5h) between proposed slots (+2h..+3h) and (+6h..+7h)
        InterviewRound otherRound = sampleRound();
        otherRound.setId(UUID.randomUUID());
        otherRound.setName("Gap Interview");
        InterviewSlot gapSlot = sampleSlot(otherRound, FIXED_NOW.plus(4, ChronoUnit.HOURS), InterviewSlotStatus.PICKED);
        InterviewSchedule gapSchedule = new InterviewSchedule();
        gapSchedule.setId(UUID.randomUUID());
        gapSchedule.setRound(otherRound);
        gapSchedule.setSlot(gapSlot);
        gapSchedule.setStatus(InterviewScheduleStatus.SCHEDULED);

        when(scheduleRepository.findConflictingCandidateSchedules(
                CANDIDATE_ID, ROUND_ID, FIXED_NOW.plus(2, ChronoUnit.HOURS), FIXED_NOW.plus(7, ChronoUnit.HOURS)))
                .thenReturn(List.of(gapSchedule));

        var okResult = service.proposeSlots(
                ROUND_ID, List.of(slotInput(2, 3), slotInput(6, 7)),
                FIXED_NOW.plus(12, ChronoUnit.HOURS), hrActor, "Bearer tok", HR_ID.toString(), "HR");
        assertEquals(2, okResult.size());

        // Now an existing schedule actually overlaps slot 2 (+6h30 to +7h30) -> MUST throw conflict
        InterviewSlot overlappingSlot = sampleSlot(
                otherRound, FIXED_NOW.plus(6, ChronoUnit.HOURS).plus(30, ChronoUnit.MINUTES), InterviewSlotStatus.PICKED);
        InterviewSchedule overlapSchedule = new InterviewSchedule();
        overlapSchedule.setId(UUID.randomUUID());
        overlapSchedule.setRound(otherRound);
        overlapSchedule.setSlot(overlappingSlot);
        overlapSchedule.setStatus(InterviewScheduleStatus.SCHEDULED);

        when(scheduleRepository.findConflictingCandidateSchedules(
                CANDIDATE_ID, ROUND_ID, FIXED_NOW.plus(2, ChronoUnit.HOURS), FIXED_NOW.plus(7, ChronoUnit.HOURS)))
                .thenReturn(List.of(gapSchedule, overlapSchedule));

        ApiException ex = assertThrows(ApiException.class, () -> service.proposeSlots(
                ROUND_ID, List.of(slotInput(2, 3), slotInput(6, 7)),
                FIXED_NOW.plus(12, ChronoUnit.HOURS), hrActor, "Bearer tok", HR_ID.toString(), "HR"));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("CANDIDATE_SCHEDULE_CONFLICT", ex.getCode());
    }

    private InterviewSlotInput slotInput(long plusStartHours, long plusEndHours) {
        return new InterviewSlotInput(
                FIXED_NOW.plus(plusStartHours, ChronoUnit.HOURS),
                FIXED_NOW.plus(plusEndHours, ChronoUnit.HOURS));
    }

    private InterviewRound sampleRound() {
        Recruitment recruitment = new Recruitment();
        recruitment.setId(RECRUITMENT_ID);
        recruitment.setJob_id(JOB_ID);
        recruitment.setUser_id(CANDIDATE_ID);
        recruitment.setCompany_id(COMPANY_ID);
        recruitment.setCandidate_email("candidate1@rikkeijobs.test");
        recruitment.setStatus(RecruitmentStatus.INTERVIEW);

        InterviewRound round = new InterviewRound();
        round.setId(ROUND_ID);
        round.setRecruitment(recruitment);
        round.setRoundNo(1);
        round.setName("Technical Interview");
        round.setInterviewerEmail("mentor1@rikkeijobs.test");
        round.setResult(InterviewRoundResult.PENDING);
        return round;
    }

    private InterviewSlot sampleSlot(InterviewRound round, Instant startAt, InterviewSlotStatus status) {
        InterviewSlot slot = new InterviewSlot();
        slot.setId(UUID.randomUUID());
        slot.setRound(round);
        slot.setStartAt(startAt);
        slot.setEndAt(startAt.plus(1, ChronoUnit.HOURS));
        slot.setStatus(status);
        return slot;
    }
}
