package com.example.recruitment_service.service;

import com.example.recruitment_service.dto.ApplyRequest;
import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.AiCareerServiceClient;
import com.example.recruitment_service.integration.CvServiceClient;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.JobServiceClient.JobDetails;
import com.example.recruitment_service.integration.PmBatchClient;
import com.example.recruitment_service.integration.UserClient;
import com.example.recruitment_service.repository.*;
import com.example.recruitment_service.security.UserPrincipal;
import com.example.recruitment_service.service.CandidateInternshipEligibilityService.ActiveInternshipInfo;
import com.example.recruitment_service.service.InternshipPlacementService.InternalEnrollCandidateItem;
import com.example.recruitment_service.service.InternshipPlacementService.InternalIocEnrollRequest;
import com.example.recruitment_service.service.InternshipPlacementService.PlaceInternRequest;
import com.example.recruitment_service.storage.CvSnapshotStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternshipMutualExclusionTest {

    @Mock private RecruitmentRepository recruitmentRepository;
    @Mock private RecruitmentStatusHistoryRepository historyRepository;
    @Mock private InterviewRoundRepository interviewRoundRepository;
    @Mock private InterviewSlotRepository interviewSlotRepository;
    @Mock private InterviewScheduleRepository interviewScheduleRepository;
    @Mock private OfferRepository offerRepository;
    @Mock private EmploymentRecordRepository employmentRecordRepository;
    @Mock private JobServiceClient jobServiceClient;
    @Mock private AiCareerServiceClient aiCareerServiceClient;
    @Mock private CvServiceClient cvServiceClient;
    @Mock private CvSnapshotStorage snapshotStorage;
    @Mock private ApplicationEventPublisher eventPublisher;
    @Mock private InternshipPlacementRepository placementRepository;
    @Mock private PmBatchClient pmBatchClient;
    @Mock private UserClient userClient;
    @Mock private CandidateInternshipEligibilityService eligibilityService;

    private RecruitmentService recruitmentService;
    private InternshipPlacementService placementService;

    @BeforeEach
    void setUp() {
        recruitmentService = new RecruitmentService(
                recruitmentRepository,
                historyRepository,
                interviewRoundRepository,
                interviewSlotRepository,
                interviewScheduleRepository,
                offerRepository,
                employmentRecordRepository,
                new RecruitmentTransitionPolicy(),
                jobServiceClient,
                aiCareerServiceClient,
                cvServiceClient,
                snapshotStorage,
                eventPublisher,
                null);
        recruitmentService.setEligibilityService(eligibilityService);

        placementService = new InternshipPlacementService(
                placementRepository,
                recruitmentRepository,
                pmBatchClient,
                userClient,
                "http://localhost:8085",
                "http://localhost:8082",
                "token");
        placementService.setEligibilityService(eligibilityService);
    }

    @Test
    void tc01_applyInternshipBlockedWhenActiveInternshipExists_butFulltimeAllowed() {
        UUID userId = UUID.randomUUID();
        UUID internJobId = UUID.randomUUID();
        UUID fulltimeJobId = UUID.randomUUID();
        UserPrincipal candidate = new UserPrincipal(userId, "cand@test.com", null, "CANDIDATE");

        when(jobServiceClient.getJob(eq(internJobId), any(), any(), any()))
                .thenReturn(new JobDetails("APPROVED", Instant.now().plus(7, ChronoUnit.DAYS), UUID.randomUUID(), List.of(), "Rikkei", "Backend Intern", "INTERNSHIP"));
        when(eligibilityService.getActiveInternship(userId))
                .thenReturn(Optional.of(new ActiveInternshipInfo(userId, true, "PLACEMENT", UUID.randomUUID(), "Java IOC", UUID.randomUUID(), "IOC-2026-B1", "PLACED")));

        assertThatThrownBy(() -> recruitmentService.recruit(
                internJobId, new ApplyRequest(null, "cover"), candidate, null, userId.toString(), "CANDIDATE"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(api.getCode()).isEqualTo("ACTIVE_INTERNSHIP_EXISTS");
                });

        when(jobServiceClient.getJob(eq(fulltimeJobId), any(), any(), any()))
                .thenReturn(new JobDetails("APPROVED", Instant.now().plus(7, ChronoUnit.DAYS), UUID.randomUUID(), List.of(), "Rikkei", "Java Dev", "FULLTIME"));
        when(recruitmentRepository.save(any(Recruitment.class))).thenAnswer(inv -> {
            Recruitment r = inv.getArgument(0);
            if (r.getId() == null) r.setId(UUID.randomUUID());
            return r;
        });

        var summary = recruitmentService.recruit(
                fulltimeJobId, new ApplyRequest(null, "cover"), candidate, null, userId.toString(), "CANDIDATE");
        assertThat(summary).isNotNull();
    }

    @Test
    void recruit_rechecksActiveInternshipInsideWriteTxAndBlocksToctouRace() {
        UUID userId = UUID.randomUUID();
        UUID internJobId = UUID.randomUUID();
        UserPrincipal candidate = new UserPrincipal(userId, "cand@test.com", null, "CANDIDATE");

        when(jobServiceClient.getJob(eq(internJobId), any(), any(), any()))
                .thenReturn(new JobDetails("APPROVED", Instant.now().plus(7, ChronoUnit.DAYS), UUID.randomUUID(), List.of(), "Rikkei", "Backend Intern", "INTERNSHIP"));
        when(recruitmentRepository.existsActiveByJobAndUser(internJobId, userId, RecruitmentStatus.WITHDRAWN))
                .thenReturn(false);
        when(eligibilityService.getActiveInternship(userId))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(new ActiveInternshipInfo(
                        userId, true, "HIRED_RECRUITMENT", UUID.randomUUID(), "Java IOC", UUID.randomUUID(), "IOC-2026-B1", "HIRED")));

        assertThatThrownBy(() -> recruitmentService.recruit(
                internJobId, new ApplyRequest(null, "cover"), candidate, null, userId.toString(), "CANDIDATE"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(api.getCode()).isEqualTo("ACTIVE_INTERNSHIP_EXISTS");
                });

        verify(recruitmentRepository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void tc02_placeInternAndBulkEnrollBlockedWhenActiveElsewhere() {
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        Recruitment hired = new Recruitment();
        hired.setId(UUID.randomUUID());
        hired.setUser_id(userId);
        hired.setJob_id(jobId);
        hired.setCandidate_email("cand@test.com");
        hired.setStatus(RecruitmentStatus.HIRED);

        when(recruitmentRepository.findByJobIdAndUserIdAndStatus(jobId, userId, RecruitmentStatus.HIRED))
                .thenReturn(Optional.of(hired));
        when(eligibilityService.isEligibleForInternship(userId, jobId)).thenReturn(false);

        assertThatThrownBy(() -> placementService.placeIntern(new PlaceInternRequest(jobId, userId, "IOC-2026-B1"), UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(api.getCode()).isEqualTo("ACTIVE_INTERNSHIP_EXISTS");
                });

        InternalIocEnrollRequest bulkReq = new InternalIocEnrollRequest(
                jobId, UUID.randomUUID(), "IOC-2026-B1", UUID.randomUUID(), "mentor@test.com", UUID.randomUUID(),
                List.of(new InternalEnrollCandidateItem(userId, "cand@test.com", "Candidate")));

        var bulkRes = placementService.bulkEnrollInternalIoc(bulkReq);
        assertThat(bulkRes.enrolledCount()).isZero();
        assertThat(bulkRes.acceptedUserIds()).isEmpty();
        assertThat(bulkRes.rejected()).hasSize(1);
        assertThat(bulkRes.rejected().get(0).userId()).isEqualTo(userId);
        assertThat(bulkRes.rejected().get(0).code()).isEqualTo("ACTIVE_INTERNSHIP_EXISTS");
    }

    @Test
    void tc04_concurrentUniqueConstraintMapsToActiveInternshipExists() {
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        Recruitment hired = new Recruitment();
        hired.setId(UUID.randomUUID());
        hired.setUser_id(userId);
        hired.setJob_id(jobId);
        hired.setCandidate_email("cand@test.com");
        hired.setStatus(RecruitmentStatus.HIRED);

        when(recruitmentRepository.findByJobIdAndUserIdAndStatus(jobId, userId, RecruitmentStatus.HIRED))
                .thenReturn(Optional.of(hired));
        when(eligibilityService.isEligibleForInternship(userId, jobId)).thenReturn(true);
        when(placementRepository.save(any(InternshipPlacement.class))).thenThrow(new DataIntegrityViolationException("uq_internship_placements_active_user"));

        assertThatThrownBy(() -> placementService.placeIntern(new PlaceInternRequest(jobId, userId, "IOC-2026-B1"), UUID.randomUUID()))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException api = (ApiException) ex;
                    assertThat(api.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(api.getCode()).isEqualTo("ACTIVE_INTERNSHIP_EXISTS");
                });
    }

    @Test
    void tc05_completePlacementTransitionsToCompleted() {
        UUID placementId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        InternshipPlacement p = new InternshipPlacement();
        p.setId(placementId);
        p.setJobId(UUID.randomUUID());
        p.setUserId(UUID.randomUUID());
        p.setApplicationId(UUID.randomUUID());
        p.setBatchId("IOC-2026-B1");
        p.setStatus(InternshipPlacement.Status.PLACED);

        when(placementRepository.findById(placementId)).thenReturn(Optional.of(p));
        when(placementRepository.save(any(InternshipPlacement.class))).thenAnswer(inv -> inv.getArgument(0));

        var res = placementService.completePlacement(placementId, actorId);
        assertThat(res.status()).isEqualTo("COMPLETED");
        verify(placementRepository).save(p);
        assertThat(p.getCompletedBy()).isEqualTo(actorId);
        assertThat(p.getCompletedAt()).isNotNull();
    }
}
