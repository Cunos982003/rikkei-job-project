package com.example.jobservice.company;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.common.PageResult;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyActionRepository;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.company.dto.CompanyListItemResponse;
import com.example.jobservice.company.service.CompanyService;
import com.example.jobservice.job.domain.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CompanyTotalJdTest {

    @Autowired
    private CompanyService companyService;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private JobRepository jobRepository;

    private Company createCompany(String name, String taxCode) {
        Company c = new Company();
        c.setName(name);
        c.setTaxCode(taxCode);
        c.setStatus(CompanyStatus.ACTIVE);
        return companyRepository.save(c);
    }

    private void createJob(UUID companyId, JobStatus status, String title) {
        Job job = new Job();
        job.setCompanyId(companyId);
        job.setTitle(title);
        job.setPosition("Developer");
        job.setLevel(JobLevel.JUNIOR);
        job.setType(JobType.FULLTIME);
        job.setQuantity(1);
        job.setWorkMode(WorkMode.ONSITE);
        job.setDeadline(LocalDate.now().plusDays(15));
        job.setStatus(status);
        jobRepository.save(job);
    }

    @Test
    @DisplayName("JOB-06b: getStaffCompanies đếm đúng totalJd (mọi trạng thái trừ DRAFT) theo công ty")
    void getStaffCompanies_countsNonDraftJobsAccurately() {
        String prefix = "TotalJdUnique" + UUID.randomUUID().toString().substring(0, 6);
        Company companyWithJds = createCompany(prefix + " Alpha",
                String.valueOf(7100000000L + Math.abs(UUID.randomUUID().hashCode() % 199999999)));
        Company companyDraftOnly = createCompany(prefix + " Beta",
                String.valueOf(7300000000L + Math.abs(UUID.randomUUID().hashCode() % 199999999)));

        // Alpha: 1 DRAFT (không tính) + 1 PENDING + 1 APPROVED + 1 CLOSED = 3
        createJob(companyWithJds.getId(), JobStatus.DRAFT, "Draft Job");
        createJob(companyWithJds.getId(), JobStatus.PENDING, "Pending Job");
        createJob(companyWithJds.getId(), JobStatus.APPROVED, "Approved Job");
        createJob(companyWithJds.getId(), JobStatus.CLOSED, "Closed Job");

        // Beta: chỉ có 2 DRAFT -> totalJd = 0
        createJob(companyDraftOnly.getId(), JobStatus.DRAFT, "Draft 1");
        createJob(companyDraftOnly.getId(), JobStatus.DRAFT, "Draft 2");

        PageResult<CompanyListItemResponse> page = companyService.getStaffCompanies(prefix, null, 0, 10);

        Map<UUID, Long> jdByCompany = page.items().stream()
                .collect(java.util.stream.Collectors.toMap(CompanyListItemResponse::id, CompanyListItemResponse::totalJd));
        assertThat(jdByCompany.get(companyWithJds.getId())).isEqualTo(3L);
        assertThat(jdByCompany.get(companyDraftOnly.getId())).isEqualTo(0L);
    }

    @Test
    @DisplayName("JOB-06b: getStaffCompanies dùng đúng 1 truy vấn nhóm countNonDraftJobsByCompanyIds (không N+1)")
    @SuppressWarnings("unchecked")
    void getStaffCompanies_usesSingleGroupedQueryWithoutNPlusOne() {
        CompanyRepository compRepo = mock(CompanyRepository.class);
        AuthClient authClient = mock(AuthClient.class);
        CompanyActionRepository actionRepo = mock(CompanyActionRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);

        Company c1 = new Company();
        c1.setId(UUID.randomUUID());
        c1.setName("Co 1");
        c1.setTaxCode("0101111111");
        Company c2 = new Company();
        c2.setId(UUID.randomUUID());
        c2.setName("Co 2");
        c2.setTaxCode("0102222222");

        when(compRepo.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(c1, c2)));
        when(authClient.countHrAccounts(anyCollection())).thenReturn(Map.of(c1.getId(), 2L, c2.getId(), 1L));
        when(jobRepo.countNonDraftJobsByCompanyIds(anyCollection()))
                .thenReturn(List.<Object[]>of(new Object[]{c1.getId(), 5L}));

        CompanyService svc = new CompanyService(compRepo, authClient, "uploads/logos", actionRepo, jobRepo);
        PageResult<CompanyListItemResponse> result = svc.getStaffCompanies(null, null, 0, 10);

        verify(jobRepo, times(1)).countNonDraftJobsByCompanyIds(anyCollection());
        assertThat(result.items()).hasSize(2);
        assertThat(result.items().get(0).totalJd()).isEqualTo(5L);
        assertThat(result.items().get(1).totalJd()).isEqualTo(0L);
    }
}

