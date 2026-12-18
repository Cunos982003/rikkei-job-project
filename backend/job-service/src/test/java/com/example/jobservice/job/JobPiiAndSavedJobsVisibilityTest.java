package com.example.jobservice.job;

import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.dto.SavedJobResponse;
import com.example.jobservice.job.repository.SavedJobRepository;
import com.example.jobservice.job.service.SavedJobService;
import com.example.jobservice.security.JwtTokenProvider;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class JobPiiAndSavedJobsVisibilityTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobEnrolledCandidateRepository enrolledRepository;

    @Autowired
    private SavedJobRepository savedJobRepository;

    @Autowired
    private SavedJobService savedJobService;

    @Autowired
    private JwtTokenProvider tokenProvider;

    private MockMvc mockMvc;

    private Company activeCompany;
    private Company lockedCompany;
    private UUID candidate1Id;
    private UUID candidate2Id;
    private UUID mentorId;
    private String candidate1Token;
    private String hrToken;
    private String staffToken;
    private String mentorToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();

        activeCompany = new Company();
        activeCompany.setName("JOB-05 Active Co");
        activeCompany.setTaxCode(String.valueOf(5000000000L + Math.abs(UUID.randomUUID().hashCode() % 499999999)));
        activeCompany.setStatus(CompanyStatus.ACTIVE);
        activeCompany = companyRepository.save(activeCompany);

        lockedCompany = new Company();
        lockedCompany.setName("JOB-05 Locked Co");
        lockedCompany.setTaxCode(String.valueOf(6000000000L + Math.abs(UUID.randomUUID().hashCode() % 399999999)));
        lockedCompany.setStatus(CompanyStatus.LOCKED);
        lockedCompany = companyRepository.save(lockedCompany);

        candidate1Id = UUID.randomUUID();
        candidate2Id = UUID.randomUUID();
        mentorId = UUID.randomUUID();

        candidate1Token = "Bearer " + tokenProvider.generateToken(
                UserPrincipal.of(candidate1Id, "intern1@test.local", "Intern One", "ROLE_CANDIDATE", null));
        hrToken = "Bearer " + tokenProvider.generateToken(
                UserPrincipal.of(UUID.randomUUID(), "hr@test.local", "HR Owner", "ROLE_HR", activeCompany.getId()));
        staffToken = "Bearer " + tokenProvider.generateToken(
                UserPrincipal.of(UUID.randomUUID(), "staff@test.local", "Staff", "ROLE_STAFF", null));
        mentorToken = "Bearer " + tokenProvider.generateToken(
                UserPrincipal.of(mentorId, "mentor@test.local", "Mentor", "ROLE_MENTOR", null));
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
        job.setDeadline(LocalDate.now().plusDays(30));
        job.setStatus(status);
        job.setAssignedMentorId(mentorId);
        job.setAssignedMentorEmail("mentor@test.local");
        job.setIocBatchId("IOC-2026-B1");
        return jobRepository.save(job);
    }

    private void enroll(UUID jobId, UUID userId, String email, String name, String status) {
        JobEnrolledCandidate ec = new JobEnrolledCandidate();
        ec.setJobId(jobId);
        ec.setUserId(userId);
        ec.setCandidateEmail(email);
        ec.setCandidateName(name);
        ec.setBatchId("IOC-2026-B1");
        ec.setStatus(status);
        enrolledRepository.save(ec);
    }

    private void saveBookmark(UUID userId, UUID jobId) {
        SavedJob saved = new SavedJob();
        saved.setId(UUID.randomUUID());
        saved.setUserId(userId);
        saved.setJobId(jobId);
        saved.setSavedAt(OffsetDateTime.now(ZoneOffset.UTC));
        savedJobRepository.save(saved);
    }

    @Test
    @DisplayName("JOB-05a: Ứng viên được ghi danh gọi GET /api/v1/jobs/{privateId} nhận enrolledCandidates rỗng; HR/Staff/Mentor được gán vẫn thấy danh sách")
    void getPrivateJob_hidesEnrolledCandidatesFromCandidate_showsToHrStaffAssignedMentor() throws Exception {
        Job privateJob = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Private IOC JD");
        enroll(privateJob.getId(), candidate1Id, "intern1@test.local", "Intern One", JobEnrolledCandidate.STATUS_ACTIVE);
        enroll(privateJob.getId(), candidate2Id, "intern2@test.local", "Intern Two", JobEnrolledCandidate.STATUS_ACTIVE);

        // Ứng viên được ghi danh -> 200 nhưng enrolledCandidates phải rỗng (không lộ PII bạn cùng đợt)
        mockMvc.perform(get("/api/v1/jobs/" + privateJob.getId())
                        .header("Authorization", candidate1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(privateJob.getId().toString()))
                .andExpect(jsonPath("$.data.enrolledCandidates", hasSize(0)));

        // HR đúng công ty -> thấy đủ 2 thực tập sinh
        mockMvc.perform(get("/api/v1/jobs/" + privateJob.getId())
                        .header("Authorization", hrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enrolledCandidates", hasSize(2)));

        // STAFF -> thấy đủ 2 thực tập sinh
        mockMvc.perform(get("/api/v1/jobs/" + privateJob.getId())
                        .header("Authorization", staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enrolledCandidates", hasSize(2)));

        // Mentor được gán -> thấy đủ 2 thực tập sinh
        mockMvc.perform(get("/api/v1/jobs/" + privateJob.getId())
                        .header("Authorization", mentorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enrolledCandidates", hasSize(2)));
    }

    @Test
    @DisplayName("JOB-05b: Ứng viên đã ghi danh vào Private JD nhưng JD chưa APPROVED/đã CLOSED hoặc công ty LOCKED -> 404")
    void getPrivateJob_enrolledCandidateGets404WhenNotApprovedOrCompanyLocked() throws Exception {
        Job closedPrivate = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.CLOSED, "Closed Private JD");
        enroll(closedPrivate.getId(), candidate1Id, "intern1@test.local", "Intern One", JobEnrolledCandidate.STATUS_ACTIVE);

        mockMvc.perform(get("/api/v1/jobs/" + closedPrivate.getId())
                        .header("Authorization", candidate1Token))
                .andExpect(status().isNotFound());

        Job pendingPrivate = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.PENDING, "Pending Private JD");
        enroll(pendingPrivate.getId(), candidate1Id, "intern1@test.local", "Intern One", JobEnrolledCandidate.STATUS_ACTIVE);

        mockMvc.perform(get("/api/v1/jobs/" + pendingPrivate.getId())
                        .header("Authorization", candidate1Token))
                .andExpect(status().isNotFound());

        Job lockedCompanyPrivate = saveJob(lockedCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Locked Co Private JD");
        enroll(lockedCompanyPrivate.getId(), candidate1Id, "intern1@test.local", "Intern One", JobEnrolledCandidate.STATUS_ACTIVE);

        mockMvc.perform(get("/api/v1/jobs/" + lockedCompanyPrivate.getId())
                        .header("Authorization", candidate1Token))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("JOB-05c: SavedJobService.getSavedJobs ẩn JD đã đóng, công ty LOCKED hoặc Private JD không còn ACTIVE ghi danh nhưng không xóa bản ghi saved_jobs")
    void getSavedJobs_filtersOutInaccessibleJobsWithoutDeletingBookmarks() {
        Job visiblePublic = saveJob(activeCompany.getId(), JobVisibility.PUBLIC, JobStatus.APPROVED, "Public Active");
        Job visiblePrivate = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Private Active Enrolled");
        enroll(visiblePrivate.getId(), candidate1Id, "intern1@test.local", "Intern One", JobEnrolledCandidate.STATUS_ACTIVE);

        Job closedPublic = saveJob(activeCompany.getId(), JobVisibility.PUBLIC, JobStatus.CLOSED, "Public Closed");
        Job lockedPublic = saveJob(lockedCompany.getId(), JobVisibility.PUBLIC, JobStatus.APPROVED, "Locked Company Job");
        Job removedPrivate = saveJob(activeCompany.getId(), JobVisibility.PRIVATE, JobStatus.APPROVED, "Private Removed");
        enroll(removedPrivate.getId(), candidate1Id, "intern1@test.local", "Intern One", JobEnrolledCandidate.STATUS_REMOVED);

        saveBookmark(candidate1Id, visiblePublic.getId());
        saveBookmark(candidate1Id, visiblePrivate.getId());
        saveBookmark(candidate1Id, closedPublic.getId());
        saveBookmark(candidate1Id, lockedPublic.getId());
        saveBookmark(candidate1Id, removedPrivate.getId());

        List<SavedJobResponse> visibleSaved = savedJobService.getSavedJobs(candidate1Id);
        assertThat(visibleSaved)
                .extracting(SavedJobResponse::id)
                .containsExactlyInAnyOrder(visiblePublic.getId(), visiblePrivate.getId());

        // Không được xóa bản ghi khỏi bảng saved_jobs
        assertThat(savedJobRepository.findByUserIdOrderBySavedAtDesc(candidate1Id)).hasSize(5);
    }
}

