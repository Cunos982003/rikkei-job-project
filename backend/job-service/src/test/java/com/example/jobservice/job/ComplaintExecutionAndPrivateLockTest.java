package com.example.jobservice.job;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.CandidateLookupDto;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.IocBatchOptionDto;
import com.example.jobservice.job.catalog.SkillCatalogClient;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.dto.UpdateJobRequest;
import com.example.jobservice.job.service.ComplaintExecutionService;
import com.example.jobservice.job.service.JobService;
import com.example.jobservice.match.client.CandidateSkillClient;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ComplaintExecutionAndPrivateLockTest {

    @Mock private JobRepository jobRepository;
    @Mock private JobSkillRepository jobSkillRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private SkillCatalogClient skillCatalogClient;
    @Mock private AuthClient authClient;
    @Mock private JobEnrolledCandidateRepository enrolledRepository;
    @Mock private ComplaintExecutionLogRepository executionLogRepository;
    @Mock private InternDisciplinaryRestrictionRepository restrictionRepository;
    @Mock private InternalIocSyncClient iocSyncClient;
    @Mock private CandidateSkillClient candidateSkillClient;

    private JobService jobService;
    private ComplaintExecutionService executionService;

    private final UUID companyId = UUID.randomUUID();
    private final UUID hrId = UUID.randomUUID();
    private final UUID staffId = UUID.randomUUID();
    private final UUID mentorId = UUID.randomUUID();
    private final UUID jobId = UUID.randomUUID();
    private final UUID violatingUserId = UUID.randomUUID();
    private final UUID replacementUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-17T00:00:00Z"), ZoneOffset.UTC);
        jobService = new JobService(jobRepository, jobSkillRepository, companyRepository, skillCatalogClient, authClient, clock);
        jobService.setEnrolledCandidateRepository(enrolledRepository);
        jobService.setInternalIocSyncClient(iocSyncClient);

        executionService = new ComplaintExecutionService(
                jobRepository, companyRepository, enrolledRepository,
                executionLogRepository, restrictionRepository, iocSyncClient, candidateSkillClient);
        jobService.setComplaintExecutionService(executionService);
    }

    @Test
    void updateJob_blocksApprovedPrivateJd_butAllowsApprovedPublicJd() {
        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));

        Job privateApproved = new Job();
        privateApproved.setId(jobId);
        privateApproved.setCompanyId(companyId);
        privateApproved.setVisibility(JobVisibility.PRIVATE);
        privateApproved.setStatus(JobStatus.APPROVED);
        when(jobRepository.findByIdAndCompanyId(jobId, companyId)).thenReturn(Optional.of(privateApproved));

        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.test", "HR", "HR", companyId, false, null);
        UpdateJobRequest req = new UpdateJobRequest(
                "Title", "Pos", JobLevel.INTERN, JobType.INTERNSHIP, 2,
                "Hà Nội", null, WorkMode.HYBRID, null, null, null, null, null,
                LocalDate.of(2027, 2, 1), List.of(), "IOC-2026-B1", 12,
                JobVisibility.PRIVATE, mentorId, null, null, "IOC-2026-B1", "Đợt B1",
                List.of());

        assertThrows(ConflictException.class, () -> jobService.updateJob(jobId, hr, req));
        assertThrows(ConflictException.class, () -> jobService.replaceSkills(jobId, hr, List.of()));
        assertThrows(ConflictException.class, () -> jobService.updateEnrolledCandidates(jobId, hr, List.of(replacementUserId)));
    }

    @Test
    void executeComplaintAction_removeAndReplace_withSeriousViolation_suspendsBatchAndIsIdempotent() {
        UUID complaintId = UUID.randomUUID();
        Job job = new Job();
        job.setId(jobId);
        job.setCompanyId(companyId);
        job.setTitle("Private IOC Java");
        job.setPosition("Intern");
        job.setVisibility(JobVisibility.PRIVATE);
        job.setStatus(JobStatus.APPROVED);
        job.setIocBatchId("IOC-2026-B1");
        job.setIocBatchName("Đợt B1");
        job.setAssignedMentorId(mentorId);
        job.setAssignedMentorEmail("mentor1@rikkeijobs.test");

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        JobEnrolledCandidate violating = new JobEnrolledCandidate();
        violating.setJobId(jobId);
        violating.setUserId(violatingUserId);
        violating.setBatchId("IOC-2026-B1");
        violating.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);

        when(executionLogRepository.findById(complaintId)).thenReturn(Optional.empty());
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(restrictionRepository.findByUserIdAndActiveTrue(replacementUserId)).thenReturn(List.of());
        when(enrolledRepository.findByUserIdAndStatus(replacementUserId, JobEnrolledCandidate.STATUS_ACTIVE)).thenReturn(List.of());
        when(enrolledRepository.findByJobIdAndUserId(jobId, violatingUserId)).thenReturn(Optional.of(violating));
        when(enrolledRepository.findByJobIdAndUserId(jobId, replacementUserId)).thenReturn(Optional.empty());
        when(restrictionRepository.findBySourceComplaintId(complaintId)).thenReturn(Optional.empty());
        when(iocSyncClient.getCandidatesBatch(Set.of(replacementUserId)))
                .thenReturn(Map.of(replacementUserId, new CandidateLookupDto(replacementUserId, "Tran Van B", "b@test.com", "RA-JAVA")));
        when(iocSyncClient.unenrollPrivateJobIntern(eq(jobId), eq(violatingUserId), eq("IOC-2026-B1"), eq(staffId), any()))
                .thenReturn(new InternalIocSyncClient.SyncOutcome("SYNCED", List.of()));
        when(iocSyncClient.fetchIocBatches()).thenReturn(List.of(
                new IocBatchOptionDto("IOC-2026-B1", "Đợt B1", "IN_PROGRESS", "2026-09-15", "2026-12-07", 12)));
        when(iocSyncClient.syncPrivateJobEnrollment(any()))
                .thenReturn(new InternalIocSyncClient.SyncOutcome("SYNCED", List.of()));

        var res = executionService.executeComplaintAction(jobId, new ComplaintExecutionService.ExecuteComplaintActionRequest(
                complaintId,
                ComplaintExecutionService.ACTION_REMOVE_AND_REPLACE,
                ComplaintExecutionService.VIOLATION_SERIOUS,
                violatingUserId,
                replacementUserId,
                staffId,
                "Vi phạm nghiêm trọng cam kết dự án"
        ));

        assertEquals("SYNCED", res.syncStatus());
        assertFalse(res.idempotentReplay());
        assertEquals(InternDisciplinaryRestriction.TYPE_BATCH_SUSPENDED, res.appliedRestrictionType());
        assertEquals("Tran Van B", res.replacementCandidateName());
        assertEquals(JobEnrolledCandidate.STATUS_REMOVED, violating.getStatus());

        ArgumentCaptor<InternDisciplinaryRestriction> cap = ArgumentCaptor.forClass(InternDisciplinaryRestriction.class);
        verify(restrictionRepository).save(cap.capture());
        assertEquals(InternDisciplinaryRestriction.TYPE_BATCH_SUSPENDED, cap.getValue().getRestrictionType());
        assertEquals("IOC-2026-B1", cap.getValue().getScopeBatchId());

        // Idempotent replay test
        ComplaintExecutionLog savedLog = new ComplaintExecutionLog();
        savedLog.setComplaintId(complaintId);
        savedLog.setSyncStatus("SYNCED");
        savedLog.setReplacementUserId(replacementUserId);
        when(executionLogRepository.findById(complaintId)).thenReturn(Optional.of(savedLog));

        var replay = executionService.executeComplaintAction(jobId, new ComplaintExecutionService.ExecuteComplaintActionRequest(
                complaintId,
                ComplaintExecutionService.ACTION_REMOVE_AND_REPLACE,
                ComplaintExecutionService.VIOLATION_SERIOUS,
                violatingUserId,
                replacementUserId,
                staffId,
                "Replay"
        ));
        assertTrue(replay.idempotentReplay());
        assertEquals("SYNCED", replay.syncStatus());
    }

    @Test
    void executeComplaintAction_policyViolation_addsNoRestriction() {
        UUID complaintId = UUID.randomUUID();
        Job job = new Job();
        job.setId(jobId);
        job.setCompanyId(companyId);
        job.setTitle("Private IOC Java");
        job.setVisibility(JobVisibility.PRIVATE);
        job.setStatus(JobStatus.APPROVED);
        job.setIocBatchId("IOC-2026-B1");

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        JobEnrolledCandidate violating = new JobEnrolledCandidate();
        violating.setJobId(jobId);
        violating.setUserId(violatingUserId);
        violating.setBatchId("IOC-2026-B1");
        violating.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);

        when(executionLogRepository.findById(complaintId)).thenReturn(Optional.empty());
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(enrolledRepository.findByJobIdAndUserId(jobId, violatingUserId)).thenReturn(Optional.of(violating));
        when(iocSyncClient.unenrollPrivateJobIntern(eq(jobId), eq(violatingUserId), eq("IOC-2026-B1"), eq(staffId), any()))
                .thenReturn(new InternalIocSyncClient.SyncOutcome("SYNCED", List.of()));

        var res = executionService.executeComplaintAction(jobId, new ComplaintExecutionService.ExecuteComplaintActionRequest(
                complaintId,
                ComplaintExecutionService.ACTION_REMOVE_ONLY,
                ComplaintExecutionService.VIOLATION_POLICY,
                violatingUserId,
                null,
                staffId,
                "Đi muộn nhiều buổi"
        ));

        assertEquals("SYNCED", res.syncStatus());
        assertNull(res.appliedRestrictionType());
        verify(restrictionRepository, never()).save(any());
    }

    @Test
    void executeComplaintAction_blocksReplacementAlreadyActiveInSameBatch() {
        UUID complaintId = UUID.randomUUID();
        Job job = new Job();
        job.setId(jobId);
        job.setCompanyId(companyId);
        job.setVisibility(JobVisibility.PRIVATE);
        job.setStatus(JobStatus.APPROVED);
        job.setIocBatchId("IOC-2026-B1");

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        JobEnrolledCandidate activeElsewhere = new JobEnrolledCandidate();
        activeElsewhere.setJobId(UUID.randomUUID());
        activeElsewhere.setUserId(replacementUserId);
        activeElsewhere.setBatchId("IOC-2026-B1");
        activeElsewhere.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);

        when(executionLogRepository.findById(complaintId)).thenReturn(Optional.empty());
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(restrictionRepository.findByUserIdAndActiveTrue(replacementUserId)).thenReturn(List.of());
        when(enrolledRepository.findByUserIdAndStatus(replacementUserId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of(activeElsewhere));

        assertThrows(ConflictException.class, () -> executionService.executeComplaintAction(
                jobId,
                new ComplaintExecutionService.ExecuteComplaintActionRequest(
                        complaintId,
                        ComplaintExecutionService.ACTION_REMOVE_AND_REPLACE,
                        ComplaintExecutionService.VIOLATION_POLICY,
                        violatingUserId,
                        replacementUserId,
                        staffId,
                        "Thay người"
                )
        ));
    }

    @Test
    void validateCandidateEligibility_ignoresStaleEnrollmentOnClosedOrRejectedJobs() {
        UUID closedJobId = UUID.randomUUID();
        Job closedJob = new Job();
        closedJob.setId(closedJobId);
        closedJob.setStatus(JobStatus.CLOSED);

        JobEnrolledCandidate staleRow = new JobEnrolledCandidate();
        staleRow.setJobId(closedJobId);
        staleRow.setUserId(replacementUserId);
        staleRow.setBatchId("IOC-2026-B1");
        staleRow.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);

        when(restrictionRepository.findByUserIdAndActiveTrue(replacementUserId)).thenReturn(List.of());
        when(enrolledRepository.findByUserIdAndStatus(replacementUserId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of(staleRow));
        when(jobRepository.findAllById(Set.of(closedJobId))).thenReturn(List.of(closedJob));
        when(iocSyncClient.findActiveInternships(Set.of(replacementUserId))).thenReturn(Map.of());

        assertDoesNotThrow(() -> executionService.validateCandidateEligibility(
                replacementUserId, "IOC-2026-B1", jobId, null));
    }

    @Test
    void getEnrolledInternsDetail_usesBatchSummariesWithoutNPlusOneGetSkills() {
        Job job = new Job();
        job.setId(jobId);
        job.setCompanyId(companyId);
        job.setTitle("Private IOC");
        job.setVisibility(JobVisibility.PRIVATE);
        job.setStatus(JobStatus.APPROVED);
        job.setOwnerHrId(hrId);

        JobEnrolledCandidate row = new JobEnrolledCandidate();
        row.setJobId(jobId);
        row.setUserId(violatingUserId);
        row.setCandidateName("Sinh viên A");
        row.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(enrolledRepository.findByJobIdOrderByEnrolledAtAsc(jobId)).thenReturn(List.of(row));
        when(iocSyncClient.getCandidatesBatch(List.of(violatingUserId))).thenReturn(Map.of());
        when(candidateSkillClient.getBatchSummaries(List.of(violatingUserId))).thenReturn(List.of(
                new com.example.jobservice.match.dto.CandidateSummaryDto(
                        violatingUserId, "Sinh viên A", "Intern", null, "SE", 0, List.of())));

        UserPrincipal staff = new UserPrincipal(staffId, "staff@rikkei.vn", "Staff", "STAFF", null, false, null);
        var detail = executionService.getEnrolledInternsDetail(jobId, staff);

        assertEquals(1, detail.interns().size());
        verify(candidateSkillClient, times(1)).getBatchSummaries(List.of(violatingUserId));
        verify(candidateSkillClient, never()).getSkills(any());
    }
}
