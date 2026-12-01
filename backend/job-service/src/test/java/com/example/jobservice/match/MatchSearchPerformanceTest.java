package com.example.jobservice.match;

import com.example.jobservice.candidatesearch.CandidateSearchService;
import com.example.jobservice.candidatesearch.client.StubPublicCandidateClient;
import com.example.jobservice.candidatesearch.dto.CandidateSearchItem;
import com.example.jobservice.candidatesearch.dto.PublicCandidate;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.match.client.StubCandidateSkillClient;
import com.example.jobservice.match.domain.MatchScore;
import com.example.jobservice.match.domain.MatchScoreRepository;
import com.example.jobservice.match.dto.CandidateSummaryDto;
import com.example.jobservice.match.dto.MatchedCandidateCardResponse;
import com.example.jobservice.match.service.MatchService;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
public class MatchSearchPerformanceTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private MatchService matchService;

    @Autowired
    private CandidateSearchService candidateSearchService;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobSkillRepository jobSkillRepository;

    @Autowired
    private MatchScoreRepository matchScoreRepository;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Autowired
    private StubCandidateSkillClient candidateSkillClient;

    @Autowired
    private StubPublicCandidateClient publicCandidateClient;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private MockMvc mvc;
    private UUID companyId;
    private UUID jobId;
    private UserPrincipal hrPrincipal;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        candidateSkillClient.clear();
        publicCandidateClient.clear();

        Company company = new Company();
        company.setName("NT16 Test Co");
        company.setTaxCode(String.valueOf(1000000000L + Math.abs(UUID.randomUUID().hashCode() % 899999999)));
        company.setStatus(CompanyStatus.ACTIVE);
        company = companyRepository.save(company);
        companyId = company.getId();

        hrPrincipal = UserPrincipal.of(UUID.randomUUID(), "hr@test.com", "HR Test", "ROLE_HR", companyId);

        Job job = new Job();
        job.setCompanyId(companyId);
        job.setTitle("Backend Java Engineer");
        job.setPosition("Senior Backend");
        job.setLevel(JobLevel.SENIOR);
        job.setType(JobType.FULLTIME);
        job.setQuantity(3);
        job.setCity("Hà Nội");
        job.setAddress("123 Phố Vọng");
        job.setWorkMode(WorkMode.HYBRID);
        job.setSalaryMin(new BigDecimal("20000000"));
        job.setSalaryMax(new BigDecimal("40000000"));
        job.setDeadline(LocalDate.now().plusMonths(1));
        job.setStatus(JobStatus.APPROVED);
        job.setCreatedBy("hr@test.com");
        job = jobRepository.save(job);
        jobId = job.getId();

        jobSkillRepository.save(new JobSkill(jobId, "sk-java", "JAVA_CORE", "Java Core", true, 70));
        jobSkillRepository.save(new JobSkill(jobId, "sk-spring", "SPRING_BOOT", "Spring Boot", true, 60));
        jobSkillRepository.save(new JobSkill(jobId, "sk-sql", "SQL", "SQL Database", false, 50));
    }

    @Test
    @DisplayName("NT-16: Tìm kiếm ứng viên theo JD trả kết quả xếp hạng matchScore DESC và giới hạn size <= 50")
    void searchMatchedCandidates_returnsRankedAndPaginated() {
        // Tạo 3 ứng viên với các điểm số khác nhau
        UUID cand1 = UUID.randomUUID();
        UUID cand2 = UUID.randomUUID();
        UUID cand3 = UUID.randomUUID();

        // cand1: Đạt tối đa (Java 80, Spring 70, SQL 60) -> 100đ
        candidateSkillClient.setSkills(cand1, List.of(
                new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", 80, null),
                new CandidateSkillScore("sk-spring", "SPRING_BOOT", "Spring Boot", 70, null),
                new CandidateSkillScore("sk-sql", "SQL", "SQL", 60, null)
        ));
        candidateSkillClient.setSummary(cand1, new CandidateSummaryDto(cand1, "Nguyễn Văn Nhất", "Senior Java", null, "Java", 90, List.of()));

        // cand2: Đạt vừa đủ (Java 70, Spring 30 (50%), SQL 0) -> điểm thấp hơn
        candidateSkillClient.setSkills(cand2, List.of(
                new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", 70, null),
                new CandidateSkillScore("sk-spring", "SPRING_BOOT", "Spring Boot", 30, null)
        ));
        candidateSkillClient.setSummary(cand2, new CandidateSummaryDto(cand2, "Trần Văn Nhì", "Junior Java", null, "Java", 65, List.of()));

        // cand3: Không có kỹ năng nào -> 0đ, belowMinimum = true
        candidateSkillClient.setSkills(cand3, List.of());
        candidateSkillClient.setSummary(cand3, new CandidateSummaryDto(cand3, "Lê Văn Ba", "Fresher", null, "Java", 50, List.of()));

        // Gọi tìm kiếm lần 1: Tính toán và lưu cache vào match_scores
        PageResult<MatchedCandidateCardResponse> result = matchService.searchMatchedCandidates(jobId, 0, 100, null, hrPrincipal);

        assertThat(result.items()).hasSize(3);
        // Kiểm tra size bị giới hạn tối đa 50 theo quy định NT-16
        assertThat(result.pagination().size()).isEqualTo(50);

        // Kiểm tra thứ tự sắp xếp theo điểm giảm dần
        assertThat(result.items().get(0).userId()).isEqualTo(cand1);
        assertThat(result.items().get(0).matchScore()).isGreaterThan(result.items().get(1).matchScore());
        assertThat(result.items().get(1).userId()).isEqualTo(cand2);
        assertThat(result.items().get(2).userId()).isEqualTo(cand3);
        assertThat(result.items().get(2).belowMinimum()).isTrue();

        // Kiểm tra dữ liệu trong DB match_scores
        List<MatchScore> scoresInDb = matchScoreRepository.findByJobId(jobId);
        assertThat(scoresInDb).hasSize(3);
        assertThat(scoresInDb).allMatch(ms -> !ms.isStale());

        // Gọi lần 2: Đọc trực tiếp từ cache, không cần tính lại
        long t1 = System.currentTimeMillis();
        PageResult<MatchedCandidateCardResponse> cachedResult = matchService.searchMatchedCandidates(jobId, 0, 20, null, hrPrincipal);
        long elapsed = System.currentTimeMillis() - t1;

        assertThat(cachedResult.items()).hasSize(3);
        assertThat(elapsed).isLessThan(500); // Rất nhanh vì dùng cache và index
    }

    @Test
    @DisplayName("NT-16: Đổi kỹ năng JD -> đánh dấu stale -> lần tìm sau điểm khớp cập nhật đúng")
    void updateJobSkills_marksStale_andRecomputesCorrectly() {
        UUID candId = UUID.randomUUID();
        candidateSkillClient.setSkills(candId, List.of(
                new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", 70, null),
                new CandidateSkillScore("sk-spring", "SPRING_BOOT", "Spring Boot", 60, null)
        ));
        candidateSkillClient.setSummary(candId, new CandidateSummaryDto(candId, "Test Candidate", "Dev", null, "Java", 80, List.of()));

        // Lần tìm 1
        PageResult<MatchedCandidateCardResponse> res1 = matchService.searchMatchedCandidates(jobId, 0, 10, null, hrPrincipal);
        BigDecimal score1 = res1.items().get(0).matchScore();

        // Giả lập đổi kỹ năng JD: tăng yêu cầu Java Core lên minScore = 100 và đánh dấu stale
        JobSkill skill = jobSkillRepository.findById(new JobSkillId(jobId, "sk-java")).orElseThrow();
        skill.setMinScore(100);
        jobSkillRepository.saveAndFlush(skill);
        matchScoreRepository.markStaleByJobId(jobId);
        entityManager.clear();

        // Kiểm tra trong DB đã bị đánh dấu stale
        List<MatchScore> staleScores = matchScoreRepository.findByJobId(jobId);
        assertThat(staleScores.get(0).isStale()).isTrue();

        // Lần tìm 2: Tự động phát hiện stale và tính toán lại điểm khớp mới
        PageResult<MatchedCandidateCardResponse> res2 = matchService.searchMatchedCandidates(jobId, 0, 10, null, hrPrincipal);
        BigDecimal score2 = res2.items().get(0).matchScore();

        // Do yêu cầu Java Core tăng từ 70 lên 100, tỷ lệ đạt giảm -> điểm mới phải thấp hơn điểm cũ
        assertThat(score2).isLessThan(score1);

        // Cờ stale đã được làm mới về false
        List<MatchScore> freshScores = matchScoreRepository.findByJobId(jobId);
        assertThat(freshScores.get(0).isStale()).isFalse();
    }

    @Test
    @DisplayName("NT-16: Benchmark 1.000 ứng viên qua DN-03 CandidateSearchService (10 lần, trung bình < 1s) + header X-Response-Time + cap size <= 50")
    void dn03CandidateSearch_1000Candidates_underOneSecondAndCachesMatchScores() throws Exception {
        List<PublicCandidate> bulk = new ArrayList<>(1000);
        for (int i = 0; i < 1000; i++) {
            UUID uid = UUID.randomUUID();
            int javaScore = 50 + (i % 50);
            int springScore = 40 + (i % 60);
            int sqlScore = 30 + (i % 70);
            bulk.add(new PublicCandidate(
                    uid,
                    "Ứng viên Test " + i,
                    null,
                    "Backend Developer",
                    "Java Fullstack",
                    List.of(
                            new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", javaScore, null),
                            new CandidateSkillScore("sk-spring", "SPRING_BOOT", "Spring Boot", springScore, null),
                            new CandidateSkillScore("sk-sql", "SQL", "SQL Database", sqlScore, null)
                    )
            ));
        }
        publicCandidateClient.setCandidates(bulk);

        long totalMs = 0;
        for (int run = 0; run < 10; run++) {
            long t0 = System.currentTimeMillis();
            PageResult<CandidateSearchItem> page = candidateSearchService.search(jobId, hrPrincipal, null, List.of(), null, 0, 20);
            long elapsed = System.currentTimeMillis() - t0;
            totalMs += elapsed;
            assertThat(page.items()).hasSize(20);
            assertThat(page.pagination().totalElements()).isEqualTo(1000L);
            assertThat(page.items().get(0).score()).isGreaterThanOrEqualTo(page.items().get(19).score());
        }

        double avgMs = totalMs / 10.0;
        System.out.println("[NT-16 BENCHMARK] Average over 10 runs (1,000 candidates): " + avgMs + " ms");
        assertThat(avgMs).isLessThan(1000.0);
        assertThat(matchScoreRepository.findFreshUserIdsByJobId(jobId)).hasSize(1000);

        // Kiểm tra HTTP controller: giới hạn size <= 50 và trả về X-Response-Time
        String token = "Bearer " + jwtTokenProvider.generateToken(hrPrincipal);
        mvc.perform(get("/api/v1/jobs/" + jobId + "/candidates")
                        .queryParam("size", "200")
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Response-Time"))
                .andExpect(jsonPath("$.data.pagination.size").value(50))
                .andExpect(jsonPath("$.data.items.length()").value(50));

        // Kiểm tra endpoint internal mark-stale yêu cầu xác thực hoặc service-key hợp lệ
        UUID sampleUid = bulk.get(0).userId();
        mvc.perform(post("/api/v1/jobs/internal/match-scores/mark-stale/" + sampleUid))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/v1/jobs/internal/match-scores/mark-stale/" + sampleUid)
                        .header("X-Service-Key", "dev-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedRows").value(1));
    }
}
