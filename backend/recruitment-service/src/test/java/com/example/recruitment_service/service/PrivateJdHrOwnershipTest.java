package com.example.recruitment_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;

import com.example.recruitment_service.dto.TransitionRequest;
import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.entity.InterviewSlot;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.InterviewSlotStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AiCareerServiceClient;
import com.example.recruitment_service.integration.CvServiceClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.JobServiceClient.JobDetails;
import com.example.recruitment_service.integration.PmBatchClient;
import com.example.recruitment_service.integration.RikkeiMeetClient;
import com.example.recruitment_service.integration.UserClient;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.repository.InterviewSlotRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.storage.CvSnapshotStorage;

class PrivateJdHrOwnershipTest {
    private static final UUID COMPANY_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID HR_OWNER_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa1");
    private static final UUID HR_OTHER_ID = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaa2");
    private static final UUID PRIVATE_JOB_ID = UUID.fromString("d0000000-0000-4000-8000-000000000010");
    private static final UUID RECRUITMENT_ID = UUID.fromString("77060000-0000-4000-8000-000000000010");
    private static final UUID CANDIDATE_ID = UUID.fromString("ed854c07-f3eb-48f1-a186-4e7135f54645");

    private RecruitmentRepository recruitmentRepository;
    private RecruitmentStatusHistoryRepository historyRepository;
    private InterviewRoundRepository roundRepository;
    private JobServiceClient jobServiceClient;
    private RecruitmentService recruitmentService;
    private InternshipPlacementRepository placementRepository;
    private InternshipPlacementService placementService;

    @BeforeEach
    void setUp() {
        recruitmentRepository = mock(RecruitmentRepository.class);
        historyRepository = mock(RecruitmentStatusHistoryRepository.class);
        roundRepository = mock(InterviewRoundRepository.class);
        jobServiceClient = mock(JobServiceClient.class);
        placementRepository = mock(InternshipPlacementRepository.class);

        recruitmentService = new RecruitmentService(
                recruitmentRepository,
                historyRepository,
                roundRepository,
                new RecruitmentTransitionPolicy(),
                jobServiceClient,
                mock(AiCareerServiceClient.class),
                mock(CvServiceClient.class),
                mock(CvSnapshotStorage.class),
                mock(ApplicationEventPublisher.class));

        placementService = new InternshipPlacementService(
                placementRepository,
                recruitmentRepository,
                mock(PmBatchClient.class),
                mock(UserClient.class),
                "http://localhost:8085",
                "http://localhost:8082",
                "token");
        org.springframework.test.util.ReflectionTestUtils.setField(
                placementService, "jobServiceClient", jobServiceClient);
    }

    @Test
    void recruitmentService_blocksSiblingHrFromPrivateJobApplicationDetailsTransitionAndListing() {
        Recruitment rec = new Recruitment();
        rec.setId(RECRUITMENT_ID);
        rec.setJob_id(PRIVATE_JOB_ID);
        rec.setCompany_id(COMPANY_ID);
        rec.setUser_id(CANDIDATE_ID);
        rec.setCandidate_email("intern@rikkei.test");
        rec.setStatus(RecruitmentStatus.SUBMITTED);

        JobDetails privateJobDetails = new JobDetails(
                "APPROVED", null, COMPANY_ID, List.of(), "Rikkeisoft", "Private IOC", "INTERNSHIP", "PRIVATE", HR_OWNER_ID);

        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(Optional.of(rec));
        when(jobServiceClient.getJobInternal(PRIVATE_JOB_ID)).thenReturn(privateJobDetails);
        when(roundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID)).thenReturn(List.of());
        when(historyRepository.findHistory(RECRUITMENT_ID)).thenReturn(List.of());
        when(jobServiceClient.findRestrictedPrivateJobIdsForHr(COMPANY_ID, HR_OTHER_ID))
                .thenReturn(Set.of(PRIVATE_JOB_ID));
        when(recruitmentRepository.findForHr(eq(COMPANY_ID), eq(null), eq(Set.of(PRIVATE_JOB_ID)), eq(null), any()))
                .thenReturn(Page.empty());

