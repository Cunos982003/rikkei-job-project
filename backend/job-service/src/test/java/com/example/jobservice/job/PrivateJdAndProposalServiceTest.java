package com.example.jobservice.job;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.service.InternalProposalService;
import com.example.jobservice.invitation.client.NotificationClient;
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
    @Mock private NotificationClient notificationClient;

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
        jobService.setNotificationClient(notificationClient);
    }

    @Test
    void createPrivateJob_allowsHrWithoutMentorOrBatch_andApproveRequiresThem() {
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

        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.test", "HR", "HR", companyId, false, null);
        CreateJobRequest withoutInternshipSetup = new CreateJobRequest(
                "Thực tập nội bộ Java", "Java Intern", JobLevel.INTERN, JobType.INTERNSHIP, 3,
                "Hà Nội", null, WorkMode.HYBRID, null, null, null, null, null,
                LocalDate.of(2027, 1, 30), null, null,
                JobVisibility.PRIVATE, null, null, null, null, null,
                null, List.of(), null, false);

        JobResponse created = jobService.createJob(hr, withoutInternshipSetup);
        assertEquals(JobVisibility.PRIVATE, created.visibility());
        assertNull(created.assignedMentorId());
        assertNull(created.iocBatchId());

        Job pendingMissingSetup = new Job();
        pendingMissingSetup.setId(jobId);
        pendingMissingSetup.setCompanyId(companyId);
        pendingMissingSetup.setTitle("Thực tập nội bộ Java");
        pendingMissingSetup.setPosition("Java Intern");
        pendingMissingSetup.setLevel(JobLevel.INTERN);
        pendingMissingSetup.setType(JobType.INTERNSHIP);
        pendingMissingSetup.setWorkMode(WorkMode.HYBRID);
        pendingMissingSetup.setQuantity(3);
        pendingMissingSetup.setDeadline(LocalDate.of(2027, 1, 30));
        pendingMissingSetup.setVisibility(JobVisibility.PRIVATE);
        pendingMissingSetup.setStatus(JobStatus.PENDING);
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(pendingMissingSetup));

        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "staff@rikkei.test", "Staff", "STAFF", null, false, null);
        assertThrows(BadRequestException.class, () -> jobService.approveJob(jobId, staff));
    }

    @Test
    void approvePrivateJob_acceptsStaffInternshipSetupAndSyncsIoc() {
        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

        UUID jobId = UUID.randomUUID();
        Job pendingJob = new Job();
        pendingJob.setId(jobId);
        pendingJob.setCompanyId(companyId);
        pendingJob.setTitle("Thực tập nội bộ Java");
        pendingJob.setPosition("Java Intern");
        pendingJob.setLevel(JobLevel.INTERN);
        pendingJob.setType(JobType.INTERNSHIP);
        pendingJob.setWorkMode(WorkMode.HYBRID);
        pendingJob.setQuantity(1);
        pendingJob.setDeadline(LocalDate.of(2027, 1, 30));
        pendingJob.setVisibility(JobVisibility.PRIVATE);
        pendingJob.setStatus(JobStatus.PENDING);

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(pendingJob));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jobSkillRepository.findByJobId(jobId)).thenReturn(List.of());
        when(authClient.getUserById(mentorId)).thenReturn(
                new AuthClient.AuthUserSummary(mentorId, "mentor1@rikkeijobs.test", "Phạm Minh Đức", "MENTOR"));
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

        UUID staffId = UUID.randomUUID();
        UserPrincipal staff = new UserPrincipal(staffId, "staff@rikkei.test", "Staff", "STAFF", null, false, null);
        com.example.jobservice.job.dto.ApproveJobRequest approveReq =
                new com.example.jobservice.job.dto.ApproveJobRequest(
                        "IOC-2026-B1", "Đợt IOC B1", 12, mentorId, null, null, List.of(enrolledCandidateId));

        JobResponse approved = jobService.approveJob(jobId, approveReq, staff);
        assertEquals(JobStatus.APPROVED, approved.status());
        assertEquals("IOC-2026-B1", approved.iocBatchId());
        assertEquals(mentorId, approved.assignedMentorId());
        verify(internalIocSyncClient).syncPrivateJobEnrollment(any());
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
        assertEquals(JobStatus.PENDING, res.status(), "Private JD must wait for Staff approval by default");
        assertEquals(mentorId, res.assignedMentorId());
        assertEquals("IOC-2026-B1", res.iocBatchId());
        verify(internalIocSyncClient, never()).syncPrivateJobEnrollment(any());

        // When Staff approves the PENDING Private JD -> APPROVED, proposal ACCEPTED, and IOC sync runs
        Job pendingJob = new Job();
        pendingJob.setId(jobId);
        pendingJob.setCompanyId(companyId);
        pendingJob.setTitle("Thực tập Java Banking");
        pendingJob.setPosition("Java Intern");
        pendingJob.setLevel(JobLevel.INTERN);
        pendingJob.setType(JobType.INTERNSHIP);
        pendingJob.setWorkMode(WorkMode.HYBRID);
        pendingJob.setQuantity(2);
        pendingJob.setDeadline(LocalDate.of(2027, 1, 30));
        pendingJob.setVisibility(JobVisibility.PRIVATE);
        pendingJob.setStatus(JobStatus.PENDING);
        pendingJob.setAssignedMentorId(mentorId);
        pendingJob.setAssignedMentorEmail("mentor1@rikkeijobs.test");
        pendingJob.setIocBatchId("IOC-2026-B1");
        pendingJob.setProposalId(proposalId);
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(pendingJob));
        when(jobSkillRepository.findByJobId(jobId)).thenReturn(List.of());

        UUID staffId = UUID.randomUUID();
        UserPrincipal staff = new UserPrincipal(staffId, "staff@rikkei.test", "Staff", "STAFF", null, false, null);
        JobResponse approved = jobService.approveJob(jobId, staff);
        assertEquals(JobStatus.APPROVED, approved.status());
        verify(internalProposalService).markProposalAccepted(eq(proposalId), eq(companyId), eq(staffId), eq(jobId));
        verify(internalIocSyncClient).syncPrivateJobEnrollment(any());
    }

    @Test
    void rejectPendingPrivateJob_doesNotActivateOrSyncDownstream() {
        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

        UUID jobId = UUID.randomUUID();
        Job pendingJob = new Job();
        pendingJob.setId(jobId);
        pendingJob.setCompanyId(companyId);
        pendingJob.setTitle("Private JD chờ duyệt");
        pendingJob.setPosition("Intern");
        pendingJob.setLevel(JobLevel.INTERN);
        pendingJob.setType(JobType.INTERNSHIP);
        pendingJob.setWorkMode(WorkMode.HYBRID);
        pendingJob.setQuantity(1);
        pendingJob.setDeadline(LocalDate.of(2027, 1, 30));
        pendingJob.setVisibility(JobVisibility.PRIVATE);
        pendingJob.setStatus(JobStatus.PENDING);
        pendingJob.setAssignedMentorId(mentorId);
        pendingJob.setIocBatchId("IOC-2026-B1");
        pendingJob.setProposalId(proposalId);

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(pendingJob));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jobSkillRepository.findByJobId(jobId)).thenReturn(List.of());

        UUID staffId = UUID.randomUUID();
        UserPrincipal staff = new UserPrincipal(staffId, "staff@rikkei.test", "Staff", "STAFF", null, false, null);
        JobResponse rejected = jobService.rejectJob(jobId, "Thiếu mô tả công việc", staff);

        assertEquals(JobStatus.REJECTED, rejected.status());
        assertEquals("Thiếu mô tả công việc", rejected.rejectedReason());
        verify(internalProposalService, never()).markProposalAccepted(any(), any(), any(), any());
        verify(internalIocSyncClient, never()).syncPrivateJobEnrollment(any());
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

    @Test
    void submitJob_publicNotifiesReviewers_privateActivatesWithoutReviewerNotification() {
        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

        UUID publicJobId = UUID.randomUUID();
        Job publicJob = new Job();
        publicJob.setId(publicJobId);
        publicJob.setCompanyId(companyId);
        publicJob.setTitle("Java Backend Developer");
        publicJob.setPosition("Backend");
        publicJob.setLevel(JobLevel.JUNIOR);
        publicJob.setType(JobType.FULLTIME);
        publicJob.setVisibility(JobVisibility.PUBLIC);
        publicJob.setStatus(JobStatus.DRAFT);
        publicJob.setDeadline(LocalDate.of(2027, 1, 30));

        JobSkill reqSkill = new JobSkill();
        reqSkill.setJobId(publicJobId);
        reqSkill.setSkillId("JAVA");
        reqSkill.setSkillCode("JAVA");
        reqSkill.setSkillName("Java");
        reqSkill.setRequired(true);
        reqSkill.setMinScore(70);

        UUID reviewerId = UUID.randomUUID();
        when(jobRepository.findByIdAndCompanyId(publicJobId, companyId)).thenReturn(Optional.of(publicJob));
        when(jobSkillRepository.findByJobId(publicJobId)).thenReturn(List.of(reqSkill));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));
        when(authClient.listReviewerUserIds()).thenReturn(List.of(reviewerId));
        when(enrolledRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(publicJobId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of());

        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.test", "HR", "HR", companyId, false, null);
        JobResponse publicRes = jobService.submitJob(publicJobId, hr);
        assertEquals(JobStatus.PENDING, publicRes.status());
        verify(notificationClient, timeout(2000)).sendJobPendingNotification(reviewerId, publicJobId, "Rikkeisoft", "Java Backend Developer");

        UUID privateJobId = UUID.randomUUID();
        Job privateJob = new Job();
        privateJob.setId(privateJobId);
        privateJob.setCompanyId(companyId);
        privateJob.setTitle("IOC Java Intern Private");
        privateJob.setPosition("Intern");
        privateJob.setLevel(JobLevel.INTERN);
        privateJob.setType(JobType.INTERNSHIP);
        privateJob.setVisibility(JobVisibility.PRIVATE);
        privateJob.setStatus(JobStatus.DRAFT);
        privateJob.setAssignedMentorId(mentorId);
        privateJob.setAssignedMentorName("Phạm Minh Đức");
        privateJob.setIocBatchId("IOC-2026-B1");
        privateJob.setDeadline(LocalDate.of(2027, 1, 30));

        JobSkill privateSkill = new JobSkill();
        privateSkill.setJobId(privateJobId);
        privateSkill.setSkillId("JAVA");
        privateSkill.setSkillCode("JAVA");
        privateSkill.setSkillName("Java");
        privateSkill.setRequired(true);
        privateSkill.setMinScore(60);

        when(jobRepository.findByIdAndCompanyId(privateJobId, companyId)).thenReturn(Optional.of(privateJob));
        when(jobSkillRepository.findByJobId(privateJobId)).thenReturn(List.of(privateSkill));
        when(enrolledRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(privateJobId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of());
        UUID directProposalId = UUID.randomUUID();
        when(internalProposalService.ensureProposalForDirectPrivateJob(
                eq(privateJob), any(), eq(hrId), any(), eq(false)))
                .thenReturn(directProposalId);

        JobResponse privateRes = jobService.submitJob(privateJobId, hr);
        assertEquals(JobStatus.PENDING, privateRes.status());
        assertEquals(directProposalId, privateRes.proposalId());
        verify(internalProposalService).ensureProposalForDirectPrivateJob(
                eq(privateJob), any(), eq(hrId), any(), eq(false));
        verify(notificationClient, timeout(2000)).sendJobPendingNotification(
                reviewerId, privateJobId, "Rikkeisoft", "IOC Java Intern Private");
        verify(internalIocSyncClient, never()).syncPrivateJobEnrollment(any());
    }

    @Test
    void tc02_updateEnrolledCandidates_rejectsCandidateWithActiveInternshipElsewhere() {
        UUID privateJobId = UUID.randomUUID();
        UUID otherJobId = UUID.randomUUID();
        UUID candId = UUID.randomUUID();
        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.vn", "HR", "HR", companyId, false, null);

        Job privateJob = new Job();
        privateJob.setId(privateJobId);
        privateJob.setCompanyId(companyId);
        privateJob.setTitle("Private IOC Intern");
        privateJob.setPosition("Intern");
        privateJob.setLevel(JobLevel.INTERN);
        privateJob.setType(JobType.INTERNSHIP);
        privateJob.setVisibility(JobVisibility.PRIVATE);
        privateJob.setStatus(JobStatus.DRAFT);
        privateJob.setIocBatchId("IOC-2026-B1");

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkei");
        company.setStatus(CompanyStatus.ACTIVE);

        when(jobRepository.findByIdAndCompanyId(privateJobId, companyId)).thenReturn(Optional.of(privateJob));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(enrolledRepository.findByJobId(privateJobId)).thenReturn(List.of());
        when(internalIocSyncClient.getCandidatesBatch(any())).thenReturn(Map.of());
        when(internalIocSyncClient.findActiveInternships(any())).thenReturn(Map.of(
                candId, new InternalIocSyncClient.ActiveInternshipMatch(candId, otherJobId, "Other Intern", "IOC-2026-B1", "PLACEMENT")));

        assertThrows(ConflictException.class,
                () -> jobService.updateEnrolledCandidates(privateJobId, hr, List.of(candId)));
    }

    @Test
    void privateJob_blocksOtherHrFromViewingOrEditingWhileOwnerAndPublicRemainAccessible() {
        UUID otherHrId = UUID.randomUUID();
        UserPrincipal ownerHr = new UserPrincipal(hrId, "hr1@rikkei.vn", "HR 1", "HR", companyId, false, null);
        UserPrincipal siblingHr = new UserPrincipal(otherHrId, "hr2@rikkei.vn", "HR 2", "HR", companyId, false, null);

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

        UUID privateJobId = UUID.randomUUID();
        Job privateJob = new Job();
        privateJob.setId(privateJobId);
        privateJob.setCompanyId(companyId);
        privateJob.setTitle("Private IOC Restricted");
        privateJob.setPosition("Backend Intern");
        privateJob.setLevel(JobLevel.INTERN);
        privateJob.setType(JobType.INTERNSHIP);
        privateJob.setWorkMode(WorkMode.HYBRID);
        privateJob.setQuantity(2);
        privateJob.setDeadline(LocalDate.of(2027, 1, 30));
        privateJob.setVisibility(JobVisibility.PRIVATE);
        privateJob.setStatus(JobStatus.DRAFT);
        privateJob.setOwnerHrId(hrId);

        UUID publicJobId = UUID.randomUUID();
        Job publicJob = new Job();
        publicJob.setId(publicJobId);
        publicJob.setCompanyId(companyId);
        publicJob.setTitle("Public Job");
        publicJob.setPosition("Java Dev");
        publicJob.setLevel(JobLevel.JUNIOR);
        publicJob.setType(JobType.FULLTIME);
        publicJob.setWorkMode(WorkMode.ONSITE);
        publicJob.setQuantity(2);
        publicJob.setDeadline(LocalDate.of(2027, 1, 30));
        publicJob.setVisibility(JobVisibility.PUBLIC);
        publicJob.setStatus(JobStatus.DRAFT);
        publicJob.setOwnerHrId(hrId);

        when(jobRepository.findById(privateJobId)).thenReturn(Optional.of(privateJob));
        when(jobRepository.findByIdAndCompanyId(privateJobId, companyId)).thenReturn(Optional.of(privateJob));
        when(jobRepository.findById(publicJobId)).thenReturn(Optional.of(publicJob));
        when(jobSkillRepository.findByJobId(any())).thenReturn(List.of());
        when(enrolledRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(privateJobId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of());
        when(jobRepository.findByCompanyIdAndVisibility(companyId, JobVisibility.PRIVATE))
                .thenReturn(List.of(privateJob));

        // Owner HR can view
        assertEquals(hrId, jobService.getJob(privateJobId, ownerHr).ownerHrId());

        // Sibling HR in same company cannot view or mutate Private JD
        assertThrows(com.example.jobservice.common.exception.ForbiddenException.class,
                () -> jobService.getJob(privateJobId, siblingHr));
        assertThrows(com.example.jobservice.common.exception.ForbiddenException.class,
                () -> jobService.replaceSkills(privateJobId, siblingHr, List.of()));
        assertThrows(com.example.jobservice.common.exception.ForbiddenException.class,
                () -> jobService.submitJob(privateJobId, siblingHr));
        assertThrows(com.example.jobservice.common.exception.ForbiddenException.class,
                () -> jobService.closeJob(privateJobId, siblingHr));
        assertThrows(com.example.jobservice.common.exception.ForbiddenException.class,
                () -> jobService.updateEnrolledCandidates(privateJobId, siblingHr, List.of()));
        assertThrows(com.example.jobservice.common.exception.ForbiddenException.class,
                () -> jobService.resyncPrivateJobIoc(privateJobId, siblingHr));

        // Public JD in same company remains visible to sibling HR
        assertEquals(publicJobId, jobService.getJob(publicJobId, siblingHr).id());

        // Internal private owners endpoint data includes ownerHrId
        var owners = jobService.getPrivateJobOwnersByCompany(companyId);
        assertEquals(1, owners.size());
        assertEquals(hrId, owners.get(0).ownerHrId());
    }

    @Test
    void activateStaffProposedPrivateJobInTx_usesForUpdateAndRejectsNonDraftWhenDraftRequired() {
        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

        UUID jobId = UUID.randomUUID();
        Job rejectedPrivateJob = new Job();
        rejectedPrivateJob.setId(jobId);
        rejectedPrivateJob.setCompanyId(companyId);
        rejectedPrivateJob.setTitle("Staff Proposed Private");
        rejectedPrivateJob.setPosition("Intern");
        rejectedPrivateJob.setLevel(JobLevel.INTERN);
        rejectedPrivateJob.setType(JobType.INTERNSHIP);
        rejectedPrivateJob.setWorkMode(WorkMode.HYBRID);
        rejectedPrivateJob.setQuantity(1);
        rejectedPrivateJob.setDeadline(LocalDate.of(2027, 1, 30));
        rejectedPrivateJob.setVisibility(JobVisibility.PRIVATE);
        rejectedPrivateJob.setStatus(JobStatus.REJECTED);
        rejectedPrivateJob.setAssignedMentorId(mentorId);
        rejectedPrivateJob.setIocBatchId("IOC-2026-B1");

        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.test", "HR", "HR", companyId, false, null);
        when(jobRepository.findByIdAndCompanyIdForUpdate(jobId, companyId)).thenReturn(Optional.of(rejectedPrivateJob));

        assertThrows(ConflictException.class,
                () -> jobService.activateStaffProposedPrivateJobInTx(jobId, hr, true));
        verify(jobRepository).findByIdAndCompanyIdForUpdate(jobId, companyId);
        verify(jobRepository, never()).findById(any());
        verify(jobRepository, never()).findByIdAndCompanyId(any(), any());
    }
}
