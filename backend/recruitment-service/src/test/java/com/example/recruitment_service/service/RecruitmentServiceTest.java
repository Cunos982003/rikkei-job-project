package com.example.recruitment_service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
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
import com.example.recruitment_service.dto.CreateInterviewRoundRequest;
import com.example.recruitment_service.dto.RecruitmentMatchScoreResponse;
import com.example.recruitment_service.dto.TransitionRequest;
import com.example.recruitment_service.dto.UpdateInterviewRoundRequest;
import com.example.recruitment_service.entity.InterviewRound;
import com.example.recruitment_service.entity.InterviewRoundScoreEdit;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.entity.RecruitmentStatusHistory;
import com.example.recruitment_service.enums.InterviewRoundResult;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AiCareerServiceClient;
import com.example.recruitment_service.integration.CvServiceClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.NotificationClient;
import com.example.recruitment_service.repository.InterviewRoundRepository;
import com.example.recruitment_service.repository.InterviewRoundScoreEditRepository;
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
    private InterviewRoundScoreEditRepository scoreEditRepository;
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
        when(jobServiceClient.getJob(eq(JOB_ID), eq(USER_ID.toString()), eq("CANDIDATE"), any())).thenReturn(new JobServiceClient.JobDetails(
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

        var result = recruitmentService.recruit(JOB_ID, request, candidate, "Bearer token", USER_ID.toString(), "CANDIDATE");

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
    void recruitUsesFallbackPdfSnapshotWhenNoCvSelected() {
        when(jobServiceClient.getJob(eq(JOB_ID), eq(USER_ID.toString()), eq("CANDIDATE"), any())).thenReturn(jobDetails());
        when(recruitmentRepository.existsActiveByJobAndUser(JOB_ID, USER_ID, RecruitmentStatus.WITHDRAWN))
                .thenReturn(false);
        when(recruitmentRepository.save(any(Recruitment.class))).thenAnswer(invocation -> {
            Recruitment recruitment = invocation.getArgument(0);
            recruitment.setId(RECRUITMENT_ID);
            return recruitment;
        });
        when(snapshotStorage.store(eq(RECRUITMENT_ID), any()))
                .thenReturn("/recruitments/" + RECRUITMENT_ID + "/cv-snapshot");

        var result = recruitmentService.recruit(
                JOB_ID,
                new ApplyRequest(null, "Please consider my recruitment"),
                candidate,
                "Bearer token",
                USER_ID.toString(),
                "CANDIDATE");

        assertEquals(RecruitmentStatus.SUBMITTED, result.status());
        assertEquals("/recruitments/" + RECRUITMENT_ID + "/cv-snapshot", result.cvSnapshotUrl());
        verify(cvServiceClient, never()).downloadPdf(any(), any());
        verify(snapshotStorage).store(eq(RECRUITMENT_ID), argThat(bytes -> bytes != null && bytes.length > 0));
    }

    @Test
    void recruitStoresCompanySnapshotFromJob() {
        when(jobServiceClient.getJob(eq(JOB_ID), eq(USER_ID.toString()), eq("CANDIDATE"), any())).thenReturn(jobDetails());
        when(recruitmentRepository.existsActiveByJobAndUser(JOB_ID, USER_ID, RecruitmentStatus.WITHDRAWN))
                .thenReturn(false);
        when(recruitmentRepository.save(any(Recruitment.class))).thenAnswer(invocation -> {
            Recruitment recruitment = invocation.getArgument(0);
            recruitment.setId(RECRUITMENT_ID);
            return recruitment;
        });
        when(cvServiceClient.downloadPdf(CV_ID, "Bearer token")).thenReturn(new byte[] {'%', 'P', 'D', 'F', '-'});
        when(snapshotStorage.store(eq(RECRUITMENT_ID), any())).thenReturn("/snapshot");

        recruitmentService.recruit(JOB_ID, request, candidate, "Bearer token", USER_ID.toString(), "CANDIDATE");

        verify(recruitmentRepository, times(2))
                .save(argThat(saved -> COMPANY_ID.equals(saved.getCompany_id())));
    }

    @Test
    void recruitRejectsSecondActiveRecruitmentForSameJob() {
        when(jobServiceClient.getJob(eq(JOB_ID), eq(USER_ID.toString()), eq("CANDIDATE"), any())).thenReturn(new JobServiceClient.JobDetails(
                "APPROVED", Instant.now().plusSeconds(172800), UUID.randomUUID(), List.of()));
        when(recruitmentRepository.existsActiveByJobAndUser(JOB_ID, USER_ID, RecruitmentStatus.WITHDRAWN))
                .thenReturn(true);

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.recruit(JOB_ID, request, candidate, "", USER_ID.toString(), "CANDIDATE"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(cvServiceClient, never()).downloadPdf(any(), any());
        verify(recruitmentRepository, never()).save(any());
    }

    @Test
    void recruitAllowsNewRecruitmentAfterPreviousOneWasWithdrawn() {
        when(jobServiceClient.getJob(eq(JOB_ID), eq(USER_ID.toString()), eq("CANDIDATE"), any())).thenReturn(new JobServiceClient.JobDetails(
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

        var result = recruitmentService.recruit(JOB_ID, request, candidate, "", USER_ID.toString(), "CANDIDATE");

        assertEquals(RecruitmentStatus.SUBMITTED, result.status());
        verify(recruitmentRepository, atLeastOnce()).existsActiveByJobAndUser(JOB_ID, USER_ID, RecruitmentStatus.WITHDRAWN);
        verify(historyRepository).save(any(RecruitmentStatusHistory.class));
    }

    @Test
    void recruitRejectsUnapprovedJob() {
        when(jobServiceClient.getJob(eq(JOB_ID), eq(USER_ID.toString()), eq("CANDIDATE"), any())).thenReturn(new JobServiceClient.JobDetails(
                "PENDING", Instant.now().plusSeconds(172800), UUID.randomUUID(), List.of()));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.recruit(JOB_ID, request, candidate, "Bearer token", USER_ID.toString(), "CANDIDATE"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(cvServiceClient, never()).downloadPdf(any(), any());
        verify(recruitmentRepository, never()).save(any());
    }

    @Test
    void recruitRejectsExpiredJob() {
        when(jobServiceClient.getJob(eq(JOB_ID), eq(USER_ID.toString()), eq("CANDIDATE"), any())).thenReturn(new JobServiceClient.JobDetails(
                "APPROVED", Instant.now().minusSeconds(1), UUID.randomUUID(), List.of()));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.recruit(JOB_ID, request, candidate, "Bearer token", USER_ID.toString(), "CANDIDATE"));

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

        byte[] result = recruitmentService.getCvSnapshot(RECRUITMENT_ID, candidate, "", USER_ID.toString(), "CANDIDATE");

        assertArrayEquals(submittedPdf, result);
        verify(snapshotStorage).read(RECRUITMENT_ID);
        verify(cvServiceClient, never()).downloadPdf(any(), any());
    }

    @Test
    void recruitRejectsCandidateWithoutEmailBeforeCallingJobService() {
        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.recruit(JOB_ID, request, candidateWithoutEmail, "Bearer token", USER_ID.toString(), "CANDIDATE"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(jobServiceClient, never()).getJob(any(), any(), any());
        verify(recruitmentRepository, never()).save(any());
    }

    @Test
    void transitionPersistsStatusHistoryAndPublishesCandidateEvent() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(recruitmentRepository.findByIdForUpdate(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());
        when(transitionPolicy.allows(RecruitmentStatus.SUBMITTED, RecruitmentStatus.SCREENING)).thenReturn(true);
        when(recruitmentRepository.save(recruitment)).thenReturn(recruitment);

        var result = recruitmentService.transition(
                RECRUITMENT_ID, new TransitionRequest(RecruitmentStatus.SCREENING, "Resume review complete"), hr, "Bearer token", HR_ID.toString(), "HR");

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
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());
        when(transitionPolicy.allows(RecruitmentStatus.SUBMITTED, RecruitmentStatus.HIRED)).thenReturn(false);

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.transition(
                        RECRUITMENT_ID, new TransitionRequest(RecruitmentStatus.HIRED, "No"), hr, "Bearer token", HR_ID.toString(), "HR"));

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
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID))
                .thenReturn(List.of(round(recruitment, 1), round(recruitment, 2)));
        when(interviewRoundRepository.save(any(InterviewRound.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = recruitmentService.createRound(
                RECRUITMENT_ID, new CreateInterviewRoundRequest("Technical Interview", null, null), hr, "Bearer token", HR_ID.toString(), "HR");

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
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.updateRound(
                        RECRUITMENT_ID,
                        ROUND_ID,
                        new UpdateInterviewRoundRequest(InterviewRoundResult.PASS, 101, null, null),
                        hr,
                        "Bearer token", HR_ID.toString(), "HR"));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatus());
        verify(interviewRoundRepository, never()).save(any());
    }

    @Test
    void deletesRoundAndRenumberRemainingRounds() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        InterviewRound r1 = round(recruitment, 1);
        InterviewRound r2 = round(recruitment, 2);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());
        when(interviewRoundRepository.findById(ROUND_ID)).thenReturn(java.util.Optional.of(r1));
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID)).thenReturn(List.of(r2));

        recruitmentService.deleteRound(RECRUITMENT_ID, ROUND_ID, hr, "Bearer token", HR_ID.toString(), "HR");

        verify(interviewRoundRepository).delete(r1);
        assertEquals(1, r2.getRoundNo());
        verify(interviewRoundRepository).save(r2);
    }

    @Test
    void rejectsRoundWriteOutsideInterview() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SCREENING);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.createRound(
                        RECRUITMENT_ID, new CreateInterviewRoundRequest("Technical Interview", null, null), hr, "Bearer token", HR_ID.toString(), "HR"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        verify(interviewRoundRepository, never()).save(any());
    }

    @Test
    void rejectsLegacyTransitionWithoutCandidateEmail() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.transition(
                        RECRUITMENT_ID, new TransitionRequest(RecruitmentStatus.SCREENING, "advance"), hr, "Bearer token", HR_ID.toString(), "HR"));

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
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());
        when(aiCareerServiceClient.getMatchScore(USER_ID, JOB_ID))
                .thenReturn(new RecruitmentMatchScoreResponse(USER_ID, JOB_ID, 87.5));
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID))
                .thenReturn(List.of(round(recruitment, 1)));
        when(historyRepository.findHistory(RECRUITMENT_ID)).thenReturn(List.of(history));

        var result = recruitmentService.getReviewDetails(RECRUITMENT_ID, hr, "Bearer token", HR_ID.toString(), "HR");

        assertEquals(USER_ID, result.candidateId());
        assertEquals(CANDIDATE_EMAIL, result.candidateEmail());
        assertEquals("A thoughtful cover letter", result.coverLetter());
        assertEquals("/snapshots/" + RECRUITMENT_ID, result.cvSnapshotUrl());
        assertEquals(87.5, result.score());
        assertEquals(1, result.rounds().size());
        assertEquals(1, result.history().size());
        verify(jobServiceClient).getJobInternal(JOB_ID);
        verify(aiCareerServiceClient).getMatchScore(USER_ID, JOB_ID);
    }

    @Test
    void hidesRecruitmentFromOtherCompanyHr() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());
        UserPrincipal otherHr = new UserPrincipal(HR_ID, "HR", UUID.randomUUID(), "other@example.test");

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.getReviewDetails(RECRUITMENT_ID, otherHr, "Bearer token", HR_ID.toString(), "HR"));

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
    void returnsNullScoreWhenAiUpstreamFails() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        recruitment.setCompany_id(COMPANY_ID);
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());
        when(aiCareerServiceClient.getMatchScore(USER_ID, JOB_ID)).thenThrow(
                new ApiException(HttpStatus.BAD_GATEWAY, "AI Career service is unavailable", "UPSTREAM_ERROR"));

        var result = recruitmentService.getReviewDetails(RECRUITMENT_ID, hr, "Bearer token", HR_ID.toString(), "HR");

        assertNull(result.score());
        verify(jobServiceClient).getJobInternal(JOB_ID);
        verify(aiCareerServiceClient).getMatchScore(USER_ID, JOB_ID);
    }

    @Test
    void returnsReviewDetailsWithNullScoreWhenAiMatchScoreNotFound() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.HIRED);
        recruitment.setCompany_id(COMPANY_ID);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "STAFF", null, "staff1@rikkeijobs.test");
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(aiCareerServiceClient.getMatchScore(USER_ID, JOB_ID))
                .thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Match score not found", "NOT_FOUND"));
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID))
                .thenReturn(List.of());
        when(historyRepository.findHistory(RECRUITMENT_ID)).thenReturn(List.of());

        var result = recruitmentService.getReviewDetails(RECRUITMENT_ID, staff, "Bearer token", staff.id().toString(), "STAFF");

        assertEquals(USER_ID, result.candidateId());
        assertEquals(CANDIDATE_EMAIL, result.candidateEmail());
        assertNull(result.score());
        verify(aiCareerServiceClient).getMatchScore(USER_ID, JOB_ID);
    }

    @Test
    void allowsStaffAndAdminToReadCvSnapshot() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.HIRED);
        byte[] submittedPdf = new byte[] {'%', 'P', 'D', 'F', '-', 2};
        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "STAFF", null, "staff1@rikkeijobs.test");
        UserPrincipal admin = new UserPrincipal(UUID.randomUUID(), "ADMIN", null, "admin1@rikkeijobs.test");
        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(snapshotStorage.read(RECRUITMENT_ID)).thenReturn(submittedPdf);

        assertArrayEquals(submittedPdf, recruitmentService.getCvSnapshot(RECRUITMENT_ID, staff, "", staff.id().toString(), "STAFF"));
        assertArrayEquals(submittedPdf, recruitmentService.getCvSnapshot(RECRUITMENT_ID, admin, "", admin.id().toString(), "ADMIN"));
    }

    @Test
    void initialScoreDoesNotRequireEditReasonAndKeepsEditCountZero() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        InterviewRound existingRound = round(recruitment, 1);
        existingRound.setId(ROUND_ID);
        existingRound.setName("Technical");

        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());
        when(interviewRoundRepository.findById(ROUND_ID)).thenReturn(java.util.Optional.of(existingRound));
        when(interviewRoundRepository.save(any(InterviewRound.class))).thenAnswer(inv -> inv.getArgument(0));

        recruitmentService.setInterviewRoundScoreEditRepository(scoreEditRepository);
        InterviewRound saved = recruitmentService.updateRound(
                RECRUITMENT_ID,
                ROUND_ID,
                new UpdateInterviewRoundRequest(InterviewRoundResult.PASS, 85, "Tốt", null, null),
                hr,
                "Bearer token",
                HR_ID.toString(),
                "HR");

        assertEquals(InterviewRoundResult.PASS, saved.getResult());
        assertEquals(85, saved.getScore());
        assertEquals(0, saved.getScoreEditCount());
        verify(scoreEditRepository, never()).save(any(InterviewRoundScoreEdit.class));
    }

    @Test
    void editingScoredRoundRequiresReasonAndLocksAfterTwoEdits() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        InterviewRound existingRound = round(recruitment, 1);
        existingRound.setId(ROUND_ID);
        existingRound.setName("Technical");
        existingRound.setResult(InterviewRoundResult.PASS);
        existingRound.setScore(80);
        existingRound.setScoreEditCount(0);

        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(jobDetails());
        when(interviewRoundRepository.findById(ROUND_ID)).thenReturn(java.util.Optional.of(existingRound));
        when(interviewRoundRepository.save(any(InterviewRound.class))).thenAnswer(inv -> inv.getArgument(0));
        when(scoreEditRepository.save(any(InterviewRoundScoreEdit.class))).thenAnswer(inv -> inv.getArgument(0));

        recruitmentService.setInterviewRoundScoreEditRepository(scoreEditRepository);

        // Sửa điểm thiếu lý do -> 400 Bad Request
        ApiException missingReason = assertThrows(
                ApiException.class,
                () -> recruitmentService.updateRound(
                        RECRUITMENT_ID,
                        ROUND_ID,
                        new UpdateInterviewRoundRequest(InterviewRoundResult.PASS, 88, "Cập nhật", null, "   "),
                        hr,
                        "Bearer token",
                        HR_ID.toString(),
                        "HR"));
        assertEquals(HttpStatus.BAD_REQUEST, missingReason.getStatus());
        assertEquals("ROUND_SCORE_EDIT_REASON_REQUIRED", missingReason.getCode());

        // Lần sửa 1 hợp lệ
        InterviewRound afterEdit1 = recruitmentService.updateRound(
                RECRUITMENT_ID,
                ROUND_ID,
                new UpdateInterviewRoundRequest(InterviewRoundResult.PASS, 88, "Cập nhật lần 1", null, "Bổ sung điểm live coding"),
                hr,
                "Bearer token",
                HR_ID.toString(),
                "HR");
        assertEquals(1, afterEdit1.getScoreEditCount());
        assertEquals(88, afterEdit1.getScore());

        // Lần sửa 2 hợp lệ
        InterviewRound afterEdit2 = recruitmentService.updateRound(
                RECRUITMENT_ID,
                ROUND_ID,
                new UpdateInterviewRoundRequest(InterviewRoundResult.FAIL, 62, "Cập nhật lần 2", null, "Điều chỉnh lại tiêu chí hệ thống"),
                hr,
                "Bearer token",
                HR_ID.toString(),
                "HR");
        assertEquals(2, afterEdit2.getScoreEditCount());
        assertEquals(InterviewRoundResult.FAIL, afterEdit2.getResult());

        verify(scoreEditRepository, times(2)).save(any(InterviewRoundScoreEdit.class));
        verify(historyRepository, times(2)).save(any(RecruitmentStatusHistory.class));

        // Lần sửa 3 -> bị khóa (409 Conflict)
        ApiException lockedEx = assertThrows(
                ApiException.class,
                () -> recruitmentService.updateRound(
                        RECRUITMENT_ID,
                        ROUND_ID,
                        new UpdateInterviewRoundRequest(InterviewRoundResult.PASS, 90, "Sửa tiếp", null, "Thử sửa lần 3"),
                        hr,
                        "Bearer token",
                        HR_ID.toString(),
                        "HR"));
        assertEquals(HttpStatus.CONFLICT, lockedEx.getStatus());
        assertEquals("ROUND_SCORE_EDIT_LOCKED", lockedEx.getCode());
    }

    @Test
    void transition_offerToHired_blocksInternshipWhenCandidateHasActiveInternship() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.OFFER);
        recruitment.setCompany_id(COMPANY_ID);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        CandidateInternshipEligibilityService eligibilityService = org.mockito.Mockito.mock(CandidateInternshipEligibilityService.class);
        recruitmentService.setEligibilityService(eligibilityService);

        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(recruitmentRepository.findByIdForUpdate(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(new JobServiceClient.JobDetails(
                "APPROVED", Instant.now().plusSeconds(3600), COMPANY_ID, List.of(), "Rikkei", "Backend Intern", "INTERNSHIP"));
        when(transitionPolicy.allows(RecruitmentStatus.OFFER, RecruitmentStatus.HIRED)).thenReturn(true);
        when(eligibilityService.getActiveInternship(USER_ID)).thenReturn(java.util.Optional.of(
                new CandidateInternshipEligibilityService.ActiveInternshipInfo(
                        USER_ID, true, "PLACEMENT", UUID.randomUUID(), "Other Intern", UUID.randomUUID(), "IOC-B1", "PLACED")));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> recruitmentService.transition(
                        RECRUITMENT_ID, new TransitionRequest(RecruitmentStatus.HIRED, "Hired"),
                        hr, "Bearer token", HR_ID.toString(), "HR"));

        assertEquals(HttpStatus.CONFLICT, exception.getStatus());
        assertEquals("ACTIVE_INTERNSHIP_EXISTS", exception.getCode());
        assertEquals(RecruitmentStatus.OFFER, recruitment.getStatus());
        verify(recruitmentRepository, never()).save(any());
    }

    @Test
    void closedJobBlocksMutationsAndWithdrawWhileAllowingReviewDetailsAndExpired() {
        Recruitment recruitment = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        recruitment.setCandidate_email(CANDIDATE_EMAIL);
        JobServiceClient.JobDetails closedJob =
                new JobServiceClient.JobDetails("CLOSED", Instant.now().plusSeconds(3600), COMPANY_ID, List.of());

        when(recruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(recruitmentRepository.findForUserById(RECRUITMENT_ID, USER_ID)).thenReturn(java.util.Optional.of(recruitment));
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(closedJob);
        when(interviewRoundRepository.findByRecruitment_IdOrderByRoundNoAsc(RECRUITMENT_ID)).thenReturn(List.of());
        when(historyRepository.findHistory(RECRUITMENT_ID)).thenReturn(List.of());

        // Read-only review details vẫn xem được bình thường và có jobStatus = CLOSED
        var reviewDetails = recruitmentService.getReviewDetails(
                RECRUITMENT_ID, hr, "Bearer token", HR_ID.toString(), "HR");
        assertEquals("CLOSED", reviewDetails.jobStatus());

        // Mọi mutation đều bị chặn 409 JOB_CLOSED
        ApiException transitionEx = assertThrows(
                ApiException.class,
                () -> recruitmentService.transition(
                        RECRUITMENT_ID,
                        new TransitionRequest(RecruitmentStatus.REJECTED, "Đóng"),
                        hr,
                        "Bearer token",
                        HR_ID.toString(),
                        "HR"));
        assertEquals(HttpStatus.CONFLICT, transitionEx.getStatus());
        assertEquals("JOB_CLOSED", transitionEx.getCode());

        ApiException roundEx = assertThrows(
                ApiException.class,
                () -> recruitmentService.createRound(
                        RECRUITMENT_ID,
                        new CreateInterviewRoundRequest("Vòng 1", "hr@example.test", null),
                        hr,
                        "Bearer token",
                        HR_ID.toString(),
                        "HR"));
        assertEquals(HttpStatus.CONFLICT, roundEx.getStatus());
        assertEquals("JOB_CLOSED", roundEx.getCode());

        ApiException withdrawEx = assertThrows(
                ApiException.class,
                () -> recruitmentService.withdraw(RECRUITMENT_ID, "Không tham gia nữa", candidate));
        assertEquals(HttpStatus.CONFLICT, withdrawEx.getStatus());
        assertEquals("JOB_CLOSED", withdrawEx.getCode());

        // Khi JD ở trạng thái EXPIRED (hết hạn nhận hồ sơ), ứng viên đã nộp vẫn rút đơn được bình thường
        JobServiceClient.JobDetails expiredJob =
                new JobServiceClient.JobDetails("EXPIRED", Instant.now().minusSeconds(3600), COMPANY_ID, List.of());
        when(jobServiceClient.getJobInternal(JOB_ID)).thenReturn(expiredJob);
        when(recruitmentRepository.save(any(Recruitment.class))).thenAnswer(inv -> inv.getArgument(0));
        var withdrawn = recruitmentService.withdraw(RECRUITMENT_ID, "Chuyển công việc khác", candidate);
        assertEquals(RecruitmentStatus.WITHDRAWN, withdrawn.status());
    }

    @Test
    void notifyCandidatesJobClosedSendsOncePerActiveApplicant() {
        NotificationClient notificationClient = org.mockito.Mockito.mock(NotificationClient.class);
        com.example.recruitment_service.websocket.InterviewRoomSignalingHandler signalingHandler =
                org.mockito.Mockito.mock(com.example.recruitment_service.websocket.InterviewRoomSignalingHandler.class);
        recruitmentService.setNotificationClient(notificationClient);
        recruitmentService.setSignalingHandler(signalingHandler);

        Recruitment activeApp = recruitmentWithStatus(RecruitmentStatus.INTERVIEW);
        Recruitment dupActiveApp = recruitmentWithStatus(RecruitmentStatus.SUBMITTED);
        dupActiveApp.setId(UUID.randomUUID());
        Recruitment rejectedApp = recruitmentWithStatus(RecruitmentStatus.REJECTED);
        rejectedApp.setId(UUID.randomUUID());
        rejectedApp.setUser_id(UUID.randomUUID());

        com.example.recruitment_service.entity.InterviewSchedule liveSchedule =
                new com.example.recruitment_service.entity.InterviewSchedule();
        UUID liveScheduleId = UUID.randomUUID();
        liveSchedule.setId(liveScheduleId);
        when(interviewScheduleRepository.findScheduledByRecruitmentId(activeApp.getId()))
                .thenReturn(List.of(liveSchedule));

        when(recruitmentRepository.findByJobIdOrderByCreatedAtDesc(JOB_ID))
                .thenReturn(List.of(activeApp, dupActiveApp, rejectedApp));

        int notified = recruitmentService.notifyCandidatesJobClosed(JOB_ID, "Java Backend", "Đã đủ chỉ tiêu");
        assertEquals(1, notified);
        verify(signalingHandler, times(1)).closeRoom(liveScheduleId, "Tin tuyển dụng đã đóng");
        verify(notificationClient, times(1)).sendNotification(
                eq(USER_ID),
                eq("CANDIDATE"),
                eq("APPLICATION_STATUS_CHANGED"),
                eq("Tin tuyển dụng đã đóng"),
                org.mockito.ArgumentMatchers.contains("Java Backend"),
                eq("/candidate/recruitments"),
                any(),
                eq("job-closed-app:" + JOB_ID + ":" + RECRUITMENT_ID));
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
