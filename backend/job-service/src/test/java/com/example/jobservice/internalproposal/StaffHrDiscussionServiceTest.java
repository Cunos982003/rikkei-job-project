package com.example.jobservice.internalproposal;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.auth.client.AuthHrAccount;
import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposal;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposalMessage;
import com.example.jobservice.internalproposal.domain.ProposalStatus;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.ProposalMessageRequest;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.ProposalResponse;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalCandidateRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalMessageRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalRepository;
import com.example.jobservice.internalproposal.service.InternalProposalService;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobEnrolledCandidate;
import com.example.jobservice.job.domain.JobEnrolledCandidateRepository;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobVisibility;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StaffHrDiscussionServiceTest {

    @Mock private InternalInternshipProposalRepository proposalRepository;
    @Mock private InternalInternshipProposalCandidateRepository candidateRepository;
    @Mock private InternalInternshipProposalMessageRepository messageRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private AuthClient authClient;
    @Mock private InternalIocSyncClient iocSyncClient;
    @Mock private NotificationClient notificationClient;
    @Mock private JobRepository jobRepository;
    @Mock private JobEnrolledCandidateRepository enrolledCandidateRepository;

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
    }

    @Test
    void staffAndHrCanExchangeMessagesByPrivateJobIdAndNotifyEachOther() {
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        Job privateJob = new Job();
        privateJob.setId(jobId);
        privateJob.setCompanyId(companyId);
        privateJob.setTitle("Thực tập Java IOC");
        privateJob.setPosition("Java Backend");
        privateJob.setVisibility(JobVisibility.PRIVATE);
        privateJob.setStatus(JobStatus.PENDING);
        privateJob.setAssignedMentorId(mentorId);
        privateJob.setAssignedMentorEmail("mentor1@rikkeijobs.test");
        privateJob.setAssignedMentorName("Phạm Minh Đức");
        privateJob.setIocBatchId("IOC-2026-B1");
        privateJob.setProposalId(proposalId);

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setId(proposalId);
        proposal.setCompanyId(companyId);
        proposal.setMentorId(mentorId);
        proposal.setMentorEmail("mentor1@rikkeijobs.test");
        proposal.setMentorName("Phạm Minh Đức");
        proposal.setTitle("Thực tập Java IOC");
        proposal.setPosition("Java Backend");
        proposal.setIocBatchId("IOC-2026-B1");
        proposal.setCreatedJobId(jobId);
        proposal.setStatus(ProposalStatus.IN_DISCUSSION);

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(privateJob));
        when(proposalRepository.findById(proposalId)).thenReturn(Optional.of(proposal));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(candidateRepository.findByProposalId(proposalId)).thenReturn(List.of());
        when(messageRepository.save(any(InternalInternshipProposalMessage.class))).thenAnswer(inv -> {
            InternalInternshipProposalMessage m = inv.getArgument(0);
            if (m.getId() == null) m.setId(UUID.randomUUID());
            return m;
        });
        when(messageRepository.findByProposalIdOrderByCreatedAtAsc(proposalId)).thenReturn(List.of());
        when(authClient.listHrAccounts(companyId)).thenReturn(List.of(
                new AuthHrAccount(hrId, "hr@rikkei.test", "HR One", companyId, "HR", "ACTIVE", null, false, null, null, false)));
        when(authClient.listReviewerUserIds()).thenReturn(List.of(staffId));

        UserPrincipal staff = new UserPrincipal(staffId, "staff@rikkei.test", "Cán bộ A", "STAFF", null, false, null);
        ProposalResponse afterStaffMsg = service.postMessageByJobId(
                jobId, staff, new ProposalMessageRequest("HR vui lòng bổ sung phần phúc lợi và trợ cấp thực tập."));
        assertEquals(proposalId, afterStaffMsg.id());

        ArgumentCaptor<InternalInternshipProposalMessage> msgCaptor = ArgumentCaptor.forClass(InternalInternshipProposalMessage.class);
        verify(messageRepository).save(msgCaptor.capture());
        assertEquals("STAFF", msgCaptor.getValue().getSenderRole());
        assertEquals("Cán bộ A", msgCaptor.getValue().getSenderName());
        verify(notificationClient).sendSystemNotification(
                eq(hrId),
                contains("Staff"),
                contains("Thực tập Java IOC"),
                eq("/hr/jobs/" + jobId),
                anyMap());

        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.test", "HR One", "HR", companyId, false, null);
        service.postMessageByJobId(jobId, hr, new ProposalMessageRequest("Đã bổ sung đầy đủ phúc lợi và mức trợ cấp."));
        verify(notificationClient).sendSystemNotification(
                eq(staffId),
                contains("HR phản hồi"),
                contains("Thực tập Java IOC"),
                eq("/staff/jobs/" + jobId),
                anyMap());
    }

    @Test
    void getOrCreateProposalByJobId_rejectsPublicJob() {
        UUID jobId = UUID.randomUUID();
        Job publicJob = new Job();
        publicJob.setId(jobId);
        publicJob.setVisibility(JobVisibility.PUBLIC);
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(publicJob));

        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "staff@rikkei.test", "Staff", "STAFF", null, false, null);
        assertThrows(BadRequestException.class, () -> service.getOrCreateProposalByJobId(jobId, staff));
    }

    @Test
    void listHrProposals_reflectsLiveApprovedStatusAndUpdatedEnrolledMembers() {
        UUID companyId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID removedUserId = UUID.randomUUID();
        UUID replacementUserId = UUID.randomUUID();

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setId(proposalId);
        proposal.setCompanyId(companyId);
        proposal.setMentorId(mentorId);
        proposal.setMentorEmail("mentor1@rikkeijobs.test");
        proposal.setMentorName("Phạm Minh Đức");
        proposal.setTitle("henshin");
        proposal.setPosition("Java Backend");
        proposal.setIocBatchId("1212");
        proposal.setStatus(ProposalStatus.ACCEPTED);
        proposal.setCreatedJobId(jobId);
        proposal.setMessage("HR đã khởi tạo JD Nội bộ trực tiếp và gửi Cán bộ vận hành (Staff) chờ phê duyệt.");

        Job approvedJob = new Job();
        approvedJob.setId(jobId);
        approvedJob.setCompanyId(companyId);
        approvedJob.setTitle("henshin");
        approvedJob.setPosition("Java Backend");
        approvedJob.setIocBatchId("1212");
        approvedJob.setStatus(JobStatus.APPROVED);
        approvedJob.setReviewedBy("Cán bộ Staff A");

        JobEnrolledCandidate removedRow = new JobEnrolledCandidate();
        removedRow.setJobId(jobId);
        removedRow.setUserId(removedUserId);
        removedRow.setCandidateName("Mai Thị Uyên");
        removedRow.setCandidateEmail("uyen@test.com");
        removedRow.setStatus(JobEnrolledCandidate.STATUS_REMOVED);

        JobEnrolledCandidate activeReplacement = new JobEnrolledCandidate();
        activeReplacement.setJobId(jobId);
        activeReplacement.setUserId(replacementUserId);
        activeReplacement.setCandidateName("Trần Văn Mới");
        activeReplacement.setCandidateEmail("moi@test.com");
        activeReplacement.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);

        when(proposalRepository.findByCompanyIdOrderByCreatedAtDesc(companyId)).thenReturn(List.of(proposal));
        when(companyRepository.findAllById(any())).thenReturn(List.of(company));
        when(candidateRepository.findByProposalIdIn(List.of(proposalId))).thenReturn(List.of());
        when(jobRepository.findAllById(any())).thenReturn(List.of(approvedJob));
        when(enrolledCandidateRepository.findByJobIdInOrderByEnrolledAtAsc(any()))
                .thenReturn(List.of(removedRow, activeReplacement));
        when(messageRepository.findByProposalIdInOrderByCreatedAtAsc(List.of(proposalId))).thenReturn(List.of());

        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.test", "HR One", "HR", companyId, false, null);
        List<ProposalResponse> list = service.listHrProposals(hr, "ALL");

        assertEquals(1, list.size());
        ProposalResponse item = list.get(0);
        assertEquals("APPROVED", item.createdJobStatus());
        assertEquals("Cán bộ Staff A", item.createdJobReviewedBy());
        assertTrue(item.message().contains("phê duyệt"), "Auto-generated pending message must reflect live approval");
        assertEquals(1, item.candidates().size());
        assertEquals(replacementUserId, item.candidates().get(0).userId());
        assertEquals("Trần Văn Mới", item.candidates().get(0).candidateName());
    }
}
