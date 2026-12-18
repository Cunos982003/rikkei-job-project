package com.example.jobservice.job;

import com.example.jobservice.auth.client.AuthClient;
import com.example.jobservice.common.exception.BadRequestException;
import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.company.domain.CompanyStatus;
import com.example.jobservice.job.catalog.SkillCatalogClient;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.dto.CreateJobRequest;
import com.example.jobservice.job.dto.JobResponse;
import com.example.jobservice.job.service.JobService;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MentorAssignmentRoleValidationTest {

    @Mock private JobRepository jobRepository;
    @Mock private JobSkillRepository jobSkillRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private SkillCatalogClient skillCatalogClient;
    @Mock private AuthClient authClient;

    private JobService jobService;
    private UUID companyId;
    private UserPrincipal hr;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T00:00:00Z"), ZoneOffset.UTC);
        jobService = new JobService(jobRepository, jobSkillRepository, companyRepository, skillCatalogClient, authClient, clock);
        companyId = UUID.randomUUID();
        hr = UserPrincipal.of(UUID.randomUUID(), "hr@test.local", "HR", "ROLE_HR", companyId);

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");
        company.setStatus(CompanyStatus.ACTIVE);
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
    }

    private CreateJobRequest privateJobRequest(UUID mentorId, String emailHint, String nameHint) {
        return new CreateJobRequest(
                "Private IOC Java", "Intern", JobLevel.INTERN, JobType.INTERNSHIP, 2,
                "Hà Nội", null, WorkMode.HYBRID, null, null, null, null, null,
                LocalDate.of(2027, 2, 1), "IOC-2026-B1", 12,
                JobVisibility.PRIVATE, mentorId, emailHint, nameHint, "IOC-2026-B1", "Đợt B1",
                null, List.of(), List.of(), false);
    }

    @Test
    @DisplayName("JOB-06c: Gán user không có role MENTOR vào Private JD -> ném BadRequestException")
    void createPrivateJob_nonMentorRole_throwsBadRequest() {
        UUID candidateId = UUID.randomUUID();
        when(authClient.getUserById(candidateId)).thenReturn(
                new AuthClient.AuthUserSummary(candidateId, "cand@test.local", "Not A Mentor", "CANDIDATE"));

        assertThatThrownBy(() -> jobService.createJob(hr, privateJobRequest(candidateId, null, null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("MENTOR");
    }

    @Test
    @DisplayName("JOB-06c: Gán user có role ROLE_MENTOR hoặc MENTOR -> thành công")
    void createPrivateJob_validMentorRole_succeeds() {
        UUID mentorId = UUID.randomUUID();
        when(authClient.getUserById(mentorId)).thenReturn(
                new AuthClient.AuthUserSummary(mentorId, "mentor@test.local", "Mentor Name", "ROLE_MENTOR"));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> {
            Job j = inv.getArgument(0);
            if (j.getId() == null) j.setId(UUID.randomUUID());
            return j;
        });

        JobResponse res = jobService.createJob(hr, privateJobRequest(mentorId, null, null));
        assertThat(res.assignedMentorId()).isEqualTo(mentorId);
        assertThat(res.assignedMentorEmail()).isEqualTo("mentor@test.local");
    }

    @Test
    @DisplayName("JOB-06c: Khi authClient.getUserById trả null (auth-service lỗi) -> giữ hành vi cũ, không chặn")
    void createPrivateJob_authServiceReturnsNull_keepsFallbackBehavior() {
        UUID mentorId = UUID.randomUUID();
        when(authClient.getUserById(mentorId)).thenReturn(null);
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> {
            Job j = inv.getArgument(0);
            if (j.getId() == null) j.setId(UUID.randomUUID());
            return j;
        });

        JobResponse res = jobService.createJob(hr, privateJobRequest(mentorId, "hint@test.local", "Hint Name"));
        assertThat(res.assignedMentorId()).isEqualTo(mentorId);
        assertThat(res.assignedMentorEmail()).isEqualTo("hint@test.local");
        assertThat(res.assignedMentorName()).isEqualTo("Hint Name");
    }
}

