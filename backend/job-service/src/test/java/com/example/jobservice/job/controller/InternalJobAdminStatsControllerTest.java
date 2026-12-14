package com.example.jobservice.job.controller;

import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.domain.JobRepository;
import com.example.jobservice.job.domain.JobStatus;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalJobAdminStatsControllerTest {

    private static final String TOKEN = "internal-test-token";

    @Test
    void rejectsUnauthorizedCallsAndReturnsCountsWhenAuthenticated() throws Exception {
        CompanyRepository companyRepo = mock(CompanyRepository.class);
        JobRepository jobRepo = mock(JobRepository.class);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
                new InternalJobAdminStatsController(companyRepo, jobRepo, TOKEN))
                .build();

        mockMvc.perform(get("/api/v1/jobs/internal/admin-stats"))
                .andExpect(status().isUnauthorized());

        when(companyRepo.countCompaniesGroupByStatus()).thenReturn(List.of(
                new Object[] { CompanyStatus.ACTIVE, 8L },
                new Object[] { CompanyStatus.LOCKED, 2L }));
        when(jobRepo.countJobsGroupByStatus()).thenReturn(List.of(
                new Object[] { JobStatus.PENDING, 3L },
                new Object[] { JobStatus.APPROVED, 12L },
                new Object[] { JobStatus.CLOSED, 5L }));
        when(jobRepo.countStalePendingJobs(any())).thenReturn(2L);

        mockMvc.perform(get("/api/v1/jobs/internal/admin-stats")
                        .param("stalePendingHours", "48")
                        .header("X-Internal-Service-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.companiesTotal").value(10))
                .andExpect(jsonPath("$.data.companiesActive").value(8))
                .andExpect(jsonPath("$.data.companiesLocked").value(2))
                .andExpect(jsonPath("$.data.jobsTotal").value(20))
                .andExpect(jsonPath("$.data.jobsPending").value(3))
                .andExpect(jsonPath("$.data.jobsApproved").value(12))
                .andExpect(jsonPath("$.data.jobsClosed").value(5))
                .andExpect(jsonPath("$.data.stalePendingJobs").value(2));
    }
}

