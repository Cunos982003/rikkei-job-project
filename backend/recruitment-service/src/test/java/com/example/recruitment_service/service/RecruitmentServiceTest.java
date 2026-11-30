package com.example.recruitment_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.example.recruitment_service.dto.ApplyRequest;
import com.example.recruitment_service.dto.BoardDto;
import com.example.recruitment_service.dto.CreateInterviewRoundRequest;
import com.example.recruitment_service.dto.RecruitmentMatchScoreResponse;
import com.example.recruitment_service.dto.TransitionRequest;
import com.example.recruitment_service.dto.UpdateInterviewRoundRequest;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewSchedule;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.entity.RecruitmentStatusHistory;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.InterviewScheduleStatus;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AiCareerServiceClient;
import com.example.recruitment_service.integration.CvServiceClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.InterviewScheduleRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.repository.RecruitmentStatusHistoryRepository;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.storage.CvSnapshotStorage;

@ExtendWith(MockitoExtension.class)
class RecruitmentServiceTest {
    private static final UUID JOB_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID CV_ID = UUID.randomUUID();
    private static final UUID RECRUITMENT_ID = UUID.randomUUID();
    private static final UUID ROUND_ID = UUID.randomUUID();
    private static final UUID HR_ID = UUID.randomUUID();
    private static final UUID COMPANY_ID = UUID.randomUUID();
    private static final String CANDIDATE_EMAIL = "candidate@example.test";

    @Mock
    private RecruitmentRepository recruitmentRepository;
    @Mock
    private RecruitmentStatusHistoryRepository historyRepository;
    @Mock
    private InterviewRoundRepository interviewRoundRepository;
    @Mock
    private InterviewScheduleRepository interviewScheduleRepository;
    @Mock
    private RecruitmentTransitionPolicy transitionPolicy;
    @Mock
    private JobServiceClient jobServiceClient;
    @Mock
    private AiCareerServiceClient aiCareerServiceClient;
    @Mock
    private CvServiceClient cvServiceClient;
    @Mock
    private CvSnapshotStorage snapshotStorage;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @InjectMocks
    private RecruitmentService recruitmentService;

    private final UserPrincipal candidate = new UserPrincipal(USER_ID, "CANDIDATE", null, CANDIDATE_EMAIL);
    private final UserPrincipal candidateWithoutEmail = new UserPrincipal(USER_ID, "CANDIDATE", null, null);
    private final UserPrincipal hr = new UserPrincipal(HR_ID, "HR", COMPANY_ID, "hr@example.test");
    private final ApplyRequest request = new ApplyRequest(CV_ID, "Please consider my recruitment");

    @Test
    void recruitStoresPdfSnapshotAndCreatesInitialHistory() {
        when(jobServiceClient.getJob(eq(JOB_ID), any())).thenReturn(new JobServiceClient.JobDetails(
                "APPROVED", Instant.now().plusSeconds(172800), UUID.randomUUID(), List.of("hr@example.test")));
        when(recruitmentRepository.save(any(Recruitment.class))).thenAnswer(invocation -> {
            Recruitment recruitment = invocation.getArgument(0);
            recruitment.setId(RECRUITMENT_ID);
            return recruitment;
        });
        when(recruitmentRepository.existsActiveByJobAndUser(JOB_ID, USER_ID, RecruitmentStatus.WITHDRAWN))
                .thenReturn(false);
        when(cvServiceClient.downloadPdf(CV_ID, "Bearer token")).thenReturn(new byte[] {'%', 'P', 'D', 'F', '-'});
        when(snapshotStorage.store(eq(RECRUITMENT_ID), any())).thenReturn("/recruitments/" + RECRUITMENT_ID + "/cv-snapshot");

        var result = recruitmentService.recruit(JOB_ID, request, candidate, "Bearer token");

        assertEquals(RecruitmentStatus.SUBMITTED, result.status());
        assertEquals("/recruitments/" + RECRUITMENT_ID + "/cv-snapshot", result.cvSnapshotUrl());
        verify(historyRepository).save(argThat(history ->
                history.getFrom_status() == RecruitmentStatus.SUBMITTED
                        && history.getTo_status() == RecruitmentStatus.SUBMITTED
                        && history.getActor_id().equals(USER_ID)));
        verify(recruitmentRepository, times(2)).save(argThat(saved ->
                CANDIDATE_EMAIL.equals(saved.getCandidate_email())));
        verify(eventPublisher).publishEvent(any(RecruitmentSubmittedEvent.class));
    }

