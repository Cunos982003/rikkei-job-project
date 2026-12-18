package com.example.jobservice.match;

import com.example.jobservice.common.PageResult;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.match.client.CandidateSkillClient;
import com.example.jobservice.match.client.CandidateSkillScore;
import com.example.jobservice.match.client.StubCandidateSkillClient;
import com.example.jobservice.match.domain.MatchScore;
import com.example.jobservice.match.domain.MatchScoreRepository;
import com.example.jobservice.match.dto.CandidateSummaryDto;
import com.example.jobservice.match.dto.MatchedCandidateCardResponse;
import com.example.jobservice.match.service.MatchService;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MatchSearchFilteringAndCapTest {

    @Autowired
    private MatchService matchService;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JobSkillRepository jobSkillRepository;

    @Autowired
    private MatchScoreRepository matchScoreRepository;

    @Autowired
    private StubCandidateSkillClient candidateSkillClient;

    private UUID companyId;
    private UUID jobId;
    private UserPrincipal hrPrincipal;

    @BeforeEach
    void setUp() {
        candidateSkillClient.clear();

        Company company = new Company();
        company.setName("JOB-04 Test Co");
        company.setTaxCode(String.valueOf(4000000000L + Math.abs(UUID.randomUUID().hashCode() % 599999999)));
        company.setStatus(CompanyStatus.ACTIVE);
        company = companyRepository.save(company);
        companyId = company.getId();

        hrPrincipal = UserPrincipal.of(UUID.randomUUID(), "hr.job04@test.local", "HR", "ROLE_HR", companyId);

        Job job = new Job();
        job.setCompanyId(companyId);
        job.setTitle("Java Backend Engineer");
        job.setPosition("Backend");
        job.setLevel(JobLevel.MIDDLE);
        job.setType(JobType.FULLTIME);
        job.setQuantity(2);
        job.setCity("Hà Nội");
        job.setWorkMode(WorkMode.HYBRID);
        job.setDeadline(LocalDate.now().plusDays(30));
        job.setStatus(JobStatus.APPROVED);
        job = jobRepository.save(job);
        jobId = job.getId();

        jobSkillRepository.save(new JobSkill(jobId, "sk-java", "JAVA_CORE", "Java Core", true, 100));
    }

    @Test
    @DisplayName("JOB-04a: Ứng viên đã rút công khai không xuất hiện dù bảng match_scores vẫn còn bản ghi")
    void searchMatchedCandidates_excludesWithdrawnCandidatesEvenWhenMatchScoreExists() {
        UUID publicUser = UUID.randomUUID();
        UUID withdrawnUser = UUID.randomUUID();

        // Lưu sẵn điểm trong match_scores cho ứng viên đã rút công khai (điểm rất cao 100)
        matchScoreRepository.save(new MatchScore(
                jobId, withdrawnUser, new BigDecimal("100.00"), false,
                "{\"met\":[],\"missing\":[]}", false, OffsetDateTime.now()));

        // Chỉ còn publicUser trong danh sách ứng viên công khai
        candidateSkillClient.setSkills(publicUser, List.of(
                new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", 70, null)));
        candidateSkillClient.setSummary(publicUser, new CandidateSummaryDto(
                publicUser, "Nguyễn Công Khai", "Java Developer", null, "Java", 80, List.of()));
        candidateSkillClient.setSummary(withdrawnUser, new CandidateSummaryDto(
                withdrawnUser, "Trần Rút Công Khai", "Java Architect", null, "Java", 95, List.of()));

        // Không có keyword -> chỉ trả publicUser, total = 1
        PageResult<MatchedCandidateCardResponse> noKeyword =
                matchService.searchMatchedCandidates(jobId, 0, 10, null, hrPrincipal);
        assertThat(noKeyword.pagination().totalElements()).isEqualTo(1L);
        assertThat(noKeyword.items()).extracting(MatchedCandidateCardResponse::userId)
                .containsExactly(publicUser);

        // Có keyword khớp cả hai tên/headline -> vẫn chỉ trả publicUser, total = 1
        PageResult<MatchedCandidateCardResponse> withKeyword =
                matchService.searchMatchedCandidates(jobId, 0, 10, "Java", hrPrincipal);
        assertThat(withKeyword.pagination().totalElements()).isEqualTo(1L);
        assertThat(withKeyword.items()).extracting(MatchedCandidateCardResponse::userId)
                .containsExactly(publicUser);
    }

    @Test
    @DisplayName("JOB-04b: Tìm theo keyword + phân trang trả đúng trang và đúng totalElements đã lọc")
    void searchMatchedCandidates_keywordFiltersBeforePaginationAndReturnsAccurateTotal() {
        UUID nonMatchHigh = UUID.randomUUID(); // 100đ, Python
        UUID match1 = UUID.randomUUID();       // 90đ, Java
        UUID nonMatchMid = UUID.randomUUID();  // 80đ, Go
        UUID match2 = UUID.randomUUID();       // 70đ, Java
        UUID match3 = UUID.randomUUID();       // 60đ, Java

        candidateSkillClient.setSkills(nonMatchHigh, List.of(new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", 100, null)));
        candidateSkillClient.setSummary(nonMatchHigh, new CandidateSummaryDto(nonMatchHigh, "Lê A", "Python Engineer", null, "Python", 90, List.of()));

        candidateSkillClient.setSkills(match1, List.of(new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", 90, null)));
        candidateSkillClient.setSummary(match1, new CandidateSummaryDto(match1, "Nguyễn B", "Java Backend", null, "Backend", 85, List.of()));

        candidateSkillClient.setSkills(nonMatchMid, List.of(new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", 80, null)));
        candidateSkillClient.setSummary(nonMatchMid, new CandidateSummaryDto(nonMatchMid, "Phạm C", "Go Developer", null, "Cloud", 80, List.of()));

        candidateSkillClient.setSkills(match2, List.of(new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", 70, null)));
        candidateSkillClient.setSummary(match2, new CandidateSummaryDto(match2, "Trần D", "Spring Engineer", null, "Java Fullstack", 75, List.of()));

        candidateSkillClient.setSkills(match3, List.of(new CandidateSkillScore("sk-java", "JAVA_CORE", "Java Core", 60, null)));
        candidateSkillClient.setSummary(match3, new CandidateSummaryDto(match3, "Đỗ Java E", "Developer", null, "Web", 70, List.of()));

        // Trang 0, size 2 -> phải chứa đủ 2 ứng viên khớp [match1, match2] và total = 3
        PageResult<MatchedCandidateCardResponse> page0 =
                matchService.searchMatchedCandidates(jobId, 0, 2, "java", hrPrincipal);
        assertThat(page0.pagination().totalElements()).isEqualTo(3L);
        assertThat(page0.pagination().totalPages()).isEqualTo(2);
        assertThat(page0.items()).extracting(MatchedCandidateCardResponse::userId)
                .containsExactly(match1, match2);

        // Trang 1, size 2 -> phải chứa [match3] và total = 3
        PageResult<MatchedCandidateCardResponse> page1 =
                matchService.searchMatchedCandidates(jobId, 1, 2, "java", hrPrincipal);
        assertThat(page1.pagination().totalElements()).isEqualTo(3L);
        assertThat(page1.items()).extracting(MatchedCandidateCardResponse::userId)
                .containsExactly(match3);
    }

    @Test
    @DisplayName("JOB-04c: Trần tính lại điểm mỗi request (app.match.max-recompute-per-request) giới hạn số lần gọi getSkills")
    void searchMatchedCandidates_enforcesRecomputeCapPerRequest() {
        JobRepository jobRepo = mock(JobRepository.class);
        JobSkillRepository skillRepo = mock(JobSkillRepository.class);
        MatchScoreRepository scoreRepo = mock(MatchScoreRepository.class);
        CandidateSkillClient skillClient = mock(CandidateSkillClient.class);

        MatchService cappedService = new MatchService(jobRepo, skillRepo, scoreRepo, skillClient, null);
        cappedService.setMaxRecomputePerRequest(2);

        UUID testJobId = UUID.randomUUID();
        UUID testCompanyId = UUID.randomUUID();
        Job job = new Job();
        job.setId(testJobId);
        job.setCompanyId(testCompanyId);
        job.setStatus(JobStatus.APPROVED);

        List<UUID> publicUsers = List.of(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        when(jobRepo.findById(testJobId)).thenReturn(Optional.of(job));
        when(skillClient.getPublicCandidateUserIds()).thenReturn(publicUsers);
        when(scoreRepo.findFreshUserIdsByJobId(testJobId)).thenReturn(List.of());
        when(skillRepo.findByJobId(testJobId)).thenReturn(List.of());
        when(scoreRepo.findByJobId(testJobId)).thenReturn(List.of());
        when(skillClient.getSkills(any())).thenReturn(List.of());
        when(scoreRepo.findByJobIdAndUserIdInOrderByScoreDesc(eq(testJobId), anyCollection(), any(Pageable.class)))
                .thenReturn(Page.empty());

        UserPrincipal hr = UserPrincipal.of(UUID.randomUUID(), "hr@test.local", "HR", "ROLE_HR", testCompanyId);
        cappedService.searchMatchedCandidates(testJobId, 0, 10, null, hr);

        // Có 5 ứng viên chưa có điểm, nhưng trần = 2 -> chỉ gọi getSkills đúng 2 lần
        verify(skillClient, times(2)).getSkills(any(UUID.class));
        verify(scoreRepo, times(1)).saveAll(argThat(iterable -> {
            int count = 0;
            for (MatchScore ignored : iterable) count++;
            return count == 2;
        }));
    }

    @Test
    @DisplayName("JOB-04a: Chia lô truy vấn IN khi danh sách publicUserIds vượt 500 phần tử")
    void searchMatchedCandidates_chunksLargePublicUserIdLists() {
        JobRepository jobRepo = mock(JobRepository.class);
        JobSkillRepository skillRepo = mock(JobSkillRepository.class);
        MatchScoreRepository scoreRepo = mock(MatchScoreRepository.class);
        CandidateSkillClient skillClient = mock(CandidateSkillClient.class);

        MatchService service = new MatchService(jobRepo, skillRepo, scoreRepo, skillClient, null);

        UUID testJobId = UUID.randomUUID();
        UUID testCompanyId = UUID.randomUUID();
        Job job = new Job();
        job.setId(testJobId);
        job.setCompanyId(testCompanyId);
        job.setStatus(JobStatus.APPROVED);

        List<UUID> largePublicUsers = new ArrayList<>(650);
        for (int i = 0; i < 650; i++) {
            largePublicUsers.add(UUID.randomUUID());
        }

        UUID topFromChunk2 = largePublicUsers.get(600);
        UUID secondFromChunk1 = largePublicUsers.get(10);

        when(jobRepo.findById(testJobId)).thenReturn(Optional.of(job));
        when(skillClient.getPublicCandidateUserIds()).thenReturn(largePublicUsers);
        when(scoreRepo.findFreshUserIdsByJobId(testJobId)).thenReturn(largePublicUsers);
        when(scoreRepo.findByJobIdAndUserIdInOrderByScoreDesc(eq(testJobId), anyCollection(), any(Pageable.class)))
                .thenAnswer(inv -> {
                    Collection<UUID> chunk = inv.getArgument(1);
                    assertThat(chunk.size()).isLessThanOrEqualTo(500);
                    if (chunk.contains(secondFromChunk1)) {
                        return new PageImpl<>(
                                List.of(new MatchScore(testJobId, secondFromChunk1, new BigDecimal("85.00"), false,
                                        "{\"met\":[],\"missing\":[]}", false, OffsetDateTime.now())),
                                inv.getArgument(2),
                                500L);
                    }
                    return new PageImpl<>(
                            List.of(new MatchScore(testJobId, topFromChunk2, new BigDecimal("95.00"), false,
                                    "{\"met\":[],\"missing\":[]}", false, OffsetDateTime.now())),
                            inv.getArgument(2),
                            150L);
                });
        when(skillClient.getBatchSummaries(anyList())).thenReturn(List.of(
                new CandidateSummaryDto(topFromChunk2, "Top Chunk 2", "Senior", null, "Java", 95, List.of()),
                new CandidateSummaryDto(secondFromChunk1, "Second Chunk 1", "Mid", null, "Java", 85, List.of())));

        UserPrincipal hr = UserPrincipal.of(UUID.randomUUID(), "hr@test.local", "HR", "ROLE_HR", testCompanyId);
        PageResult<MatchedCandidateCardResponse> page = service.searchMatchedCandidates(testJobId, 0, 2, null, hr);

        verify(scoreRepo, times(2)).findByJobIdAndUserIdInOrderByScoreDesc(eq(testJobId), anyCollection(), any(Pageable.class));
        assertThat(page.pagination().totalElements()).isEqualTo(650L);
        assertThat(page.items()).extracting(MatchedCandidateCardResponse::userId)
                .containsExactly(topFromChunk2, secondFromChunk1);
    }
}

