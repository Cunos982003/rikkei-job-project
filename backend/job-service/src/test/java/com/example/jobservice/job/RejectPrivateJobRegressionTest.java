package com.example.jobservice.job;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.service.InternalProposalService;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.job.catalog.SkillCatalogClient;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.dto.JobResponse;
import com.example.jobservice.job.service.JobService;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RejectPrivateJobRegressionTest {

    @Mock private JobRepository jobRepository;
    @Mock private JobSkillRepository jobSkillRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private SkillCatalogClient skillCatalogClient;
    @Mock private AuthClient authClient;
    @Mock private JobEnrolledCandidateRepository enrolledRepository;
    @Mock private InternalProposalService internalProposalService;
    @Mock private InternalIocSyncClient internalIocSyncClient;
    @Mock private NotificationClient notificationClient;

    @Test
    @DisplayName("JOB-02 regression: rejectJob trên Private JD chỉ đặt REJECTED, không accept proposal, không sync downstream và không gửi thông báo kích hoạt")
    void rejectPrivateJob_onlySetsRejectedAndNeverActivatesProposalSyncOrNotifications() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"), ZoneOffset.UTC);
        JobService jobService = new JobService(
                jobRepository, jobSkillRepository, companyRepository, skillCatalogClient, authClient, clock);
        jobService.setEnrolledCandidateRepository(enrolledRepository);
        jobService.setInternalProposalService(internalProposalService);
        jobService.setInternalIocSyncClient(internalIocSyncClient);
        jobService.setNotificationClient(notificationClient);

        UUID companyId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);

        Job pendingPrivateJob = new Job();
        pendingPrivateJob.setId(jobId);
        pendingPrivateJob.setCompanyId(companyId);
        pendingPrivateJob.setTitle("Private IOC Intern");
        pendingPrivateJob.setPosition("Backend Intern");
        pendingPrivateJob.setLevel(JobLevel.INTERN);
        pendingPrivateJob.setType(JobType.INTERNSHIP);
        pendingPrivateJob.setWorkMode(WorkMode.HYBRID);
        pendingPrivateJob.setQuantity(2);
        pendingPrivateJob.setDeadline(LocalDate.of(2027, 2, 1));
        pendingPrivateJob.setVisibility(JobVisibility.PRIVATE);
        pendingPrivateJob.setStatus(JobStatus.PENDING);
        pendingPrivateJob.setAssignedMentorId(mentorId);
        pendingPrivateJob.setAssignedMentorEmail("mentor@test.local");
        pendingPrivateJob.setAssignedMentorName("Mentor IOC");
        pendingPrivateJob.setIocBatchId("IOC-2026-B1");
        pendingPrivateJob.setProposalId(proposalId);

        JobEnrolledCandidate activeIntern = new JobEnrolledCandidate();
        activeIntern.setJobId(jobId);
        activeIntern.setUserId(UUID.randomUUID());
        activeIntern.setBatchId("IOC-2026-B1");
        activeIntern.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(pendingPrivateJob));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(jobSkillRepository.findByJobId(jobId)).thenReturn(List.of());
        when(enrolledRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(jobId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of(activeIntern));

        UserPrincipal staff = UserPrincipal.of(staffId, "staff@test.local", "Cán bộ vận hành", "ROLE_STAFF", null);
        JobResponse response = jobService.rejectJob(jobId, "Nội dung mô tả JD nội bộ chưa đầy đủ", staff);

        assertThat(response.status()).isEqualTo(JobStatus.REJECTED);
        assertThat(response.rejectedReason()).isEqualTo("Nội dung mô tả JD nội bộ chưa đầy đủ");
        assertThat(pendingPrivateJob.getStatus()).isEqualTo(JobStatus.REJECTED);

        verify(internalProposalService, never()).markProposalAccepted(any(), any(), any(), any());
        verify(internalProposalService, never()).markStaffProposalPendingReapproval(any(), any(), any(), any());
        verify(internalIocSyncClient, never()).syncPrivateJobEnrollment(any());
        verify(notificationClient, after(200).never()).sendSystemNotification(any(), any(), any(), any(), any());
        verify(notificationClient, timeout(1000)).sendNotification(
                eq(mentorId),
                eq("MENTOR"),
                eq("JOB_REVIEWED"),
                contains("chưa được duyệt"),
                contains("Nội dung mô tả JD nội bộ chưa đầy đủ"),
                eq("/mentor/internal-proposals"),
                anyMap(),
                anyString());
        verifyNoInteractions(internalIocSyncClient);
    }
}

