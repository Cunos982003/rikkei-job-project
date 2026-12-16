package com.example.jobservice.job;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.service.InternalProposalService;
import com.example.jobservice.job.catalog.CatalogSkill;
import com.example.jobservice.job.catalog.SkillCatalogClient;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.dto.CreateJobRequest;
import com.example.jobservice.job.dto.JobResponse;
import com.example.jobservice.job.dto.JobSkillItem;
import com.example.jobservice.job.service.JobService;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PrivateJdAndProposalServiceTest {

    @Mock private JobRepository jobRepository;
    @Mock private JobSkillRepository jobSkillRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private SkillCatalogClient skillCatalogClient;
    @Mock private AuthClient authClient;
    @Mock private JobEnrolledCandidateRepository enrolledRepository;
    @Mock private InternalProposalService internalProposalService;
    @Mock private InternalIocSyncClient internalIocSyncClient;

    private JobService jobService;
    private final UUID companyId = UUID.randomUUID();
    private final UUID hrId = UUID.randomUUID();
    private final UUID mentorId = UUID.randomUUID();
    private final UUID enrolledCandidateId = UUID.randomUUID();
    private final UUID outsiderCandidateId = UUID.randomUUID();
    private final UUID proposalId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T00:00:00Z"), ZoneOffset.UTC);
        jobService = new JobService(jobRepository, jobSkillRepository, companyRepository, skillCatalogClient, authClient, clock);
        jobService.setEnrolledCandidateRepository(enrolledRepository);
        jobService.setInternalProposalService(internalProposalService);
        jobService.setInternalIocSyncClient(internalIocSyncClient);
        jobService.setPrivateRequireStaffApproval(false);
    }

    @Test
    void createPrivateJob_requiresMentorAndIocBatch() {
        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.test", "HR", "HR", companyId, false, null);
        CreateJobRequest missingMentor = new CreateJobRequest(
                "Thực tập nội bộ Java", "Java Intern", JobLevel.INTERN, JobType.INTERNSHIP, 3,
                "Hà Nội", null, WorkMode.HYBRID, null, null, null, null, null,
                LocalDate.of(2027, 1, 30), "IOC-2026-B1", 12,
                JobVisibility.PRIVATE, null, null, null, "IOC-2026-B1", "Đợt B1",
                null, List.of(enrolledCandidateId), null, false);

        assertThrows(BadRequestException.class, () -> jobService.createJob(hr, missingMentor));
    }

    @Test
    void createAndActivatePrivateJob_marksProposalAcceptedAndSyncsDownstream() {
        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

        UUID jobId = UUID.randomUUID();
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> {
            Job j = inv.getArgument(0);
            if (j.getId() == null) j.setId(jobId);
            return j;
        });
        when(authClient.getUserById(mentorId)).thenReturn(
                new AuthClient.AuthUserSummary(mentorId, "mentor1@rikkeijobs.test", "Phạm Minh Đức", "MENTOR"));
        when(skillCatalogClient.findByIdOrCode("JAVA_CORE")).thenReturn(
                Optional.of(new CatalogSkill("JAVA_CORE", "JAVA_CORE", "Java Core", "BACKEND")));
        when(enrolledRepository.findByJobId(jobId)).thenReturn(List.of());
        when(enrolledRepository.save(any(JobEnrolledCandidate.class))).thenAnswer(inv -> inv.getArgument(0));
        when(internalIocSyncClient.getCandidatesBatch(any())).thenReturn(Map.of());

        JobEnrolledCandidate activeRow = new JobEnrolledCandidate();
        activeRow.setJobId(jobId);
        activeRow.setUserId(enrolledCandidateId);
        activeRow.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);
        activeRow.setBatchId("IOC-2026-B1");
        when(enrolledRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(jobId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of(activeRow));
        when(internalIocSyncClient.syncPrivateJobEnrollment(any()))
                .thenReturn(new InternalIocSyncClient.SyncOutcome("SYNCED", List.of()));

        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.test", "HR", "HR", companyId, false, null);
        CreateJobRequest req = new CreateJobRequest(
                "Thực tập Java Banking", "Java Intern", JobLevel.INTERN, JobType.INTERNSHIP, 2,
                "Hà Nội", null, WorkMode.HYBRID, null, null, null, null, null,
                LocalDate.of(2027, 1, 30), "IOC-2026-B1", 12,
                JobVisibility.PRIVATE, mentorId, null, null, "IOC-2026-B1", "Đợt IOC B1",
                proposalId, List.of(enrolledCandidateId),
                List.of(new JobSkillItem("JAVA_CORE", true, 75)),
                true);

        JobResponse res = jobService.createJob(hr, req);
        assertEquals(JobVisibility.PRIVATE, res.visibility());
        assertEquals(JobStatus.APPROVED, res.status());
        assertEquals(mentorId, res.assignedMentorId());
        assertEquals("IOC-2026-B1", res.iocBatchId());
        verify(internalProposalService).markProposalAccepted(eq(proposalId), eq(companyId), eq(hrId), eq(jobId));
        verify(internalIocSyncClient).syncPrivateJobEnrollment(any());
    }

    @Test
    void getJob_privateJobBlocksOutsiderButAllowsMentorAndEnrolledCandidate() {
        UUID jobId = UUID.randomUUID();
        Job job = new Job();
        job.setId(jobId);
        job.setCompanyId(companyId);
        job.setTitle("Private IOC JD");
        job.setPosition("Intern");
        job.setLevel(JobLevel.INTERN);
        job.setType(JobType.INTERNSHIP);
        job.setWorkMode(WorkMode.HYBRID);
        job.setQuantity(2);
        job.setDeadline(LocalDate.of(2027, 1, 30));
        job.setVisibility(JobVisibility.PRIVATE);
        job.setStatus(JobStatus.APPROVED);
        job.setAssignedMentorId(mentorId);
        job.setAssignedMentorEmail("mentor1@rikkeijobs.test");

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(jobSkillRepository.findByJobId(jobId)).thenReturn(List.of());
        when(enrolledRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(jobId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of());
        when(enrolledRepository.existsByJobIdAndUserIdAndStatus(jobId, enrolledCandidateId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(true);
        when(enrolledRepository.existsByJobIdAndUserIdAndStatus(jobId, outsiderCandidateId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(false);

        UserPrincipal outsider = new UserPrincipal(outsiderCandidateId, "other@test.com", "Other", "CANDIDATE", null, false, null);
        assertThrows(ResourceNotFoundException.class, () -> jobService.getJob(jobId, outsider));

        UserPrincipal enrolled = new UserPrincipal(enrolledCandidateId, "c1@test.com", "C1", "CANDIDATE", null, false, null);
        assertEquals(jobId, jobService.getJob(jobId, enrolled).id());

        UserPrincipal mentor = new UserPrincipal(mentorId, "mentor1@rikkeijobs.test", "Mentor", "MENTOR", null, false, null);
        assertEquals(jobId, jobService.getJob(jobId, mentor).id());
    }
}
