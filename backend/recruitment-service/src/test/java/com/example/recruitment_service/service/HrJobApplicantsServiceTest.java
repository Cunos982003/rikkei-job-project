package com.example.recruitment_service.service;

import com.example.recruitment_service.entity.EmploymentRecord;
import com.example.recruitment_service.entity.InternshipPlacement;
import com.example.recruitment_service.entity.Recruitment;
import com.example.recruitment_service.enums.RecruitmentStatus;
import com.example.recruitment_service.exception.ApiException;
import com.example.recruitment_service.integration.JobServiceClient;
import com.example.recruitment_service.integration.JobServiceClient.JobDetails;
import com.example.recruitment_service.integration.UserClient;
import com.example.recruitment_service.repository.EmploymentRecordRepository;
import com.example.recruitment_service.repository.InternshipPlacementRepository;
import com.example.recruitment_service.repository.RecruitmentRepository;
import com.example.recruitment_service.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HrJobApplicantsServiceTest {

    @Mock private RecruitmentRepository recruitmentRepository;
    @Mock private EmploymentRecordRepository employmentRecordRepository;
    @Mock private InternshipPlacementRepository placementRepository;
    @Mock private JobServiceClient jobServiceClient;
    @Mock private UserClient userClient;

    private HrJobApplicantsService service;

    @BeforeEach
    void setUp() {
        service = new HrJobApplicantsService(
                recruitmentRepository,
                employmentRecordRepository,
                placementRepository,
                jobServiceClient,
                userClient);
    }

    @Test
    void listJobApplicants_rejectsOtherCompanyHr() {
        UUID jobId = UUID.randomUUID();
        UUID hrCompanyId = UUID.randomUUID();
        UUID ownerCompanyId = UUID.randomUUID();
        UserPrincipal hr = new UserPrincipal(UUID.randomUUID(), "HR", hrCompanyId, "hr@other.vn");

        when(jobServiceClient.getJob(eq(jobId), any(), any(), any()))
                .thenReturn(new JobDetails("APPROVED", null, ownerCompanyId, List.of(), "Other Corp", "Java Dev", "FULLTIME"));

        assertThatThrownBy(() -> service.listJobApplicants(jobId, null, "ALL", null, 0, 15, hr, null, null, "HR"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void listJobApplicants_groupsPhasesFiltersKeywordAndPaginates() {
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UserPrincipal hr = new UserPrincipal(UUID.randomUUID(), "HR", companyId, "hr@rikkei.vn");

        UUID c1 = UUID.randomUUID(); // WORKING (onboard confirmed)
        UUID c2 = UUID.randomUUID(); // PASSED (OFFER)
        UUID c3 = UUID.randomUUID(); // FAILED (REJECTED)
        UUID c4 = UUID.randomUUID(); // IN_PROGRESS (INTERVIEW)
        UUID c5 = UUID.randomUUID(); // COMPLETED (placement COMPLETED)

        Recruitment r1 = makeRecruitment(jobId, companyId, c1, "an@test.vn", RecruitmentStatus.HIRED, "DIRECT_APPLY");
        Recruitment r2 = makeRecruitment(jobId, companyId, c2, "binh@test.vn", RecruitmentStatus.OFFER, "DIRECT_APPLY");
        Recruitment r3 = makeRecruitment(jobId, companyId, c3, "cuong@test.vn", RecruitmentStatus.REJECTED, "DIRECT_APPLY");
        Recruitment r4 = makeRecruitment(jobId, companyId, c4, "dung@test.vn", RecruitmentStatus.INTERVIEW, "DIRECT_APPLY");
        Recruitment r5 = makeRecruitment(jobId, companyId, c5, "em@test.vn", RecruitmentStatus.HIRED, "INTERNAL_IOC");

        EmploymentRecord er1 = new EmploymentRecord();
        er1.setApplicationId(r1.getId());
        er1.setJobId(jobId);
        er1.setUserId(c1);
        er1.setStartDate(LocalDate.now());
        er1.setConfirmedAt(Instant.now());

        InternshipPlacement p5 = new InternshipPlacement();
        p5.setApplicationId(r5.getId());
        p5.setJobId(jobId);
        p5.setUserId(c5);
        p5.setBatchId("IOC-2026-B1");
        p5.setStatus(InternshipPlacement.Status.COMPLETED);

        when(jobServiceClient.getJob(eq(jobId), any(), any(), any()))
                .thenReturn(new JobDetails("APPROVED", null, companyId, List.of(), "Rikkei", "Intern", "INTERNSHIP"));
        when(recruitmentRepository.findByJobIdOrderByCreatedAtDesc(jobId))
                .thenReturn(List.of(r1, r2, r3, r4, r5));
        when(userClient.getUserNamesByIds(any())).thenReturn(Map.of(
                c1, "Nguyen Van An",
                c2, "Tran Thi Binh",
                c3, "Le Van Cuong",
                c4, "Pham Minh Dung",
                c5, "Hoang Thi Em"));
        when(employmentRecordRepository.findByJobId(jobId)).thenReturn(List.of(er1));
        when(placementRepository.findByJobIdOrderByPlacedAtDesc(jobId)).thenReturn(List.of(p5));
        when(recruitmentRepository.findBoardDataByJobId(jobId)).thenReturn(List.of());

        var allRes = service.listJobApplicants(jobId, null, "ALL", null, 0, 15, hr, null, null, "HR");
        assertThat(allRes.counts().all()).isEqualTo(5);
        assertThat(allRes.counts().working()).isEqualTo(1);
        assertThat(allRes.counts().completed()).isEqualTo(1);
        assertThat(allRes.counts().passed()).isEqualTo(1);
        assertThat(allRes.counts().inProgress()).isEqualTo(1);
        assertThat(allRes.counts().failed()).isEqualTo(1);

        var failedRes = service.listJobApplicants(jobId, null, "FAILED", null, 0, 15, hr, null, null, "HR");
        assertThat(failedRes.items()).hasSize(1);
        assertThat(failedRes.items().get(0).candidateName()).isEqualTo("Le Van Cuong");

        var searchRes = service.listJobApplicants(jobId, "binh", "ALL", null, 0, 15, hr, null, null, "HR");
        assertThat(searchRes.items()).hasSize(1);
        assertThat(searchRes.items().get(0).workPhase()).isEqualTo("PASSED");
    }

    private static Recruitment makeRecruitment(
            UUID jobId, UUID companyId, UUID userId, String email, RecruitmentStatus status, String source) {
        Recruitment r = new Recruitment();
        r.setId(UUID.randomUUID());
        r.setJob_id(jobId);
        r.setCompany_id(companyId);
        r.setUser_id(userId);
        r.setCandidate_email(email);
        r.setStatus(status);
        r.setSource(source);
        r.setCreated_at(LocalDateTime.now());
        r.setUpdated_at(LocalDateTime.now());
        return r;
    }
}
