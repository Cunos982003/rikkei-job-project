package com.example.jobservice.internalproposal;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.auth.client.AuthHrAccount;
import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyActionRepository;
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
import com.example.jobservice.job.catalog.SkillCatalogClient;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.dto.JobResponse;
import com.example.jobservice.job.dto.JobSkillItem;
import com.example.jobservice.job.service.JobService;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Set;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
        draftJob.setSalaryMin(new BigDecimal("3000000"));
        draftJob.setSalaryMax(new BigDecimal("6000000"));

        JobEnrolledCandidate enrolled = new JobEnrolledCandidate();
        enrolled.setJobId(jobId);
        enrolled.setUserId(candId);
        enrolled.setCandidateName("Nguyễn Văn A");
        enrolled.setCandidateEmail("a@rikkei.test");
        enrolled.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);

        CreateStaffPrivateJdProposalRequest req = new CreateStaffPrivateJdProposalRequest(
                companyId, targetHrId, "Thực tập Java IOC đề xuất từ Staff", "Java Intern",
                JobLevel.INTERN, 1, "Hà Nội", null, WorkMode.HYBRID,
                new BigDecimal("3000000"), new BigDecimal("6000000"),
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
        assertEquals(new BigDecimal("3000000"), created.salaryMin());
        assertEquals(new BigDecimal("6000000"), created.salaryMax());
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

    @Test
    void acceptStaffProposal_blocksDirectActivationWhenHrModifiedDraft() {
        UUID companyId = UUID.randomUUID();
        UUID targetHrId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setId(proposalId);
        proposal.setCreatedByRole("STAFF");
        proposal.setCompanyId(companyId);
        proposal.setTargetHrId(targetHrId);
        proposal.setCreatedJobId(jobId);
        proposal.setStatus(ProposalStatus.PENDING);
        proposal.setHrModified(true);

        UserPrincipal targetHr = new UserPrincipal(targetHrId, "hr2@test.com", "HR Hai", "HR", companyId, false, null);
        when(proposalRepository.findById(proposalId)).thenReturn(Optional.of(proposal));

        assertThrows(ConflictException.class, () -> service.acceptStaffProposal(proposalId, targetHr));
        verify(jobService, never()).activateStaffProposedPrivateJob(any(), any());
    }

    @Test
    void submitJob_differentiatesHrModifiedVsUntouchedStaffProposal() {
        UUID companyId = UUID.randomUUID();
        UUID targetHrId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();

        JobSkillRepository jobSkillRepository = mock(JobSkillRepository.class);
        SkillCatalogClient skillCatalogClient = mock(SkillCatalogClient.class);
        CompanyActionRepository companyActionRepository = mock(CompanyActionRepository.class);
        InternalProposalService proposalSvcMock = mock(InternalProposalService.class);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-18T02:00:00Z"), ZoneOffset.UTC);

        JobService realJobService = new JobService(
                jobRepository,
                jobSkillRepository,
                companyRepository,
                skillCatalogClient,
                authClient,
                fixedClock,
                companyActionRepository);
        realJobService.setInternalProposalService(proposalSvcMock);
        realJobService.setEnrolledCandidateRepository(enrolledCandidateRepository);
        realJobService.setNotificationClient(notificationClient);

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);

        Job job = new Job();
        job.setId(jobId);
        job.setCompanyId(companyId);
        job.setTitle("Thực tập sinh Backend (HR đã sửa lương)");
        job.setPosition("Backend Intern");
        job.setLevel(JobLevel.INTERN);
        job.setType(JobType.INTERNSHIP);
        job.setWorkMode(WorkMode.ONSITE);
        job.setQuantity(2);
        job.setVisibility(JobVisibility.PRIVATE);
        job.setStatus(JobStatus.DRAFT);
        job.setDeadline(LocalDate.of(2027, 2, 1));
        job.setIocBatchId("1212");
        job.setAssignedMentorId(UUID.randomUUID());
        job.setAssignedMentorEmail("mentor2@rikkeijobs.test");
        job.setAssignedMentorName("Vũ Hoàng Nam");
        job.setProposalId(proposalId);

        JobSkill skill = new JobSkill();
        skill.setJobId(jobId);
        skill.setSkillId("JAVA");
        skill.setSkillCode("JAVA");
        skill.setSkillName("Java");
        skill.setRequired(true);
        skill.setMinScore(60);

        UserPrincipal targetHr = new UserPrincipal(targetHrId, "hr2@test.com", "Lê Tuyển Dụng", "HR", companyId, false, null);

        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(jobRepository.findByIdAndCompanyId(jobId, companyId)).thenReturn(Optional.of(job));
        when(jobSkillRepository.findByJobId(jobId)).thenReturn(List.of(skill));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));
        when(proposalSvcMock.isStaffOriginatedProposal(proposalId)).thenReturn(true);

        // Case 1: HR edited the JD -> must go back to PENDING for Staff approval
        when(proposalSvcMock.isProposalHrModified(proposalId)).thenReturn(true);
        JobResponse submittedEdited = realJobService.submitJob(jobId, targetHr);

        assertEquals(JobStatus.PENDING, submittedEdited.status());
        verify(proposalSvcMock).markStaffProposalPendingReapproval(eq(proposalId), eq(job), eq("Rikkeisoft"), eq(targetHr));
        verify(proposalSvcMock, never()).notifyStaffProposalAccepted(any(), any(), any());

        // Case 2: HR did NOT edit the JD -> activates immediately (APPROVED)
        job.setStatus(JobStatus.DRAFT);
        when(proposalSvcMock.isProposalHrModified(proposalId)).thenReturn(false);
        JobResponse submittedUntouched = realJobService.submitJob(jobId, targetHr);

        assertEquals(JobStatus.APPROVED, submittedUntouched.status());
        verify(proposalSvcMock).notifyStaffProposalAccepted(eq(proposalId), eq("Rikkeisoft"), eq(targetHr));
    }

    @Test
    void listStaffProposals_syncsHrAndMentorProposalsAndSupportsSourceFiltering() {
        UUID companyId = UUID.randomUUID();
        UUID hrProposalId = UUID.randomUUID();
        UUID staffProposalId = UUID.randomUUID();
        UUID mentorProposalId = UUID.randomUUID();

        InternalInternshipProposal hrProposal = new InternalInternshipProposal();
        hrProposal.setId(hrProposalId);
        hrProposal.setCreatedByRole("HR");
        hrProposal.setCreatedByName("HR Account One");
        hrProposal.setCompanyId(companyId);
        hrProposal.setMentorId(UUID.randomUUID());
        hrProposal.setTitle("12");
        hrProposal.setPosition("Intern");
        hrProposal.setIocBatchId("1212");
        hrProposal.setStatus(ProposalStatus.IN_DISCUSSION);

        InternalInternshipProposal staffProposal = new InternalInternshipProposal();
        staffProposal.setId(staffProposalId);
        staffProposal.setCreatedByRole("STAFF");
        staffProposal.setCreatedByName("Hoàng Thu Hà");
        staffProposal.setCompanyId(companyId);
        staffProposal.setMentorId(UUID.randomUUID());
        staffProposal.setTitle("Thực tập sinh Backend");
        staffProposal.setPosition("Backend Intern");
        staffProposal.setIocBatchId("1212");
        staffProposal.setStatus(ProposalStatus.ACCEPTED);

        InternalInternshipProposal mentorProposal = new InternalInternshipProposal();
        mentorProposal.setId(mentorProposalId);
        mentorProposal.setCreatedByRole(null);
        mentorProposal.setCompanyId(companyId);
        mentorProposal.setMentorId(UUID.randomUUID());
        mentorProposal.setTitle("henshin");
        mentorProposal.setPosition("Intern");
        mentorProposal.setIocBatchId("1212");
        mentorProposal.setStatus(ProposalStatus.ACCEPTED);

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        when(proposalRepository.findAllByOrderByCreatedAtDesc())
                .thenReturn(List.of(hrProposal, staffProposal, mentorProposal));
        when(companyRepository.findAllById(any())).thenReturn(List.of(company));
        when(candidateRepository.findByProposalIdIn(any())).thenReturn(List.of());
        when(messageRepository.findByProposalIdInOrderByCreatedAtAsc(any())).thenReturn(List.of());

        List<ProposalResponse> all = service.listStaffProposals(null, "ALL");
        assertEquals(3, all.size());

        List<ProposalResponse> inbound = service.listStaffProposals(null, "INBOUND");
        assertEquals(2, inbound.size());
        assertTrue(inbound.stream().anyMatch(p -> "12".equals(p.title())));
        assertTrue(inbound.stream().anyMatch(p -> "henshin".equals(p.title())));

        List<ProposalResponse> onlyStaff = service.listStaffProposals(null, "STAFF");
        assertEquals(1, onlyStaff.size());
        assertEquals(staffProposalId, onlyStaff.get(0).id());
    }

    @Test
    void listMyDiscussions_sortsByNewestMessageTimestampDescending() {
        UUID companyId = UUID.randomUUID();
        UUID olderProposalId = UUID.randomUUID();
        UUID newerMsgProposalId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();

        InternalInternshipProposal older = new InternalInternshipProposal();
        older.setId(olderProposalId);
        older.setCompanyId(companyId);
        older.setMentorId(UUID.randomUUID());
        older.setCreatedByRole("STAFF");
        older.setTitle("JD cũ chưa có tin mới");
        older.setPosition("Intern");
        older.setIocBatchId("1212");
        older.setStatus(ProposalStatus.IN_DISCUSSION);

        InternalInternshipProposal newer = new InternalInternshipProposal();
        newer.setId(newerMsgProposalId);
        newer.setCompanyId(companyId);
        newer.setMentorId(UUID.randomUUID());
        newer.setCreatedByRole("HR");
        newer.setTitle("JD có tin nhắn mới nhất");
        newer.setPosition("Intern");
        newer.setIocBatchId("1212");
        newer.setStatus(ProposalStatus.IN_DISCUSSION);

        InternalInternshipProposalMessage oldMsg = new InternalInternshipProposalMessage();
        oldMsg.setId(UUID.randomUUID());
        oldMsg.setProposalId(olderProposalId);
        oldMsg.setSenderId(hrId);
        oldMsg.setSenderRole("HR");
        oldMsg.setContent("Tin nhắn cũ");

        InternalInternshipProposalMessage freshMsg = new InternalInternshipProposalMessage();
        freshMsg.setId(UUID.randomUUID());
        freshMsg.setProposalId(newerMsgProposalId);
        freshMsg.setSenderId(UUID.randomUUID());
        freshMsg.setSenderRole("STAFF");
        freshMsg.setContent("Tin nhắn vừa gửi");

        // Reflectively set createdAt timestamps since JPA Auditing doesn't run in pure unit test
        org.springframework.test.util.ReflectionTestUtils.setField(
                oldMsg, "createdAt", java.time.OffsetDateTime.parse("2026-12-20T08:00:00Z"));
        org.springframework.test.util.ReflectionTestUtils.setField(
                freshMsg, "createdAt", java.time.OffsetDateTime.parse("2026-12-21T09:30:00Z"));

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        when(proposalRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(older, newer));
        when(companyRepository.findAllById(any())).thenReturn(List.of(company));
        when(candidateRepository.findByProposalIdIn(any())).thenReturn(List.of());
        when(messageRepository.findByProposalIdInOrderByCreatedAtAsc(any()))
                .thenReturn(List.of(oldMsg, freshMsg));

        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "staff@test.com", "Staff", "STAFF", null, false, null);
        List<ProposalResponse> discussions = service.listMyDiscussions(staff, null);

        assertEquals(2, discussions.size());
        assertEquals(newerMsgProposalId, discussions.get(0).id());
        assertEquals(olderProposalId, discussions.get(1).id());
    }

    @Test
    void listMyDiscussions_resolvesParticipantsAndRealOnlineFlags() {
        UUID companyId = UUID.randomUUID();
        UUID proposalId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();
        UUID hrId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setId(proposalId);
        proposal.setCompanyId(companyId);
        proposal.setMentorId(mentorId);
        proposal.setMentorName("Vũ Hoàng Nam");
        proposal.setMentorEmail("mentor2@rikkeijobs.test");
        proposal.setCreatedByRole("HR");
        proposal.setCreatedByUserId(hrId);
        proposal.setCreatedByName("HR Account One");
        proposal.setTargetHrId(hrId);
        proposal.setTargetHrName("HR Account One");
        proposal.setTargetHrEmail("hr1@rikkeijobs.test");
        proposal.setTitle("Thực tập");
        proposal.setPosition("Intern");
        proposal.setIocBatchId("1212");
        proposal.setStatus(ProposalStatus.ACCEPTED);

        InternalInternshipProposalMessage adminMsg = new InternalInternshipProposalMessage();
        adminMsg.setId(UUID.randomUUID());
        adminMsg.setProposalId(proposalId);
        adminMsg.setSenderId(adminId);
        adminMsg.setSenderRole("ADMIN");
        adminMsg.setSenderName("Quản trị viên Hệ thống");
        adminMsg.setContent("kjijhihj");

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        when(proposalRepository.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(proposal));
        when(companyRepository.findAllById(any())).thenReturn(List.of(company));
        when(candidateRepository.findByProposalIdIn(any())).thenReturn(List.of());
        when(messageRepository.findByProposalIdInOrderByCreatedAtAsc(any())).thenReturn(List.of(adminMsg));
        when(authClient.listReviewerUserIds()).thenReturn(List.of(adminId));
        when(notificationClient.getOnlineUserIds(any())).thenReturn(Set.of(hrId, adminId));
        when(authClient.getUserById(adminId)).thenReturn(
                new AuthClient.AuthUserSummary(adminId, "admin@rikkeijobs.test", "Quản trị viên Hệ thống", "ADMIN"));

        UserPrincipal staff = new UserPrincipal(UUID.randomUUID(), "staff@test.com", "Hoàng Thu Hà", "STAFF", null, false, null);
        List<ProposalResponse> discussions = service.listMyDiscussions(staff, null);

        assertEquals(1, discussions.size());
        List<ProposalParticipantDto> participants = discussions.get(0).participants();
        assertEquals(3, participants.size());
        assertTrue(participants.stream().anyMatch(pt -> hrId.equals(pt.userId()) && pt.online()));
        assertTrue(participants.stream().anyMatch(pt -> adminId.equals(pt.userId()) && "ADMIN".equals(pt.role()) && pt.online()));
        assertTrue(participants.stream().anyMatch(pt -> mentorId.equals(pt.userId()) && !pt.online()));
    }
}