    @Test
    void recruitStoresCompanySnapshotFromJob() {
        when(jobServiceClient.getJob(eq(JOB_ID), any())).thenReturn(jobDetails());
        when(recruitmentRepository.existsActiveByJobAndUser(JOB_ID, USER_ID, RecruitmentStatus.WITHDRAWN))
                .thenReturn(false);
        when(recruitmentRepository.save(any(Recruitment.class))).thenAnswer(invocation -> {
            Recruitment recruitment = invocation.getArgument(0);
            recruitment.setId(RECRUITMENT_ID);
            return recruitment;
        });
        when(cvServiceClient.downloadPdf(CV_ID, "Bearer token")).thenReturn(new byte[] {'%', 'P', 'D', 'F', '-'});
        when(snapshotStorage.store(eq(RECRUITMENT_ID), any())).thenReturn("/snapshot");

        recruitmentService.recruit(JOB_ID, request, candidate, "Bearer token");

        verify(recruitmentRepository, times(2))
                .save(argThat(saved -> COMPANY_ID.equals(saved.getCompany_id())));
    }

    @Test
    void recruitRejectsSecondActiveRecruitmentForSameJob() {
        when(jobServiceClient.getJob(eq(JOB_ID), any())).thenReturn(new JobServiceClient.JobDetails(
                "APPROVED", Instant.now().plusSeconds(172800), UUID.randomUUID(), List.of()));
        when(recruitmentRepository.existsActiveByJobAndUser(JOB_ID, USER_ID, RecruitmentStatus.WITHDRAWN))
                .thenReturn(true);

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.recruit(JOB_ID, request, candidate, ""));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(cvServiceClient, never()).downloadPdf(any(), any());
        verify(recruitmentRepository, never()).save(any());
    }

    @Test
    void recruitAllowsNewRecruitmentAfterPreviousOneWasWithdrawn() {
        when(jobServiceClient.getJob(eq(JOB_ID), any())).thenReturn(new JobServiceClient.JobDetails(
                "APPROVED", Instant.now().plusSeconds(172800), UUID.randomUUID(), List.of()));
        when(recruitmentRepository.existsActiveByJobAndUser(JOB_ID, USER_ID, RecruitmentStatus.WITHDRAWN))
                .thenReturn(false);
        when(recruitmentRepository.save(any(Recruitment.class))).thenAnswer(invocation -> {
            Recruitment recruitment = invocation.getArgument(0);
            recruitment.setId(RECRUITMENT_ID);
            return recruitment;
        });
        when(cvServiceClient.downloadPdf(CV_ID, "")).thenReturn(new byte[] {'%', 'P', 'D', 'F', '-'});
        when(snapshotStorage.store(eq(RECRUITMENT_ID), any())).thenReturn("/recruitments/" + RECRUITMENT_ID + "/cv-snapshot");

        var result = recruitmentService.recruit(JOB_ID, request, candidate, "");

        assertEquals(RecruitmentStatus.SUBMITTED, result.status());
        verify(recruitmentRepository).existsActiveByJobAndUser(JOB_ID, USER_ID, RecruitmentStatus.WITHDRAWN);
        verify(historyRepository).save(any(RecruitmentStatusHistory.class));
    }

    @Test
    void recruitRejectsUnapprovedJob() {
        when(jobServiceClient.getJob(eq(JOB_ID), any())).thenReturn(new JobServiceClient.JobDetails(
                "PENDING", Instant.now().plusSeconds(172800), UUID.randomUUID(), List.of()));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.recruit(JOB_ID, request, candidate, "Bearer token"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(cvServiceClient, never()).downloadPdf(any(), any());
        verify(recruitmentRepository, never()).save(any());
    }

    @Test
    void recruitRejectsExpiredJob() {
        when(jobServiceClient.getJob(eq(JOB_ID), any())).thenReturn(new JobServiceClient.JobDetails(
                "APPROVED", Instant.now().minusSeconds(1), UUID.randomUUID(), List.of()));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.recruit(JOB_ID, request, candidate, "Bearer token"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(cvServiceClient, never()).downloadPdf(any(), any());
    }

    @Test
    void withdrawingOfferIsRejectedWithoutChangingStatusOrHistory() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.OFFER);
        when(recruitmentRepository.findForUserById(RECRUITMENT_ID, USER_ID))
                .thenReturn(java.util.Optional.of(recruitment));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.withdraw(RECRUITMENT_ID, "reason", candidate));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals(RecruitmentStatus.OFFER, recruitment.getStatus());
        verify(recruitmentRepository, never()).save(any());
        verify(historyRepository, never()).save(any());
    }

    @Test
    void withdrawRecordsEveryStatusTransition() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        when(recruitmentRepository.findForUserById(RECRUITMENT_ID, USER_ID))
                .thenReturn(java.util.Optional.of(recruitment));
        when(recruitmentRepository.save(recruitment)).thenReturn(recruitment);

        var result = recruitmentService.withdraw(RECRUITMENT_ID, " candidate request ", candidate);

        assertEquals(RecruitmentStatus.WITHDRAWN, result.status());
        verify(historyRepository).save(argThat(history ->
                history.getFrom_status() == RecruitmentStatus.INTERVIEW
                        && history.getTo_status() == RecruitmentStatus.WITHDRAWN
                        && "candidate request".equals(history.getNote())
                        && history.getActor_id().equals(USER_ID)));
        verify(eventPublisher).publishEvent(argThat((Object event) ->
                event instanceof RecruitmentStatusChangedEvent changed
                        && changed.recruitmentId().equals(RECRUITMENT_ID)
                        && changed.candidateEmail().equals(CANDIDATE_EMAIL)
                        && changed.fromStatus() == RecruitmentStatus.INTERVIEW
                        && changed.toStatus() == RecruitmentStatus.WITHDRAWN));
    }

    @Test
    void withdrawRejectsLegacyRecruitmentWithoutCandidateEmail() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        when(recruitmentRepository.findForUserById(RECRUITMENT_ID, USER_ID))
                .thenReturn(java.util.Optional.of(recruitment));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.withdraw(RECRUITMENT_ID, "candidate request", candidate));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals(RecruitmentStatus.INTERVIEW, recruitment.getStatus());
        verify(recruitmentRepository, never()).save(any());
        verify(historyRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void cvSnapshotReadUsesStoredSubmissionCopyInsteadOfCurrentCv() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        byte[] submittedPdf = new byte[] {'%', 'P', 'D', 'F', '-', 1};
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(snapshotStorage.read(RECRUITMENT_ID)).thenReturn(submittedPdf);

        byte[] result = recruitmentService.getCvSnapshot(RECRUITMENT_ID, candidate, "");

        assertArrayEquals(submittedPdf, result);
        verify(snapshotStorage).read(RECRUITMENT_ID);
        verify(cvServiceClient, never()).downloadPdf(any(), any());
    }

    @Test
    void recruitRejectsCandidateWithoutEmailBeforeCallingJobService() {
        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.recruit(JOB_ID, request, candidateWithoutEmail, "Bearer token"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(jobServiceClient, never()).getJob(any(), any());
        verify(recruitmentRepository, never()).save(any());
    }

    @Test
    void transitionPersistsStatusHistoryAndPublishesCandidateEvent() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());
        when(transitionPolicy.allows(RecruitmentStatus.SUBMITTED, RecruitmentStatus.SCREENING)).thenReturn(true);
        when(recruitmentRepository.save(recruitment)).thenReturn(recruitment);

        var result = recruitmentService.transition(
                RECRUITMENT_ID, new TransitionRequest(RecruitmentStatus.SCREENING, "Resume review complete"), hr, "Bearer token");

        assertEquals(RecruitmentStatus.SCREENING, result.status());
        verify(historyRepository).save(argThat(history ->
                history.getRecruitment_id().equals(RECRUITMENT_ID)
                        && history.getFrom_status() == RecruitmentStatus.SUBMITTED
                        && history.getTo_status() == RecruitmentStatus.SCREENING
                        && history.getActor_id().equals(HR_ID)
                        && "Resume review complete".equals(history.getNote())));
        verify(eventPublisher).publishEvent(argThat((Object event) ->
                event instanceof RecruitmentStatusChangedEvent changed
                        && changed.recruitmentId().equals(RECRUITMENT_ID)
                        && changed.candidateEmail().equals(CANDIDATE_EMAIL)
                        && changed.fromStatus() == RecruitmentStatus.SUBMITTED
                        && changed.toStatus() == RecruitmentStatus.SCREENING));
    }

    @Test
    void transitionRejectsInvalidEdgeWithoutPersistence() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());
        when(transitionPolicy.allows(RecruitmentStatus.SUBMITTED, RecruitmentStatus.HIRED)).thenReturn(false);

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.transition(
                        RECRUITMENT_ID, new TransitionRequest(RecruitmentStatus.HIRED, "No"), hr, "Bearer token"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals(RecruitmentStatus.SUBMITTED, recruitment.getStatus());
        verify(recruitmentRepository, never()).save(any());
        verify(historyRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void assignsSequentialRoundNumbers() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID))
                .thenReturn(List.of(round(recruitment, 1), round(recruitment, 2)));
        when(interviewRoundRepository.save(any(InterviewRound.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = recruitmentService.createRound(
                RECRUITMENT_ID, new CreateInterviewRoundRequest("Technical Interview", null, null), hr, "Bearer token");

        assertEquals(3, result.getRoundNo());
        assertNull(result.getScheduledAt());
        verify(interviewRoundRepository).save(argThat(round ->
                round.getRoundNo() == 3
                        && round.getResult() == InterviewRoundResult.PENDING
                        && round.getScheduledAt() == null));
    }

    @Test
    void rejectsRoundScoreOutsideZeroToHundred() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.updateRound(
                        RECRUITMENT_ID,
                        ROUND_ID,
                        new UpdateInterviewRoundRequest(InterviewRoundResult.PASS, 101, null, null),
                        hr,
                        "Bearer token"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(interviewRoundRepository, never()).save(any());
    }

    @Test
    void deletesRoundAndRenumberRemainingRounds() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        InterviewRound r1 = round(recruitment, 1);
        InterviewRound r2 = round(recruitment, 2);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());
        when(interviewRoundRepository.findById(ROUND_ID)).thenReturn(java.util.Optional.of(r1));
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID)).thenReturn(List.of(r2));

        recruitmentService.deleteRound(RECRUITMENT_ID, ROUND_ID, hr, "Bearer token");

        verify(interviewRoundRepository).delete(r1);
        assertEquals(1, r2.getRoundNo());
        verify(interviewRoundRepository).save(r2);
    }

    @Test
    void rejectsRoundWriteOutsideInterview() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SCREENING);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.createRound(
                        RECRUITMENT_ID, new CreateInterviewRoundRequest("Technical Interview", null, null), hr, "Bearer token"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(interviewRoundRepository, never()).save(any());
    }

    @Test
    void rejectsLegacyTransitionWithoutCandidateEmail() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.transition(
                        RECRUITMENT_ID, new TransitionRequest(RecruitmentStatus.SCREENING, "advance"), hr, "Bearer token"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(recruitmentRepository, never()).save(any());
        verify(historyRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void returnsRecruitmentOwnedDetailForOwningHr() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        recruitment.setCover_letter("A thoughtful cover letter");
        recruitment.setCv_snapshot_url("/snapshots/" + RECRUITMENT_ID);
        recruitment.setCompany_id(COMPANY_ID);
        RecruitmentStatusHistory history = new RecruitmentStatusHistory();
        history.setRecruitment_id(RECRUITMENT_ID);
        history.setFrom_status(RecruitmentStatus.SCREENING);
        history.setTo_status(RecruitmentStatus.INTERVIEW);
        history.setActor_id(HR_ID);
        history.setNote("Interview");
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());
        when(aiCareerServiceClient.getMatchScore(USER_ID, JOB_ID))
                .thenReturn(new RecruitmentMatchScoreResponse(USER_ID, JOB_ID, 87.5));
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID))
                .thenReturn(List.of(round(recruitment, 1)));
        when(historyRepository.findHistory(RECRUITMENT_ID)).thenReturn(List.of(history));

        var result = recruitmentService.getReviewDetails(RECRUITMENT_ID, hr, "Bearer token");

        assertEquals(USER_ID, result.candidateId());
        assertEquals(CANDIDATE_EMAIL, result.candidateEmail());
        assertEquals("A thoughtful cover letter", result.coverLetter());
        assertEquals("/snapshots/" + RECRUITMENT_ID, result.cvSnapshotUrl());
        assertEquals(87.5, result.score());
        assertEquals(1, result.rounds().size());
        assertEquals(1, result.history().size());
        verify(jobServiceClient).getJob(JOB_ID, "Bearer token");
        verify(aiCareerServiceClient).getMatchScore(USER_ID, JOB_ID);
    }

    @Test
    void hidesRecruitmentFromOtherCompanyHr() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());
        UserPrincipal otherHr = new UserPrincipal(HR_ID, "HR", UUID.randomUUID(), "other@example.test");

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.getReviewDetails(RECRUITMENT_ID, otherHr, "Bearer token"));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
        verify(aiCareerServiceClient, never()).getMatchScore(any(), any());
        verify(historyRepository, never()).findHistory(any());
    }

    @Test
    void filtersStaffRecruitmentsAndPaginates() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SCREENING);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        PageRequest pageable = PageRequest.of(2, 20, Sort.by(Sort.Direction.DESC, "created_at"));
        when(recruitmentRepository.findForStaff(COMPANY_ID, JOB_ID, RecruitmentStatus.SCREENING, pageable))
                .thenReturn(new PageImpl<>(List.of(recruitment), pageable, 41));

        var result = recruitmentService.listForStaff(
                COMPANY_ID, JOB_ID, RecruitmentStatus.SCREENING, 2);

        assertEquals(41, result.getTotalElements());
        assertEquals(1, result.getContent().size());
        assertEquals(USER_ID, result.getContent().get(0).candidateId());
        verify(recruitmentRepository).findForStaff(COMPANY_ID, JOB_ID, RecruitmentStatus.SCREENING, pageable);
    }

    @Test
    void returnsBadGatewayWhenAiUpstreamFails() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        recruitment.setCompany_id(COMPANY_ID);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJob(JOB_ID, "Bearer token")).thenReturn(jobDetails());
        when(aiCareerServiceClient.getMatchScore(USER_ID, JOB_ID)).thenThrow(
                new ApiException(HttpStatus.BAD_GATEWAY, "AI Career service is unavailable", "UPSTREAM_ERROR"));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.getReviewDetails(RECRUITMENT_ID, hr, "Bearer token"));

        assertEquals(HttpStatus.BAD_GATEWAY, exception.getStatus());
        assertEquals("UPSTREAM_ERROR", exception.getCode());
        verify(jobServiceClient).getJob(JOB_ID, "Bearer token");
        verify(aiCareerServiceClient).getMatchScore(USER_ID, JOB_ID);
    }

    @Test
    void getBoardGroupsByStatusAndReturnsAllSixColumns() {
        // Arrange
        UUID jobId = UUID.randomUUID();
        UUID userId1 = UUID.randomUUID();
        UUID userId2 = UUID.randomUUID();
        UUID userId3 = UUID.randomUUID();
        UUID userId4 = UUID.randomUUID();
        UUID userId5 = UUID.randomUUID();
        UUID userId6 = UUID.randomUUID();
        UUID recruitmentId1 = UUID.randomUUID();
        UUID recruitmentId2 = UUID.randomUUID();
        UUID recruitmentId3 = UUID.randomUUID();
        UUID recruitmentId4 = UUID.randomUUID();
        UUID recruitmentId5 = UUID.randomUUID();
        UUID recruitmentId6 = UUID.randomUUID();

        // Create mock BoardRowProjection records for each status
        var row1 = new BoardRowProjectionTestImpl(recruitmentId1, userId1, "candidate1@test.com", RecruitmentStatus.SUBMITTED, java.time.LocalDateTime.now().minusDays(5), jobId, "Senior Java Developer");
        var row2 = new BoardRowProjectionTestImpl(recruitmentId2, userId2, "candidate2@test.com", RecruitmentStatus.SCREENING, java.time.LocalDateTime.now().minusDays(4), jobId, "Senior Java Developer");
        var row3 = new BoardRowProjectionTestImpl(recruitmentId3, userId3, "candidate3@test.com", RecruitmentStatus.INTERVIEW, java.time.LocalDateTime.now().minusDays(3), jobId, "Senior Java Developer");
        var row4 = new BoardRowProjectionTestImpl(recruitmentId4, userId4, "candidate4@test.com", RecruitmentStatus.OFFER, java.time.LocalDateTime.now().minusDays(2), jobId, "Senior Java Developer");
        var row5 = new BoardRowProjectionTestImpl(recruitmentId5, userId5, "candidate5@test.com", RecruitmentStatus.HIRED, java.time.LocalDateTime.now().minusDays(1), jobId, "Senior Java Developer");
        var row6 = new BoardRowProjectionTestImpl(recruitmentId6, userId6, "candidate6@test.com", RecruitmentStatus.REJECTED, java.time.LocalDateTime.now(), jobId, "Senior Java Developer");

        List<RecruitmentRepository.BoardRowProjection> rows = List.of(row1, row2, row3, row4, row5, row6);

        when(jobServiceClient.getJob(jobId, "Bearer token")).thenReturn(jobDetails());
        when(recruitmentRepository.findBoardDataByJobId(jobId)).thenReturn(rows);
        when(aiCareerServiceClient.getMatchScore(userId1, jobId)).thenReturn(new RecruitmentMatchScoreResponse(userId1, jobId, 85.5));
        when(aiCareerServiceClient.getMatchScore(userId2, jobId)).thenReturn(new RecruitmentMatchScoreResponse(userId2, jobId, 72.0));
        when(aiCareerServiceClient.getMatchScore(userId3, jobId)).thenReturn(new RecruitmentMatchScoreResponse(userId3, jobId, 91.0));
        when(aiCareerServiceClient.getMatchScore(userId4, jobId)).thenReturn(new RecruitmentMatchScoreResponse(userId4, jobId, 88.5));
        when(aiCareerServiceClient.getMatchScore(userId5, jobId)).thenReturn(new RecruitmentMatchScoreResponse(userId5, jobId, 95.0));
        when(aiCareerServiceClient.getMatchScore(userId6, jobId)).thenReturn(new RecruitmentMatchScoreResponse(userId6, jobId, 45.0));
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(any())).thenReturn(List.of());

        // Act
        BoardDto.BoardResponse board = recruitmentService.getBoard(jobId, hr, "Bearer token");

        // Assert
        assertEquals(jobId, board.jobId());
        assertEquals("Senior Java Developer", board.jobTitle());
        assertEquals(6, board.columns().size());

        // Check each column has correct status and label
        var submittedCol = board.columns().get(0);
        assertEquals(RecruitmentStatus.SUBMITTED, submittedCol.status());
        assertEquals("Đã gửi", submittedCol.label());
        assertEquals(1, submittedCol.count());
        assertEquals(1, submittedCol.items().size());
        assertEquals("candidate1", submittedCol.items().get(0).candidateName());
        assertEquals(85.5, submittedCol.items().get(0).matchScore());

        var screeningCol = board.columns().get(1);
        assertEquals(RecruitmentStatus.SCREENING, screeningCol.status());
        assertEquals("Sàng lọc", screeningCol.label());
        assertEquals(1, screeningCol.count());

        var interviewCol = board.columns().get(2);
        assertEquals(RecruitmentStatus.INTERVIEW, interviewCol.status());
        assertEquals("Phỏng vấn", interviewCol.label());
        assertEquals(1, interviewCol.count());

        var offerCol = board.columns().get(3);
        assertEquals(RecruitmentStatus.OFFER, offerCol.status());
        assertEquals("Đã gửi Offer", offerCol.label());
        assertEquals(1, offerCol.count());

        var hiredCol = board.columns().get(4);
        assertEquals(RecruitmentStatus.HIRED, hiredCol.status());
        assertEquals("Nhận việc", hiredCol.label());
        assertEquals(1, hiredCol.count());

        var rejectedCol = board.columns().get(5);
        assertEquals(RecruitmentStatus.REJECTED, rejectedCol.status());
        assertEquals("Không đạt", rejectedCol.label());
        assertEquals(1, rejectedCol.count());
    }

    @Test
    void getBoardReturnsEmptyColumnsWhenNoRecruitments() {
        // Arrange
        UUID jobId = UUID.randomUUID();
        when(jobServiceClient.getJob(jobId, "Bearer token")).thenReturn(jobDetails());
        when(recruitmentRepository.findBoardDataByJobId(jobId)).thenReturn(List.of());

        // Act
        BoardDto.BoardResponse board = recruitmentService.getBoard(jobId, hr, "Bearer token");

        // Assert
        assertEquals(jobId, board.jobId());
        assertEquals(6, board.columns().size());
        for (var col : board.columns()) {
            assertEquals(0, col.count());
            assertEquals(0, col.items().size());
        }
    }

    @Test
    void getBoardForStaffAccess() {
        // Arrange
        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID recruitmentId = UUID.randomUUID();
        var row = new BoardRowProjectionTestImpl(recruitmentId, userId, "candidate@test.com", RecruitmentStatus.SUBMITTED, java.time.LocalDateTime.now(), jobId, "Test Job");

        when(jobServiceClient.getJob(jobId, "Bearer token")).thenReturn(new JobServiceClient.JobDetails("APPROVED", java.time.Instant.now().plusSeconds(3600), COMPANY_ID, List.of(), "Test Company"));
        when(recruitmentRepository.findBoardDataByJobId(jobId)).thenReturn(List.of(row));
        when(aiCareerServiceClient.getMatchScore(userId, jobId)).thenReturn(new RecruitmentMatchScoreResponse(userId, jobId, 80.0));
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(any())).thenReturn(List.of());

        UserPrincipal staff = new UserPrincipal(HR_ID, "STAFF", COMPANY_ID, "staff@test.com");

        // Act
        BoardDto.BoardResponse board = recruitmentService.getBoard(jobId, staff, "Bearer token");

        // Assert
        assertEquals(jobId, board.jobId());
        assertEquals("Test Job", board.jobTitle());
        assertEquals(6, board.columns().size());
        assertEquals(1, board.columns().get(0).count());
    }

    @Test
    void getBoardForbiddenForCandidate() {
        // Arrange
        UUID jobId = UUID.randomUUID();
        UserPrincipal candidate = new UserPrincipal(USER_ID, "CANDIDATE", null, CANDIDATE_EMAIL);

        // Act & Assert
        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.getBoard(jobId, candidate, "Bearer token"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    @Test
    void getBoardForbiddenForHrWithoutCompany() {
        // Arrange
        UUID jobId = UUID.randomUUID();
        UserPrincipal hrWithoutCompany = new UserPrincipal(HR_ID, "HR", null, "hr@test.com");

        // Act & Assert
        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.getBoard(jobId, hrWithoutCompany, "Bearer token"));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatus());
    }

    @Test
    void getBoardNotFoundForOtherCompanyHr() {
        // Arrange
        UUID jobId = UUID.randomUUID();
        UserPrincipal otherHr = new UserPrincipal(HR_ID, "HR", UUID.randomUUID(), "other@test.com");
        when(jobServiceClient.getJob(jobId, "Bearer token")).thenReturn(jobDetails());

        // Act & Assert
        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.getBoard(jobId, otherHr, "Bearer token"));

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatus());
    }

    // Test implementation of BoardRowProjection
    private record BoardRowProjectionTestImpl(
            UUID id,
            UUID userId,
            String candidateEmail,
            RecruitmentStatus status,
            java.time.LocalDateTime createdAt,
            UUID jobId,
            String jobTitle
    ) implements RecruitmentRepository.BoardRowProjection {
        @Override
        public UUID getId() {
            return id;
        }

        @Override
        public UUID getUserId() {
            return userId;
        }

        @Override
        public String getCandidateEmail() {
            return candidateEmail;
        }

        @Override
        public RecruitmentStatus getStatus() {
            return status;
        }

        @Override
        public java.time.LocalDateTime getCreatedAt() {
            return createdAt;
        }

        @Override
        public UUID getJobId() {
            return jobId;
        }

        @Override
        public String getJobTitle() {
            return jobTitle;
        }
    }

    private JobServiceClient.JobDetails jobDetails() {
        return new JobServiceClient.JobDetails("APPROVED", Instant.now().plusSeconds(3600), COMPANY_ID, List.of());
    }

    private InterviewRound round(Recruitment recruitment, int number) {
        InterviewRound round = new InterviewRound();
        round.setId(UUID.randomUUID());
        round.setRecruitment(recruitment);
        round.setRoundNo(number);
        round.setResult(InterviewRoundResult.PENDING);
        return round;
    }

    private Recruitment recruitmentWithStatus(RecruitmentStatus status) {
        Recruitment recruitment = new Recruitment();
        recruitment.setId(RECRUITMENT_ID);
        recruitment.setJob_id(JOB_ID);
        recruitment.setUser_id(USER_ID);
        recruitment.setStatus(status);
        return recruitment;
    }
}
