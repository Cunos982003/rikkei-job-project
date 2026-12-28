package com.example.jobservice.job;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.common.exception.ConflictException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.internalproposal.client.InternalIocSyncClient;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposal;
import com.example.jobservice.internalproposal.domain.InternalInternshipProposalCandidate;
import com.example.jobservice.internalproposal.domain.ProposalStatus;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.CandidateLookupDto;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.IocBatchOptionDto;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.ProposalJdDraftDto;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.ProposalResponse;
import com.example.jobservice.internalproposal.dto.InternalProposalDtos.ProposalSkillDraftDto;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalCandidateRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalMessageRepository;
import com.example.jobservice.internalproposal.repository.InternalInternshipProposalRepository;
import com.example.jobservice.internalproposal.service.InternalProposalService;
import com.example.jobservice.invitation.client.NotificationClient;
import com.example.jobservice.job.catalog.CatalogSkill;
import com.example.jobservice.job.catalog.SkillCatalogClient;
import com.example.jobservice.job.domain.Job;
import com.example.jobservice.job.domain.JobEnrolledCandidate;
import com.example.jobservice.job.domain.JobEnrolledCandidateRepository;
import com.example.jobservice.job.domain.JobLevel;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobSkill;
import com.example.jobservice.job.domain.JobSkillRepository;
import com.example.jobservice.job.domain.JobStatus;
import com.example.jobservice.job.domain.JobType;
import com.example.jobservice.job.domain.JobVisibility;
import com.example.jobservice.job.domain.WorkMode;
import com.example.jobservice.security.UserPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class PrivateJdAndProposalServiceConcurrencyTest {

    @Autowired private InternalProposalService internalProposalService;
    @Autowired private InternalInternshipProposalRepository proposalRepository;
    @Autowired private InternalInternshipProposalCandidateRepository candidateRepository;
    @Autowired private InternalInternshipProposalMessageRepository messageRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private JobRepository jobRepository;
    @Autowired private JobSkillRepository jobSkillRepository;
    @Autowired private JobEnrolledCandidateRepository enrolledCandidateRepository;
    @Autowired private ObjectMapper objectMapper;

    @MockitoBean private AuthClient authClient;
    @MockitoBean private SkillCatalogClient skillCatalogClient;
    @MockitoBean private InternalIocSyncClient internalIocSyncClient;
    @MockitoBean private NotificationClient notificationClient;

    private UUID mentorId;
    private UUID candidateId;
    private UUID staffId;
    private UUID hrId;
    private Company company;

    @BeforeEach
    void setUp() {
        messageRepository.deleteAll();
        candidateRepository.deleteAll();
        proposalRepository.deleteAll();
        enrolledCandidateRepository.deleteAll();
        jobSkillRepository.deleteAll();
        jobRepository.deleteAll();

        mentorId = UUID.randomUUID();
        candidateId = UUID.randomUUID();
        staffId = UUID.randomUUID();
        hrId = UUID.randomUUID();

        company = new Company();
        company.setName("Rikkei Concurrency Test");
        company.setTaxCode("TAX-" + UUID.randomUUID().toString().substring(0, 8));
        company.setStatus(CompanyStatus.ACTIVE);
        company = companyRepository.save(company);

        when(authClient.getUserById(mentorId)).thenReturn(
                new AuthClient.AuthUserSummary(mentorId, "mentor@rikkei.test", "Mentor Test", "MENTOR"));
        when(authClient.listReviewerUserIds()).thenReturn(List.of(staffId));
        when(authClient.listHrAccounts(company.getId())).thenReturn(List.of());
        when(skillCatalogClient.findByIdOrCode("JAVA_CORE")).thenReturn(
                Optional.of(new CatalogSkill("JAVA_CORE", "JAVA_CORE", "Java Core", "BACKEND")));
        when(internalIocSyncClient.fetchIocBatches()).thenReturn(List.of(
                new IocBatchOptionDto("IOC-2026-B1", "Đợt B1", "ACTIVE", "2026-12-01", "2027-03-01", 12)));
        when(internalIocSyncClient.getCandidatesBatch(any())).thenReturn(Map.of(
                candidateId, new CandidateLookupDto(candidateId, "Ứng viên A", "a@rikkei.test", "RA-JAVA")));
        when(internalIocSyncClient.findActiveInternships(any())).thenReturn(Map.of());
        when(internalIocSyncClient.syncPrivateJobEnrollment(any())).thenReturn(
                new InternalIocSyncClient.SyncOutcome("SYNCED", List.of()));
    }

    @Test
    void concurrentConfirmProposal_createsAtMostOneJobAndSyncsOnce() throws Exception {
        ProposalJdDraftDto draft = new ProposalJdDraftDto(
                "Java Backend IOC",
                "Backend Intern",
                JobLevel.INTERN,
                2,
                "Hà Nội",
                "Handico",
                WorkMode.HYBRID,
                new BigDecimal("3000000"),
                new BigDecimal("5000000"),
                "Mô tả công việc",
                "Biết Java Core",
                "Hỗ trợ thực tập",
                LocalDate.now().plusDays(60),
                List.of(new ProposalSkillDraftDto("JAVA_CORE", "JAVA_CORE", "Java Core", true, 70))
        );

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setCompanyId(company.getId());
        proposal.setMentorId(mentorId);
        proposal.setMentorEmail("mentor@rikkei.test");
        proposal.setMentorName("Mentor Test");
        proposal.setCreatedByRole("HR");
        proposal.setCreatedByUserId(hrId);
        proposal.setTargetHrId(hrId);
        proposal.setTitle("Java Backend IOC");
        proposal.setPosition("Backend Intern");
        proposal.setIocBatchId("IOC-2026-B1");
        proposal.setIocBatchName("Đợt B1");
        proposal.setDurationWeeks(12);
        proposal.setStatus(ProposalStatus.IN_DISCUSSION);
        proposal.setAwaitingParty("STAFF");
        proposal.setJdDraftJson(objectMapper.writeValueAsString(draft));
        proposal = proposalRepository.save(proposal);

        InternalInternshipProposalCandidate candidate = new InternalInternshipProposalCandidate();
        candidate.setProposalId(proposal.getId());
        candidate.setUserId(candidateId);
        candidate.setCandidateEmail("a@rikkei.test");
        candidate.setCandidateName("Ứng viên A");
        candidateRepository.save(candidate);

        UUID proposalId = proposal.getId();
        UserPrincipal staff = new UserPrincipal(staffId, "staff@rikkei.test", "Staff Test", "STAFF", null, false, null);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Throwable>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Callable<Throwable> task = () -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    try {
                        ProposalResponse res = internalProposalService.confirmProposal(proposalId, staff);
                        assertNotNull(res.createdJobId());
                        return null;
                    } catch (Throwable t) {
                        return t;
                    }
                };
                futures.add(pool.submit(task));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            List<Throwable> errors = new ArrayList<>();
            for (Future<Throwable> f : futures) {
                Throwable err = f.get(15, TimeUnit.SECONDS);
                if (err != null) {
                    errors.add(err);
                }
            }

            assertEquals(1, errors.size(), "Expected exactly 1 thread to fail with ConflictException, got: " + errors);
            assertInstanceOf(ConflictException.class, errors.get(0));

            List<Job> createdJobs = jobRepository.findAll().stream()
                    .filter(j -> proposalId.equals(j.getProposalId()))
                    .toList();
            assertEquals(1, createdJobs.size(), "Concurrent confirmProposal must create at most 1 Job");

            InternalInternshipProposal reloaded = proposalRepository.findById(proposalId).orElseThrow();
            assertEquals(ProposalStatus.ACCEPTED, reloaded.getStatus());
            assertEquals(createdJobs.get(0).getId(), reloaded.getCreatedJobId());

            verify(internalIocSyncClient, times(1)).syncPrivateJobEnrollment(any());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentAcceptStaffProposal_activatesAtMostOneJobAndSyncsOnce() throws Exception {
        Job draftJob = new Job();
        draftJob.setCompanyId(company.getId());
        draftJob.setTitle("Staff Proposed Private JD");
        draftJob.setPosition("Java Intern");
        draftJob.setLevel(JobLevel.INTERN);
        draftJob.setType(JobType.INTERNSHIP);
        draftJob.setQuantity(1);
        draftJob.setWorkMode(WorkMode.HYBRID);
        draftJob.setDeadline(LocalDate.now().plusDays(60));
        draftJob.setVisibility(JobVisibility.PRIVATE);
        draftJob.setStatus(JobStatus.DRAFT);
        draftJob.setAssignedMentorId(mentorId);
        draftJob.setAssignedMentorEmail("mentor@rikkei.test");
        draftJob.setAssignedMentorName("Mentor Test");
        draftJob.setIocBatchId("IOC-2026-B1");
        draftJob.setIocBatchName("Đợt B1");
        draftJob.setOwnerHrId(hrId);
        draftJob = jobRepository.save(draftJob);

        JobSkill skill = new JobSkill(draftJob.getId(), "JAVA_CORE", "JAVA_CORE", "Java Core", true, 70);
        jobSkillRepository.save(skill);

        JobEnrolledCandidate enrolled = new JobEnrolledCandidate();
        enrolled.setJobId(draftJob.getId());
        enrolled.setUserId(candidateId);
        enrolled.setCandidateEmail("a@rikkei.test");
        enrolled.setCandidateName("Ứng viên A");
        enrolled.setBatchId("IOC-2026-B1");
        enrolled.setStatus(JobEnrolledCandidate.STATUS_ACTIVE);
        enrolled.setEnrolledBy(staffId);
        enrolledCandidateRepository.save(enrolled);

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setCompanyId(company.getId());
        proposal.setMentorId(mentorId);
        proposal.setMentorEmail("mentor@rikkei.test");
        proposal.setMentorName("Mentor Test");
        proposal.setCreatedByRole("STAFF");
        proposal.setCreatedByUserId(staffId);
        proposal.setTargetHrId(hrId);
        proposal.setTitle("Staff Proposed Private JD");
        proposal.setPosition("Java Intern");
        proposal.setIocBatchId("IOC-2026-B1");
        proposal.setStatus(ProposalStatus.PENDING);
        proposal.setCreatedJobId(draftJob.getId());
        proposal.setHrModified(false);
        proposal = proposalRepository.save(proposal);

        draftJob.setProposalId(proposal.getId());
        draftJob = jobRepository.save(draftJob);

        UUID proposalId = proposal.getId();
        UUID jobId = draftJob.getId();
        UserPrincipal hr = new UserPrincipal(hrId, "hr@rikkei.test", "HR Test", "HR", company.getId(), false, null);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Throwable>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                Callable<Throwable> task = () -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    try {
                        internalProposalService.acceptStaffProposal(proposalId, hr);
                        return null;
                    } catch (Throwable t) {
                        return t;
                    }
                };
                futures.add(pool.submit(task));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            List<Throwable> errors = new ArrayList<>();
            for (Future<Throwable> f : futures) {
                Throwable err = f.get(15, TimeUnit.SECONDS);
                if (err != null) {
                    errors.add(err);
                }
            }

            assertEquals(1, errors.size(), "Expected exactly 1 thread to fail with ConflictException, got: " + errors);
            assertInstanceOf(ConflictException.class, errors.get(0));

            Job reloadedJob = jobRepository.findById(jobId).orElseThrow();
            assertEquals(JobStatus.APPROVED, reloadedJob.getStatus());

            InternalInternshipProposal reloadedProposal = proposalRepository.findById(proposalId).orElseThrow();
            assertEquals(ProposalStatus.ACCEPTED, reloadedProposal.getStatus());

            verify(internalIocSyncClient, times(1)).syncPrivateJobEnrollment(any());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void confirmProposal_executesZeroHttpCallsInsideWriteTransaction() throws Exception {
        when(authClient.getUserById(mentorId)).thenAnswer(inv -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "authClient.getUserById must not run inside an active DB transaction");
            return new AuthClient.AuthUserSummary(mentorId, "mentor@rikkei.test", "Mentor Test", "MENTOR");
        });
        when(skillCatalogClient.findByIdOrCode("JAVA_CORE")).thenAnswer(inv -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "skillCatalogClient.findByIdOrCode must not run inside an active DB transaction");
            return Optional.of(new CatalogSkill("JAVA_CORE", "JAVA_CORE", "Java Core", "BACKEND"));
        });
        when(internalIocSyncClient.fetchIocBatches()).thenAnswer(inv -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "fetchIocBatches must not run inside an active DB transaction");
            return List.of(new IocBatchOptionDto("IOC-2026-B1", "Đợt B1", "ACTIVE", "2026-12-01", "2027-03-01", 12));
        });
        when(internalIocSyncClient.getCandidatesBatch(any())).thenAnswer(inv -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "getCandidatesBatch must not run inside an active DB transaction");
            return Map.of(candidateId, new CandidateLookupDto(candidateId, "Ứng viên A", "a@rikkei.test", "RA-JAVA"));
        });
        when(internalIocSyncClient.findActiveInternships(any())).thenAnswer(inv -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "findActiveInternships must not run inside an active DB transaction");
            return Map.of();
        });
        when(internalIocSyncClient.syncPrivateJobEnrollment(any())).thenAnswer(inv -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "syncPrivateJobEnrollment must run strictly after commit outside TX");
            return new InternalIocSyncClient.SyncOutcome("SYNCED", List.of());
        });

        ProposalJdDraftDto draft = new ProposalJdDraftDto(
                "Java Backend IOC No-HTTP-In-TX",
                "Backend Intern",
                JobLevel.INTERN,
                2,
                "Hà Nội",
                "Handico",
                WorkMode.HYBRID,
                new BigDecimal("3000000"),
                new BigDecimal("5000000"),
                "Mô tả công việc",
                "Biết Java Core",
                "Hỗ trợ thực tập",
                LocalDate.now().plusDays(60),
                List.of(new ProposalSkillDraftDto("JAVA_CORE", "JAVA_CORE", "Java Core", true, 70))
        );

        InternalInternshipProposal proposal = new InternalInternshipProposal();
        proposal.setCompanyId(company.getId());
        proposal.setMentorId(mentorId);
        proposal.setMentorEmail("mentor@rikkei.test");
        proposal.setMentorName("Mentor Test");
        proposal.setCreatedByRole("HR");
        proposal.setCreatedByUserId(hrId);
        proposal.setTargetHrId(hrId);
        proposal.setTitle("Java Backend IOC No-HTTP-In-TX");
        proposal.setPosition("Backend Intern");
        proposal.setIocBatchId("IOC-2026-B1");
        proposal.setIocBatchName("Đợt B1");
        proposal.setDurationWeeks(12);
        proposal.setStatus(ProposalStatus.IN_DISCUSSION);
        proposal.setAwaitingParty("STAFF");
        proposal.setJdDraftJson(objectMapper.writeValueAsString(draft));
        proposal = proposalRepository.save(proposal);

        InternalInternshipProposalCandidate candidate = new InternalInternshipProposalCandidate();
        candidate.setProposalId(proposal.getId());
        candidate.setUserId(candidateId);
        candidate.setCandidateEmail("a@rikkei.test");
        candidate.setCandidateName("Ứng viên A");
        candidateRepository.save(candidate);

        UserPrincipal staff = new UserPrincipal(staffId, "staff@rikkei.test", "Staff Test", "STAFF", null, false, null);
        ProposalResponse res = internalProposalService.confirmProposal(proposal.getId(), staff);

        assertEquals(ProposalStatus.ACCEPTED, res.status());
        assertNotNull(res.createdJobId());
        verify(internalIocSyncClient, times(1)).findActiveInternships(any());
        verify(skillCatalogClient, times(1)).findByIdOrCode("JAVA_CORE");
        verify(internalIocSyncClient, times(1)).syncPrivateJobEnrollment(any());
    }
}
