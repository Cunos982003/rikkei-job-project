package com.example.jobservice.internalproposal;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.auth.client.AuthHrAccount;
import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposal;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposalCandidate;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposalMessage;
import com.example.jobservice.internalproposal.domain.ProposalStatus;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.*;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalCandidateRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalMessageRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalRepository;
import com.example.jobservice.internalproposal.service.InternalProposalService;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.dto.JobSkillItem;
import com.example.jobservice.job.service.JobService;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StaffPrivateJdProposalTest {

    @Mock private InternalInternshipProposalRepository proposalRepository;
    @Mock private InternalInternshipProposalCandidateRepository candidateRepository;
    @Mock private InternalInternshipProposalMessageRepository messageRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private AuthClient authClient;
    @Mock private InternalIocSyncClient iocSyncClient;
    @Mock private NotificationClient notificationClient;
    @Mock private JobRepository jobRepository;
    @Mock private JobEnrolledCandidateRepository enrolledCandidateRepository;
    @Mock private JobService jobService;

    private InternalProposalService service;

    @BeforeEach
    void setUp() {
        service = new InternalProposalService(
                proposalRepository,
                candidateRepository,
                messageRepository,
                companyRepository,
                authClient,
                iocSyncClient,
                notificationClient);
        service.setJobRepository(jobRepository);
        service.setEnrolledCandidateRepository(enrolledCandidateRepository);
        service.setJobService(jobService);
    }

    @Test
    void createStaffPrivateJdProposal_targetsSpecificHrAndNotifiesOnlyThatHr() {
        UUID companyId = UUID.randomUUID();
        UUID targetHrId = UUID.randomUUID();
        UUID otherHrId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();
        UUID candId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);

        AuthHrAccount targetHr = new AuthHrAccount(targetHrId, "hr2@rikkei.test", "HR Hai", companyId, "ACTIVE", null, null, false, null, null, false);
        AuthHrAccount otherHr = new AuthHrAccount(otherHrId, "hr1@rikkei.test", "HR Mot", companyId, "ACTIVE", null, null, false, null, null, false);

        Job draftJob = new Job();
        draftJob.setId(jobId);
        draftJob.setCompanyId(companyId);
        draftJob.setTitle("Thực tập Java IOC đề xuất từ Staff");
        draftJob.setPosition("Java Intern");
        draftJob.setIocBatchId("IOC-2026-B2");
        draftJob.setIocBatchName("Đợt B2");
        draftJob.setDurationWeeks(12);
        draftJob.setVisibility(JobVisibility.PRIVATE);
        draftJob.setStatus(JobStatus.DRAFT);
        draftJob.setAssignedMentorId(mentorId);
        draftJob.setAssignedMentorEmail("mentor1@rikkei.test");
        draftJob.setAssignedMentorName("Phạm Minh Đức");

        JobEnrolledCandidate enrolled = new JobEnrolledCandidate();
        enrolled.setJobId(jobId);
        enrolled.setUserId(candId);
        enrolled.setCandidateName("Nguyễn Văn A");
        enrolled.setCandidateEmail("a@rikkei.test");
        enrolled.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);

        CreateStaffPrivateJdProposalRequest req = new CreateStaffPrivateJdProposalRequest(
                companyId, targetHrId, "Thực tập Java IOC đề xuất từ Staff", "Java Intern",
                JobLevel.INTERN, 1, "Hà Nội", null, WorkMode.HYBRID, null, null,
                "Mô tả", "Yêu cầu", "Phúc lợi", LocalDate.of(2027, 2, 1),
                "IOC-2026-B2", "Đợt B2", 12, mentorId, null, null,
                List.of(candId), List.of(new JobSkillItem("JAVA", true, 70)),
                "Nhờ HR Hai xem xét tiếp nhận nhóm thực tập này");

        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(authClient.listHrAccounts(companyId)).thenReturn(List.of(otherHr, targetHr));
        when(jobService.createStaffProposedPrivateJob(any(), eq(req))).thenReturn(draftJob);
        when(proposalRepository.save(any(InternalInternshipProposal.class))).thenAnswer(inv -> {
            InternalInternshipProposal p = inv.getArgument(0);
            if (p.getId() == null) p.setId(proposalId);
            return p;
        });
        when(proposalRepository.findById(proposalId)).thenAnswer(inv -> {
            InternalInternshipProposal p = new InternalInternshipProposal();
            p.setId(proposalId);
            p.setCreatedByRole("STAFF");
            p.setCreatedByUserId(staffId);
            p.setCreatedByName("Cán bộ Hà");
            p.setCompanyId(companyId);
            p.setTargetHrId(targetHrId);
            p.setTargetHrEmail("hr2@rikkei.test");
            p.setTargetHrName("HR Hai");
            p.setMentorId(mentorId);
            p.setMentorEmail("mentor1@rikkei.test");
            p.setMentorName("Phạm Minh Đức");
            p.setTitle(draftJob.getTitle());
            p.setPosition(draftJob.getPosition());
            p.setIocBatchId("IOC-2026-B2");
            p.setCreatedJobId(jobId);
            p.setStatus(ProposalStatus.PENDING);
            return Optional.of(p);
        });
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(draftJob));
        when(enrolledCandidateRepository.findByJobIdOrderByEnrolledAtAsc(jobId)).thenReturn(List.of(enrolled));
        when(candidateRepository.save(any(InternalInternshipProposalCandidate.class))).thenAnswer(inv -> inv.getArgument(0));
        when(candidateRepository.findByProposalId(proposalId)).thenReturn(List.of());
        when(messageRepository.save(any(InternalInternshipProposalMessage.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepository.findByProposalIdOrderByCreatedAtAsc(proposalId)).thenReturn(List.of());

        UserPrincipal staff = new UserPrincipal(staffId, "staff@rikkei.test", "Cán bộ Hà", "STAFF", null, false, null);
        ProposalResponse created = service.createStaffPrivateJdProposal(staff, req);

        assertEquals("STAFF", created.createdByRole());
        assertEquals(targetHrId, created.targetHrId());
        assertEquals("HR Hai", created.targetHrName());
        assertEquals("DRAFT", created.createdJobStatus());
        verify(notificationClient).sendSystemNotification(
                eq(targetHrId), contains("Staff đề xuất JD Nội bộ"), anyString(), eq("/hr/internal-proposals"), anyMap());
        verify(notificationClient, never()).sendSystemNotification(eq(otherHrId), any(), any(), any(), any());
    }

    @Test
    void createStaffPrivateJdProposal_rejectsHrNotInSelectedCompany() {
        UUID companyId = UUID.randomUUID();
        UUID strangerHrId = UUID.randomUUID();
        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);

        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(authClient.listHrAccounts(companyId)).thenReturn(List.of());

        CreateStaffPrivateJdProposalRequest req = new CreateStaffPrivateJdProposalRequest(
                companyId, strangerHrId, "Title", "Pos", JobLevel.INTERN, 1,
                null, null, WorkMode.ONSITE, null, null, null, null, null,
                LocalDate.of(2027, 2, 1), "IOC-2026-B2", null, 12, UUID.randomUUID(),
                null, null, List.of(UUID.randomUUID()), List.of(new JobSkillItem("JAVA", true, 60)), null);
        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "staff@rikkei.test", "Staff", "STAFF", null, false, null);

        assertThrows(BadRequestException.class, () -> service.createStaffPrivateJdProposal(staff, req));
    }

    @Test
    void hrTargetFilteringAndAcceptOrRejectStaffProposal() {
        UUID companyId = UUID.randomUUID();
        UUID targetHrId = UUID.randomUUID();
        UUID otherHrId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setId(proposalId);
        proposal.setCreatedByRole("STAFF");
        proposal.setCreatedByUserId(staffId);
        proposal.setCreatedByName("Cán bộ Hà");
        proposal.setCompanyId(companyId);
        proposal.setTargetHrId(targetHrId);
        proposal.setTargetHrName("HR Hai");
        proposal.setMentorId(UUID.randomUUID());
        proposal.setMentorEmail("m@test.com");
        proposal.setTitle("JD đề xuất");
        proposal.setPosition("Intern");
        proposal.setIocBatchId("1212");
        proposal.setCreatedJobId(jobId);
        proposal.setStatus(ProposalStatus.PENDING);

        UserPrincipal otherHr = new UserPrincipal(otherHrId, "hr1@test.com", "HR Mot", "HR", companyId, false, null);
        UserPrincipal targetHr = new UserPrincipal(targetHrId, "hr2@test.com", "HR Hai", "HR", companyId, false, null);

        when(proposalRepository.findByCompanyIdOrderByCreatedAtDesc(companyId)).thenReturn(List.of(proposal));
        assertTrue(service.listHrProposals(otherHr, "ALL").isEmpty(), "Other HR must not see proposal targeted to HR Hai");

        when(proposalRepository.findById(proposalId)).thenReturn(Optional.of(proposal));
        assertThrows(ForbiddenException.class, () -> service.acceptStaffProposal(proposalId, otherHr));

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(candidateRepository.findByProposalId(proposalId)).thenReturn(List.of());
        when(messageRepository.findByProposalIdOrderByCreatedAtAsc(proposalId)).thenReturn(List.of());
        when(jobRepository.findById(jobId)).thenReturn(Optional.empty());
        when(enrolledCandidateRepository.findByJobIdOrderByEnrolledAtAsc(jobId)).thenReturn(List.of());

        service.rejectProposal(proposalId, targetHr, new RejectProposalRequest("Chưa đủ chỉ tiêu đợt này"));
        verify(jobService).closeRejectedStaffProposalJob(eq(jobId), eq("Chưa đủ chỉ tiêu đợt này"));
        verify(notificationClient).sendSystemNotification(
                eq(staffId), contains("từ chối"), contains("Chưa đủ chỉ tiêu đợt này"), eq("/staff/internal-proposals"), anyMap());
    }
}