        UserPrincipal ownerHr = new UserPrincipal(HR_OWNER_ID, "HR", COMPANY_ID, "hr1@rikkei.test");
        UserPrincipal otherHr = new UserPrincipal(HR_OTHER_ID, "HR", COMPANY_ID, "hr2@rikkei.test");

        // Owner HR succeeds
        assertEquals(RECRUITMENT_ID, recruitmentService.getReviewDetails(
                RECRUITMENT_ID, ownerHr, "Bearer tok", HR_OWNER_ID.toString(), "HR").recruitment().id());

        // Sibling HR is blocked from detail, transition, CV snapshot, and filtered out from list
        ApiException detailEx = assertThrows(ApiException.class, () -> recruitmentService.getReviewDetails(
                RECRUITMENT_ID, otherHr, "Bearer tok", HR_OTHER_ID.toString(), "HR"));
        assertEquals(HttpStatus.FORBIDDEN, detailEx.getStatus());

        ApiException transEx = assertThrows(ApiException.class, () -> recruitmentService.transition(
                RECRUITMENT_ID, new TransitionRequest(RecruitmentStatus.SCREENING, null),
                otherHr, "Bearer tok", HR_OTHER_ID.toString(), "HR"));
        assertEquals(HttpStatus.FORBIDDEN, transEx.getStatus());

        ApiException cvEx = assertThrows(ApiException.class, () -> recruitmentService.getCvSnapshot(
                RECRUITMENT_ID, otherHr, "Bearer tok", HR_OTHER_ID.toString(), "HR"));
        assertEquals(HttpStatus.FORBIDDEN, cvEx.getStatus());

        ApiException filterByJobEx = assertThrows(ApiException.class, () -> recruitmentService.listForHr(
                otherHr, PRIVATE_JOB_ID, null, 0));
        assertEquals(HttpStatus.FORBIDDEN, filterByJobEx.getStatus());

