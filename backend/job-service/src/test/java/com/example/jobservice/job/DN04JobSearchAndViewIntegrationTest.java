package com.example.jobservice.job;

import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.match.client.CandidateSkillClient;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.security.JwtTokenProvider;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
class DN04JobSearchAndViewIntegrationTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobSkillRepository jobSkillRepository;

    @Autowired
    private JobViewRepository jobViewRepository;

    @Autowired
    private JwtTokenProvider tokenProvider;

    @MockitoBean
    private CandidateSkillClient candidateSkillClient;

    private MockMvc mockMvc;

    private UUID activeCompanyId;
    private UUID lockedCompanyId;
    private UUID candidateId;
    private String candidateToken;
    private String hrToken;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();

        jobViewRepository.deleteAll();
        jobSkillRepository.deleteAll();
        jobRepository.deleteAll();

        Company activeCompany = companyRepository.findByTaxCode("0109990001")
                .orElseGet(() -> {
                    Company c = new Company();
                    c.setName("DN04 Active Tech");
                    c.setTaxCode("0109990001");
                    c.setLogoUrl("/uploads/logos/active-tech.png");
                    c.setWebsite("https://activetech.example.com");
                    c.setAddress("123 Cầu Giấy");
                    c.setDescription("Công ty công nghệ hàng đầu");
                    c.setStatus(CompanyStatus.ACTIVE);
                    return companyRepository.save(c);
                });
        activeCompany.setStatus(CompanyStatus.ACTIVE);
        activeCompanyId = companyRepository.save(activeCompany).getId();

        Company lockedCompany = companyRepository.findByTaxCode("0109990002")
                .orElseGet(() -> {
                    Company c = new Company();
                    c.setName("DN04 Locked Corp");
                    c.setTaxCode("0109990002");
                    c.setStatus(CompanyStatus.LOCKED);
                    return companyRepository.save(c);
                });
        lockedCompany.setStatus(CompanyStatus.LOCKED);
        lockedCompanyId = companyRepository.save(lockedCompany).getId();

        candidateId = UUID.randomUUID();
        candidateToken = "Bearer " + tokenProvider.generateToken(
                UserPrincipal.of(candidateId, "cand@dn04.test", "Ứng viên DN04", "ROLE_CANDIDATE", null));
        hrToken = "Bearer " + tokenProvider.generateToken(
                UserPrincipal.of(UUID.randomUUID(), "hr@dn04.test", "HR DN04", "ROLE_HR", activeCompanyId));
    }

    private Job createJob(UUID companyId, String title, JobStatus status, LocalDate deadline,
                          JobLevel level, JobType type, String city, String skillCode, int minScore) {
        Job job = new Job();
        job.setCompanyId(companyId);
        job.setTitle(title);
        job.setPosition("Developer");
        job.setLevel(level);
        job.setType(type);
        job.setQuantity(2);
        job.setCity(city);
        job.setWorkMode(WorkMode.ONSITE);
        job.setSalaryMin(BigDecimal.valueOf(15000000));
        job.setSalaryMax(BigDecimal.valueOf(25000000));
        job.setDeadline(deadline);
        job.setStatus(status);
        Job saved = jobRepository.save(job);

        if (skillCode != null) {
            jobSkillRepository.save(new JobSkill(saved.getId(), skillCode, skillCode, skillCode, true, minScore));
        }
        return saved;
    }

    @Test
    @DisplayName("1. Bảo mật: PENDING/DRAFT/REJECTED, hết hạn, công ty LOCKED không lộ; ?status=PENDING vẫn không lộ")
    void security_onlyApprovedActiveNotExpired() throws Exception {
        Job approved = createJob(activeCompanyId, "Approved Active Job", JobStatus.APPROVED, LocalDate.now().plusDays(10),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);
        createJob(activeCompanyId, "Pending Job", JobStatus.PENDING, LocalDate.now().plusDays(10),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);
        createJob(activeCompanyId, "Draft Job", JobStatus.DRAFT, LocalDate.now().plusDays(10),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);
        createJob(activeCompanyId, "Rejected Job", JobStatus.REJECTED, LocalDate.now().plusDays(10),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);
        createJob(activeCompanyId, "Expired Job", JobStatus.APPROVED, LocalDate.now().minusDays(1),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);
        createJob(lockedCompanyId, "Locked Company Job", JobStatus.APPROVED, LocalDate.now().plusDays(10),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);

        mockMvc.perform(get("/api/v1/jobs").param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pagination.totalElements").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(approved.getId().toString()))
                .andExpect(jsonPath("$.data.items[0].companyLogoUrl").value("/uploads/logos/active-tech.png"));
    }

    @Test
    @DisplayName("2. Kết hợp nhiều bộ lọc (q + level + type + city + skillIds) và escape % _ trong q")
    void combinedFiltersAndLikeEscape() throws Exception {
        Job target = createJob(activeCompanyId, "Java 100%_Backend", JobStatus.APPROVED, LocalDate.now().plusDays(10),
                JobLevel.MIDDLE, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);
        createJob(activeCompanyId, "Java Backend Normal", JobStatus.APPROVED, LocalDate.now().plusDays(10),
                JobLevel.MIDDLE, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);
        createJob(activeCompanyId, "Python 100%_Data", JobStatus.APPROVED, LocalDate.now().plusDays(10),
                JobLevel.SENIOR, JobType.PARTTIME, "Đà Nẵng", "PYTHON", 70);

        mockMvc.perform(get("/api/v1/jobs")
                        .param("q", "100%_")
                        .param("level", "MID")
                        .param("type", "FULL_TIME")
                        .param("city", "hà nội")
                        .param("skillIds", "java_core,react"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pagination.totalElements").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(target.getId().toString()));
    }

    @Test
    @DisplayName("3. sort=match xếp đúng thứ tự điểm; khách ẩn danh matchScore=null; client lỗi vẫn trả 200")
    void matchSortAndFallback() throws Exception {
        Job lowMatch = createJob(activeCompanyId, "Low Match Job", JobStatus.APPROVED, LocalDate.now().plusDays(10),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "PYTHON", 80);
        Job highMatch = createJob(activeCompanyId, "High Match Job", JobStatus.APPROVED, LocalDate.now().plusDays(10),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);

        when(candidateSkillClient.getSkills(candidateId)).thenReturn(List.of(
                new CandidateSkillScore("JAVA_CORE", "JAVA_CORE", "Java Core", 90, 90)
        ));

        mockMvc.perform(get("/api/v1/jobs")
                        .header("Authorization", candidateToken)
                        .param("sort", "match"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(highMatch.getId().toString()))
                .andExpect(jsonPath("$.data.items[0].matchScore").value(100.0))
                .andExpect(jsonPath("$.data.items[1].id").value(lowMatch.getId().toString()))
                .andExpect(jsonPath("$.data.items[1].matchScore").value(0.0));

        // Khách ẩn danh: matchScore = null
        mockMvc.perform(get("/api/v1/jobs").param("sort", "match"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].matchScore").value(nullValue()));

        // Client lỗi: vẫn trả 200 với matchScore = null
        when(candidateSkillClient.getSkills(any())).thenThrow(new RuntimeException("Service down"));
        mockMvc.perform(get("/api/v1/jobs")
                        .header("Authorization", candidateToken)
                        .param("sort", "match"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].matchScore").value(nullValue()));
    }

    @Test
    @DisplayName("4. Phân trang: total đúng, trang 2 không trùng trang 1")
    void paginationNoOverlap() throws Exception {
        for (int i = 1; i <= 5; i++) {
            createJob(activeCompanyId, "Paged Job " + i, JobStatus.APPROVED, LocalDate.now().plusDays(10),
                    JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);
        }

        MvcResult page0 = mockMvc.perform(get("/api/v1/jobs").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pagination.totalElements").value(5))
                .andExpect(jsonPath("$.data.items", hasSize(2)))
                .andReturn();

        MvcResult page1 = mockMvc.perform(get("/api/v1/jobs").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pagination.totalElements").value(5))
                .andExpect(jsonPath("$.data.items", hasSize(2)))
                .andReturn();

        String body0 = page0.getResponse().getContentAsString();
        String body1 = page1.getResponse().getContentAsString();
        assertThat(body0).isNotEqualTo(body1);
    }

    @Test
    @DisplayName("5. GET /jobs/{id}: ghi job_views cho CANDIDATE và khách, không ghi cho HR, 404 không ghi")
    void jobDetailAndJobViews() throws Exception {
        Job approved = createJob(activeCompanyId, "Detail View Job", JobStatus.APPROVED, LocalDate.now().plusDays(10),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);
        Job draft = createJob(activeCompanyId, "Draft Detail Job", JobStatus.DRAFT, LocalDate.now().plusDays(10),
                JobLevel.JUNIOR, JobType.FULLTIME, "Hà Nội", "JAVA_CORE", 70);

        // 1. Candidate mở -> +1 view với user_id
        mockMvc.perform(get("/api/v1/jobs/" + approved.getId()).header("Authorization", candidateToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.companyLogoUrl").value("/uploads/logos/active-tech.png"))
                .andExpect(jsonPath("$.data.companyWebsite").value("https://activetech.example.com"))
                .andExpect(jsonPath("$.data.companyAddress").value("123 Cầu Giấy"))
                .andExpect(jsonPath("$.data.companyDescription").value("Công ty công nghệ hàng đầu"));
        assertThat(jobViewRepository.countByJobId(approved.getId())).isEqualTo(1);

        // 2. Khách mở -> +1 view với user_id null
        mockMvc.perform(get("/api/v1/jobs/" + approved.getId()))
                .andExpect(status().isOk());
        assertThat(jobViewRepository.countByJobId(approved.getId())).isEqualTo(2);

        // 3. HR mở -> không +1
        mockMvc.perform(get("/api/v1/jobs/" + approved.getId()).header("Authorization", hrToken))
                .andExpect(status().isOk());
        assertThat(jobViewRepository.countByJobId(approved.getId())).isEqualTo(2);

        // 4. JD không xem được -> 404 và không ghi
        mockMvc.perform(get("/api/v1/jobs/" + draft.getId()).header("Authorization", candidateToken))
                .andExpect(status().isNotFound());
        assertThat(jobViewRepository.countByJobId(draft.getId())).isZero();
    }
}

