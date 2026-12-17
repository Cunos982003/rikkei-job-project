package com.example.recruitment_service.service;

import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.JobServiceClient.JobDetails;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.service.CandidateInternshipEligibilityService.ActiveInternshipInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CandidateInternshipEligibilityServiceTest {

    @Mock
    private InternshipPlacementRepository placementRepository;

    @Mock
    private RecruitmentRepository recruitmentRepository;

    @Mock
    private JobServiceClient jobServiceClient;

    private CandidateInternshipEligibilityService service;

    @BeforeEach
    void setUp() {
        service = new CandidateInternshipEligibilityService(placementRepository, recruitmentRepository);
        service.setJobServiceClient(jobServiceClient);
    }

    @Test
    void getActiveInternship_returnsPlacementWhenPlaced() {
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        InternshipPlacement placement = new InternshipPlacement();
        placement.setId(UUID.randomUUID());
        placement.setUserId(userId);
        placement.setJobId(jobId);
        placement.setBatchId("IOC-2026-B1");
        placement.setStatus(InternshipPlacement.Status.PLACED);

        when(placementRepository.findFirstByUserIdAndStatusOrderByPlacedAtDesc(userId, InternshipPlacement.Status.PLACED))
                .thenReturn(Optional.of(placement));
        when(jobServiceClient.getJob(eq(jobId), any(), eq("STAFF")))
                .thenReturn(new JobDetails("APPROVED", null, null, null, "Rikkei", "Java Intern", "INTERNSHIP"));

        Optional<ActiveInternshipInfo> result = service.getActiveInternship(userId);

        assertThat(result).isPresent();
        assertThat(result.get().hasActiveInternship()).isTrue();
        assertThat(result.get().source()).isEqualTo("PLACEMENT");
        assertThat(result.get().jobTitle()).isEqualTo("Java Intern");
        assertThat(service.isEligibleForInternship(userId, UUID.randomUUID())).isFalse();
        assertThat(service.isEligibleForInternship(userId, jobId)).isTrue();
    }

    @Test
    void getActiveInternship_returnsHiredInternshipAndIgnoresFulltime() {
        UUID userId = UUID.randomUUID();
        UUID fulltimeJobId = UUID.randomUUID();
        UUID internJobId = UUID.randomUUID();

        Recruitment fulltimeRec = new Recruitment();
        fulltimeRec.setId(UUID.randomUUID());
        fulltimeRec.setUser_id(userId);
        fulltimeRec.setJob_id(fulltimeJobId);
        fulltimeRec.setStatus(RecruitmentStatus.HIRED);

        Recruitment internRec = new Recruitment();
        internRec.setId(UUID.randomUUID());
        internRec.setUser_id(userId);
        internRec.setJob_id(internJobId);
        internRec.setStatus(RecruitmentStatus.HIRED);

        when(placementRepository.findFirstByUserIdAndStatusOrderByPlacedAtDesc(userId, InternshipPlacement.Status.PLACED))
                .thenReturn(Optional.empty());
        when(recruitmentRepository.findForUserAndStatus(userId, RecruitmentStatus.HIRED))
                .thenReturn(List.of(fulltimeRec, internRec));
        when(placementRepository.findByUserIdOrderByPlacedAtDesc(userId)).thenReturn(List.of());
        when(jobServiceClient.getJob(eq(fulltimeJobId), any(), eq("STAFF")))
                .thenReturn(new JobDetails("APPROVED", null, null, null, "Rikkei", "Java Dev", "FULLTIME"));
        when(jobServiceClient.getJob(eq(internJobId), any(), eq("STAFF")))
                .thenReturn(new JobDetails("APPROVED", null, null, null, "Rikkei", "FE Intern", "INTERNSHIP"));

        Optional<ActiveInternshipInfo> result = service.getActiveInternship(userId);

        assertThat(result).isPresent();
        assertThat(result.get().source()).isEqualTo("HIRED_RECRUITMENT");
        assertThat(result.get().jobId()).isEqualTo(internJobId);
    }

    @Test
    void getActiveInternship_returnsEmptyWhenCompletedOrCancelled() {
        UUID userId = UUID.randomUUID();
        UUID internJobId = UUID.randomUUID();
        UUID appId = UUID.randomUUID();

        Recruitment internRec = new Recruitment();
        internRec.setId(appId);
        internRec.setUser_id(userId);
        internRec.setJob_id(internJobId);
        internRec.setStatus(RecruitmentStatus.HIRED);

        InternshipPlacement completed = new InternshipPlacement();
        completed.setUserId(userId);
        completed.setJobId(internJobId);
        completed.setApplicationId(appId);
        completed.setStatus(InternshipPlacement.Status.COMPLETED);

        when(placementRepository.findFirstByUserIdAndStatusOrderByPlacedAtDesc(userId, InternshipPlacement.Status.PLACED))
                .thenReturn(Optional.empty());
        when(recruitmentRepository.findForUserAndStatus(userId, RecruitmentStatus.HIRED))
                .thenReturn(List.of(internRec));
        when(placementRepository.findByUserIdOrderByPlacedAtDesc(userId))
                .thenReturn(List.of(completed));

        assertThat(service.getActiveInternship(userId)).isEmpty();
        assertThat(service.isEligibleForInternship(userId, UUID.randomUUID())).isTrue();
    }
}