        assertTrue(recruitmentService.listForHr(otherHr, null, null, 0).isEmpty());
        verify(recruitmentRepository).findForHr(
                eq(COMPANY_ID), eq(null), argThat(s -> s.contains(PRIVATE_JOB_ID)), eq(null), any());
    }

    @Test
    void placementService_excludesPrivateJobInternsOfAnotherHr() {
        InternshipPlacement placement = new InternshipPlacement();
        placement.setId(UUID.randomUUID());
        placement.setApplicationId(RECRUITMENT_ID);
        placement.setJobId(PRIVATE_JOB_ID);
        placement.setUserId(CANDIDATE_ID);
        placement.setBatchId("IOC-2026-B1");
        placement.setStatus(InternshipPlacement.Status.PLACED);

        Recruitment rec = new Recruitment();
        rec.setId(RECRUITMENT_ID);
        rec.setJob_id(PRIVATE_JOB_ID);
        rec.setCompany_id(COMPANY_ID);
        rec.setUser_id(CANDIDATE_ID);

        when(jobServiceClient.findRestrictedPrivateJobIdsForHr(COMPANY_ID, HR_OTHER_ID))
                .thenReturn(Set.of(PRIVATE_JOB_ID));
        when(placementRepository.findByCompanyIdAndStatusOrderByPlacedAtDesc(COMPANY_ID, InternshipPlacement.Status.PLACED))
                .thenReturn(List.of(placement));
        when(placementRepository.findByUserIdAndStatusOrderByPlacedAtDesc(CANDIDATE_ID, InternshipPlacement.Status.PLACED))
                .thenReturn(List.of(placement));
        when(recruitmentRepository.findByCompanyIdAndIdIn(COMPANY_ID, List.of(RECRUITMENT_ID)))
                .thenReturn(List.of(rec));

        assertTrue(placementService.getCompanyInterns(COMPANY_ID, HR_OTHER_ID).isEmpty());
        assertThrows(ApiException.class,
                () -> placementService.getCompanyInternDetail(COMPANY_ID, HR_OTHER_ID, CANDIDATE_ID));
    }

    @Test
    void interviewScheduleService_blocksSiblingHrFromRoomAccessAndCompleteOnPrivateJob() {
        InterviewScheduleRepository scheduleRepository = mock(InterviewScheduleRepository.class);
        InterviewSlotRepository slotRepository = mock(InterviewSlotRepository.class);
        Instant now = Instant.parse("2026-12-28T03:00:00Z");

        InterviewScheduleService scheduleService = new InterviewScheduleService(
                roundRepository,
                slotRepository,
                scheduleRepository,
                jobServiceClient,
                mock(RikkeiMeetClient.class),
                mock(ApplicationEventPublisher.class),
                Clock.fixed(now, ZoneOffset.UTC));

        Recruitment rec = new Recruitment();
        rec.setId(RECRUITMENT_ID);
        rec.setJob_id(PRIVATE_JOB_ID);
        rec.setCompany_id(COMPANY_ID);
        rec.setUser_id(CANDIDATE_ID);
        rec.setCandidate_email("intern@rikkei.test");
        rec.setStatus(RecruitmentStatus.INTERVIEW);

        InterviewRound round = new InterviewRound();
        round.setId(UUID.randomUUID());
        round.setRecruitment(rec);
        round.setRoundNo(1);
        round.setName("Technical Interview");
        round.setInterviewerEmail("hr1@rikkei.test");

        InterviewSlot slot = new InterviewSlot();
        slot.setId(UUID.randomUUID());
        slot.setRound(round);
        slot.setStartAt(now.plus(2, ChronoUnit.HOURS));
        slot.setEndAt(now.plus(3, ChronoUnit.HOURS));
        slot.setStatus(InterviewSlotStatus.PICKED);

        UUID scheduleId = UUID.randomUUID();
        InterviewSchedule schedule = new InterviewSchedule();
        schedule.setId(scheduleId);
        schedule.setRound(round);
        schedule.setSlot(slot);
        schedule.setStatus(InterviewScheduleStatus.SCHEDULED);
        schedule.setMeetUrl("/interviews/room/" + scheduleId);

        JobDetails privateJobDetails = new JobDetails(
                "APPROVED", null, COMPANY_ID, List.of(), "Rikkeisoft", "Private IOC", "INTERNSHIP", "PRIVATE", HR_OWNER_ID);

        when(scheduleRepository.findWithDetailsById(scheduleId)).thenReturn(Optional.of(schedule));
        when(scheduleRepository.save(any(InterviewSchedule.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jobServiceClient.getJobInternal(PRIVATE_JOB_ID)).thenReturn(privateJobDetails);

        UserPrincipal ownerHr = new UserPrincipal(HR_OWNER_ID, "HR", COMPANY_ID, "hr1@rikkei.test");
        UserPrincipal otherHr = new UserPrincipal(HR_OTHER_ID, "HR", COMPANY_ID, "hr2@rikkei.test");

        ApiException roomEx = assertThrows(ApiException.class,
                () -> scheduleService.getRoomAccess(scheduleId, otherHr));
        assertEquals(HttpStatus.FORBIDDEN, roomEx.getStatus());
        assertEquals(JobServiceClient.PRIVATE_JD_OTHER_HR_MESSAGE, roomEx.getMessage());

        ApiException completeEx = assertThrows(ApiException.class,
                () -> scheduleService.completeInterview(scheduleId, otherHr));
        assertEquals(HttpStatus.FORBIDDEN, completeEx.getStatus());
        assertEquals(JobServiceClient.PRIVATE_JD_OTHER_HR_MESSAGE, completeEx.getMessage());

        assertEquals("HOST", scheduleService.getRoomAccess(scheduleId, ownerHr).roleInRoom());
        assertEquals(InterviewScheduleStatus.DONE, scheduleService.completeInterview(scheduleId, ownerHr).status());
    }
}
