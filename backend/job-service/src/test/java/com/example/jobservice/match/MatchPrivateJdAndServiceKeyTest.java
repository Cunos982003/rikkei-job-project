package com.example.jobservice.match;

import com.example.jobservice.common.exception.ForbiddenException;
import com.example.jobservice.common.exception.ResourceNotFoundException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.JobOwnershipGuard;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.match.client.CandidateSkillClient;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.match.client.StubCandidateSkillClient;
import com.example.jobservice.match.controller.MatchController;
import com.example.jobservice.match.domain.MatchScoreRepository;
import com.example.jobservice.match.dto.MatchResultResponse;
import com.example.jobservice.match.service.MatchService;
import com.example.jobservice.security.JwtTokenProvider;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "internal.service.token=test-internal-token")
@ActiveProfiles("test")
@Transactional
class MatchPrivateJdAndServiceKeyTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobSkillRepository jobSkillRepository;

    @Autowired
    private JobEnrolledCandidateRepository enrolledRepository;

    @Autowired
    private StubCandidateSkillClient candidateSkillClient;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @Autowired
    private MatchService matchService;

    private MockMvc mockMvc;

    private Company activeCompany;
    private Company lockedCompany;
    private UUID enrolledCandidateId;
    private UUID outsiderCandidateId;
    private String enrolledToken;
    private String outsiderToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
        candidateSkillClient.clear();

        activeCompany = new Company();
        activeCompany.setName("JOB-03 Active Co");
        activeCompany.setTaxCode(String.valueOf(2000000000L + Math.abs(UUID.randomUUID().hashCode() % 799999999)));
        activeCompany.setStatus(CompanyStatus.ACTIVE);
        activeCompany = companyRepository.save(activeCompany);

        lockedCompany = new Company();
        lockedCompany.setName("JOB-03 Locked Co");
        lockedCompany.setTaxCode(String.valueOf(3000000000L + Math.abs(UUID.randomUUID().hashCode() % 699999999)));
        lockedCompany.setStatus(CompanyStatus.LOCKED);
        lockedCompany = companyRepository.save(lockedCompany);

        enrolledCandidateId = UUID.randomUUID();
        outsiderCandidateId = UUID.randomUUID();

        enrolledToken = "Bearer " + tokenProvider.generateToken(
                UserPrincipal.of(enrolledCandidateId, "enrolled@test.local", "Enrolled", "ROLE_CANDIDATE", null));
        outsiderToken = "Bearer " + tokenProvider.generateToken(
                UserPrincipal.of(outsiderCandidateId, "outsider@test.local", "Outsider", "ROLE_CANDIDATE", null));

        candidateSkillClient.setSkills(enrolledCandidateId, List.of(
                new CandidateSkillScore("skl-java", "JAVA_CORE", "Java Core", 85, null)));
        candidateSkillClient.setSkills(outsiderCandidateId, List.of(
                new CandidateSkillScore("skl-java", "JAVA_CORE", "Java Core", 85, null)));
    }

    private Job saveJob(UUID companyId, JobVisibility visibility, JobStatus status, String title) {
        Job job = new Job();
        job.setCompanyId(companyId);
        job.setTitle(title);
        job.setPosition("Intern");
        job.setLevel(JobLevel.INTERN);
        job.setType(JobType.INTERNSHIP);
        job.setVisibility(visibility);
        job.setQuantity(2);
        job.setCity("Hà Nội");
        job.setWorkMode(WorkMode.HYBRID);
        job.setDeadline(LocalDate.now().plusDays(20));
        job.setStatus(status);
        job.setIocBatchId("IOC-2026-B1");
        Job saved = jobRepository.save(job);
        jobSkillRepository.save(new JobSkill(saved.getId(), "skl-java", "JAVA_CORE", "Java Core", true, 70));
        return saved;
    }

    private void enroll(UUID jobId, UUID userId, String status) {
        JobEnrolledCandidate ec = new JobEnrolledCandidate();
        ec.setJobId(jobId);
        ec.setUserId(userId);
        ec.setBatchId("IOC-2026-B1");
        ec.setStatus(status);
        ec.setCandidateEmail("enrolled@test.local");
        ec.setCandidateName("Enrolled Candidate");
        enrolledRepository.save(ec);
    }

    @Test
    @DisplayName("JOB-03: Ứng viên ngoài gọi match/me trên Private JD -> 404; ứng viên ACTIVE ghi danh -> 200; JD PUBLIC không đổi")
    void matchMe_privateJdAccessControlAndPublicUnchanged() throws Exception {
        Job privateJob = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Private IOC JD");
        enroll(privateJob.getId(), enrolledCandidateId, JobEnrolledCandidate.STATUS_ACTIVE);

        // Ứng viên ngoài gọi match/me trên Private JD -> 404
        mockMvc.perform(get("/api/v1/jobs/" + privateJob.getId() + "/match/me")
                        .header("Authorization", outsiderToken))
                .andExpect(status().isNotFound());

        // Ứng viên đã ghi danh ACTIVE gọi match/me trên Private JD -> 200
        mockMvc.perform(get("/api/v1/jobs/" + privateJob.getId() + "/match/me")
                        .header("Authorization", enrolledToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value(privateJob.getId().toString()))
                .andExpect(jsonPath("$.data.score").value(100.0));

        // JD PUBLIC APPROVED công ty ACTIVE -> 200 cho mọi ứng viên
        Job publicJob = saveJob(activeCompany.getId(), JobVisibility.PUBLIC, JobStatus.APPROVED, "Public JD");
        mockMvc.perform(get("/api/v1/jobs/" + publicJob.getId() + "/match/me")
                        .header("Authorization", outsiderToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value(publicJob.getId().toString()));
    }

    @Test
    @DisplayName("JOB-03: Công ty LOCKED hoặc ứng viên bị gỡ khỏi Private JD -> match/me trả 404")
    void matchMe_lockedCompanyAndRemovedEnrollmentReturn404() throws Exception {
        Job lockedPublicJob = saveJob(lockedCompany.getId(), JobVisibility.PUBLIC, JobStatus.APPROVED, "Locked Public JD");
        mockMvc.perform(get("/api/v1/jobs/" + lockedPublicJob.getId() + "/match/me")
                        .header("Authorization", outsiderToken))
                .andExpect(status().isNotFound());

        Job lockedPrivateJob = saveJob(lockedCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Locked Private JD");
        enroll(lockedPrivateJob.getId(), enrolledCandidateId, JobEnrolledCandidate.STATUS_ACTIVE);
        mockMvc.perform(get("/api/v1/jobs/" + lockedPrivateJob.getId() + "/match/me")
                        .header("Authorization", enrolledToken))
                .andExpect(status().isNotFound());

        Job privateRemoved = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Removed Enrollment JD");
        enroll(privateRemoved.getId(), enrolledCandidateId, JobEnrolledCandidate.STATUS_REMOVED);
        mockMvc.perform(get("/api/v1/jobs/" + privateRemoved.getId() + "/match/me")
                        .header("Authorization", enrolledToken))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("JOB-03: Nhánh else trên Private JD chỉ cho Mentor được gán (theo ID hoặc email)")
    void computeMatch_privateJdMentorBranch() {
        JobRepository jobRepo = mock(JobRepository.class);
        JobSkillRepository skillRepo = mock(JobSkillRepository.class);
        MatchScoreRepository scoreRepo = mock(MatchScoreRepository.class);
        CandidateSkillClient skillClient = mock(CandidateSkillClient.class);
        JobEnrolledCandidateRepository enrolledRepo = mock(JobEnrolledCandidateRepository.class);
        CompanyRepository companyRepo = mock(CompanyRepository.class);

        MatchService service = new MatchService(jobRepo, skillRepo, scoreRepo, skillClient, null);
        service.setEnrolledCandidateRepository(enrolledRepo);
        service.setCompanyRepository(companyRepo);

        UUID jobId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();
        UUID targetCandidateId = UUID.randomUUID();

        Job privateJob = new Job();
        privateJob.setId(jobId);
        privateJob.setCompanyId(UUID.randomUUID());
        privateJob.setVisibility(JobVisibility.PRIVATE);
        privateJob.setStatus(JobStatus.APPROVED);
        privateJob.setAssignedMentorId(mentorId);
        privateJob.setAssignedMentorEmail("assigned.mentor@test.local");

        when(jobRepo.findById(jobId)).thenReturn(Optional.of(privateJob));
        when(scoreRepo.findById(any())).thenReturn(Optional.empty());
        when(skillRepo.findByJobId(jobId)).thenReturn(List.of());
        when(skillClient.getSkills(targetCandidateId)).thenReturn(List.of());

        UserPrincipal unassignedMentor = UserPrincipal.of(
                UUID.randomUUID(), "other.mentor@test.local", "Other Mentor", "ROLE_MENTOR", null);
        assertThatThrownBy(() -> service.computeMatch(jobId, targetCandidateId, unassignedMentor))
                .isInstanceOf(ResourceNotFoundException.class);

        // Internal/anonymous (principal == null) trên Private JD -> 404
        assertThatThrownBy(() -> service.computeMatch(jobId, targetCandidateId, null))
                .isInstanceOf(ResourceNotFoundException.class);

        // Mentor được gán theo ID -> thành công
        UserPrincipal assignedById = UserPrincipal.of(
                mentorId, "different@test.local", "Assigned Mentor", "ROLE_MENTOR", null);
        assertThat(service.computeMatch(jobId, targetCandidateId, assignedById).jobId()).isEqualTo(jobId);

        // Mentor được gán theo email -> thành công
        UserPrincipal assignedByEmail = UserPrincipal.of(
                UUID.randomUUID(), "ASSIGNED.MENTOR@test.local", "Assigned Mentor", "ROLE_MENTOR", null);
        assertThat(service.computeMatch(jobId, targetCandidateId, assignedByEmail).jobId()).isEqualTo(jobId);
    }

    @Test
    @DisplayName("Internal match endpoint cho phép ROLE_INTERNAL_SERVICE tính điểm cho Private JD và Closed JD")
    void matchCandidateInternal_allowsPrivateAndClosedJobsWithValidInternalToken() throws Exception {
        Job privateJob = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Private IOC JD Internal");
        Job closedJob = saveJob(activeCompany.getId(), JobVisibility.PUBLIC, JobStatus.CLOSED, "Closed Public JD Internal");

        mockMvc.perform(get("/api/v1/jobs/internal/" + privateJob.getId() + "/match/" + enrolledCandidateId)
                        .header("X-Internal-Service-Token", "test-internal-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value(privateJob.getId().toString()))
                .andExpect(jsonPath("$.data.score").value(100.0));

        mockMvc.perform(get("/api/v1/jobs/internal/" + closedJob.getId() + "/match/" + enrolledCandidateId)
                        .header("X-Internal-Service-Token", "test-internal-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value(closedJob.getId().toString()))
                .andExpect(jsonPath("$.data.score").value(100.0));
    }

    @Test
    @DisplayName("JOB-03: MatchController bỏ fallback dev-key và fail-closed khi service-key cấu hình rỗng")
    void matchController_failClosedWhenServiceKeyBlank_keepsInternalTokenWorking() {
        MatchService matchService = mock(MatchService.class);
        MatchScoreRepository matchScoreRepository = mock(MatchScoreRepository.class);
        UUID jobId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        when(matchService.computeMatch(
                eq(jobId),
                eq(userId),
                argThat(p -> p != null && "ROLE_INTERNAL_SERVICE".equals(p.getRole()))))
                .thenReturn(new MatchResultResponse(
                        jobId, userId, 80.0, false, List.of(), List.of(), OffsetDateTime.now(), false));
        when(matchScoreRepository.markStaleByUserId(userId)).thenReturn(1);

        // Khi service-key rỗng và token rỗng -> mọi request dùng key (kể cả "dev-key" hay "") đều bị từ chối 401
        MatchController blankAll = new MatchController(matchService, matchScoreRepository, "", "");
        assertThat(blankAll.matchCandidateInternal(jobId, userId, null, "dev-key").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(blankAll.matchCandidateInternal(jobId, userId, null, "").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(blankAll.markUserScoresStale(userId, null, "dev-key").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(blankAll.markUserScoresStale(userId, null, "").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        // Khi service-key rỗng nhưng internal-service-token có giá trị -> từ chối "dev-key", chấp nhận token đúng
        MatchController tokenOnly = new MatchController(matchService, matchScoreRepository, "   ", "real-internal-token");
        assertThat(tokenOnly.matchCandidateInternal(jobId, userId, null, "dev-key").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(tokenOnly.matchCandidateInternal(jobId, userId, "real-internal-token", null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(tokenOnly.markUserScoresStale(userId, null, "dev-key").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(tokenOnly.markUserScoresStale(userId, "real-internal-token", null).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("PRIVATE JD: HR khác cùng công ty bị 403 khi gọi computeMatch và searchMatchedCandidates; HR chủ sở hữu thành công")
    void computeMatchAndSearchMatchedCandidates_blockSiblingHrOnPrivateJd() {
        UUID hrOwnerId = UUID.randomUUID();
        UUID hrOtherId = UUID.randomUUID();

        Job privateJob = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Owner Private JD");
        privateJob.setOwnerHrId(hrOwnerId);
        privateJob = jobRepository.save(privateJob);

        Job legacyCreatedByPrivateJob = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Legacy Private JD");
        legacyCreatedByPrivateJob.setOwnerHrId(null);
        legacyCreatedByPrivateJob.setProposalId(null);
        legacyCreatedByPrivateJob.setCreatedBy(hrOwnerId.toString());
        legacyCreatedByPrivateJob = jobRepository.save(legacyCreatedByPrivateJob);

        UserPrincipal ownerHr = UserPrincipal.of(hrOwnerId, "hr.owner@test.local", "Owner HR", "ROLE_HR", activeCompany.getId());
        UserPrincipal otherHr = UserPrincipal.of(hrOtherId, "hr.other@test.local", "Other HR", "ROLE_HR", activeCompany.getId());

        UUID privateJobId = privateJob.getId();
        UUID legacyPrivateJobId = legacyCreatedByPrivateJob.getId();

        assertThatThrownBy(() -> matchService.computeMatch(privateJobId, enrolledCandidateId, otherHr))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage(JobOwnershipGuard.PRIVATE_JD_OTHER_HR_MESSAGE);

        assertThatThrownBy(() -> matchService.searchMatchedCandidates(privateJobId, 0, 10, null, otherHr))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage(JobOwnershipGuard.PRIVATE_JD_OTHER_HR_MESSAGE);

        assertThatThrownBy(() -> matchService.computeMatch(legacyPrivateJobId, enrolledCandidateId, otherHr))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage(JobOwnershipGuard.PRIVATE_JD_OTHER_HR_MESSAGE);

        assertThatThrownBy(() -> matchService.searchMatchedCandidates(legacyPrivateJobId, 0, 10, null, otherHr))
                .isInstanceOf(ForbiddenException.class)
                .hasMessage(JobOwnershipGuard.PRIVATE_JD_OTHER_HR_MESSAGE);

        assertThat(matchService.computeMatch(privateJobId, enrolledCandidateId, ownerHr).jobId()).isEqualTo(privateJobId);
        assertThat(matchService.searchMatchedCandidates(privateJobId, 0, 10, null, ownerHr)).isNotNull();
    }
}

