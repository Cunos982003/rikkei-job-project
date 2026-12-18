package com.example.jobservice.job.controller;

import com.example.jobservice.company.domain.Company;
import com.example.jobservice.company.domain.CompanyRepository;
import com.example.jobservice.job.domain.*;
import com.example.jobservice.job.service.ComplaintExecutionService;
import com.example.jobservice.job.service.ComplaintExecutionService.EnrollmentContextDto;
import com.example.jobservice.job.service.ComplaintExecutionService.ExecuteComplaintActionRequest;
import com.example.jobservice.job.service.ComplaintExecutionService.ExecuteComplaintActionResponse;
import com.example.jobservice.security.UserPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalJobControllersAuthTest {

    private static final String VALID_TOKEN = "test-internal-service-token-xyz";

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void setAuthenticatedUser(String role) {
        UserPrincipal principal = UserPrincipal.of(
                UUID.randomUUID(),
                "user@test.local",
                "Test User",
                role,
                UUID.randomUUID());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, "jwt-token", principal.getAuthorities()));
    }

    @Test
    @DisplayName("JOB-01: InternalMentorJobController từ chối không token, token sai, chỉ có JWT; chấp nhận token đúng")
    void internalMentorJobController_requiresValidInternalServiceToken() throws Exception {
        JobRepository jobRepository = mock(JobRepository.class);
        JobSkillRepository jobSkillRepository = mock(JobSkillRepository.class);
        JobEnrolledCandidateRepository enrolledRepository = mock(JobEnrolledCandidateRepository.class);
        CompanyRepository companyRepository = mock(CompanyRepository.class);

        UUID mentorId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();

        Job job = new Job();
        job.setId(jobId);
        job.setCompanyId(companyId);
        job.setTitle("Private IOC Intern");
        job.setPosition("Backend Intern");
        job.setVisibility(JobVisibility.PRIVATE);
        job.setStatus(JobStatus.APPROVED);

        Company company = new Company();
        company.setId(companyId);
        company.setName("Rikkeisoft");

        when(jobRepository.findByAssignedMentorIdOrderByCreatedAtDesc(mentorId)).thenReturn(List.of());
        when(enrolledRepository.findByUserIdAndStatus(candidateId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of());
        when(jobRepository.findById(jobId)).thenReturn(Optional.of(job));
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(jobSkillRepository.findByJobId(jobId)).thenReturn(List.of());
        when(enrolledRepository.findByJobIdAndStatusOrderByEnrolledAtAsc(jobId, JobEnrolledCandidate.STATUS_ACTIVE))
                .thenReturn(List.of());

        InternalMentorJobController controller = new InternalMentorJobController(
                jobRepository, jobSkillRepository, enrolledRepository, companyRepository, VALID_TOKEN);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        // 1. Không có token -> 401
        mockMvc.perform(get("/api/v1/jobs/internal/mentor/{mentorId}/enrolled-candidates", mentorId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/jobs/internal/candidates/{userId}/jds", candidateId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/jobs/internal/{jobId}/skills-detail", jobId))
                .andExpect(status().isUnauthorized());

        // 2. Token sai -> 401
        mockMvc.perform(get("/api/v1/jobs/internal/{jobId}/skills-detail", jobId)
                        .header("X-Internal-Service-Token", "wrong-token"))
                .andExpect(status().isUnauthorized());

        // 3. Chỉ có JWT thường (CANDIDATE / HR / STAFF) mà không có internal token -> 401
        for (String role : List.of("CANDIDATE", "HR", "STAFF")) {
            setAuthenticatedUser(role);
            mockMvc.perform(get("/api/v1/jobs/internal/mentor/{mentorId}/enrolled-candidates", mentorId))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/v1/jobs/internal/candidates/{userId}/jds", candidateId))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/api/v1/jobs/internal/{jobId}/skills-detail", jobId))
                    .andExpect(status().isUnauthorized());
        }
        clearSecurityContext();

        // 4. Token đúng -> 200 trên cả 3 endpoint
        mockMvc.perform(get("/api/v1/jobs/internal/mentor/{mentorId}/enrolled-candidates", mentorId)
                        .header("X-Internal-Service-Token", VALID_TOKEN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/jobs/internal/candidates/{userId}/jds", candidateId)
                        .header("X-Internal-Service-Token", VALID_TOKEN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/jobs/internal/{jobId}/skills-detail", jobId)
                        .header("X-Internal-Service-Token", VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value(jobId.toString()));
    }

    @Test
    @DisplayName("JOB-01: InternalMentorJobController fail-closed khi token cấu hình rỗng")
    void internalMentorJobController_failClosedWhenConfiguredTokenIsBlank() {
        InternalMentorJobController controller = new InternalMentorJobController(
                mock(JobRepository.class),
                mock(JobSkillRepository.class),
                mock(JobEnrolledCandidateRepository.class),
                mock(CompanyRepository.class),
                "   ");
        setAuthenticatedUser("ADMIN");

        UUID id = UUID.randomUUID();
        assertThat(controller.getJobSkillsDetail(id, "").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getJobSkillsDetail(id, "   ").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getJobSkillsDetail(id, "any-token").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getMentorEnrolledCandidates(id, null, "").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getCandidateJds(id, null, "any-token").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("JOB-01: InternalComplaintExecutionController từ chối không token, token sai, chỉ có JWT; chấp nhận token đúng")
    void internalComplaintExecutionController_requiresValidInternalServiceToken() throws Exception {
        ComplaintExecutionService executionService = mock(ComplaintExecutionService.class);
        UUID jobId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID complaintId = UUID.randomUUID();

        when(executionService.getEnrollmentContext(jobId, candidateId)).thenReturn(
                new EnrollmentContextDto(
                        jobId, "Private IOC", UUID.randomUUID(), "Rikkeisoft",
                        "IOC-B1", "Đợt B1", UUID.randomUUID(), "Mentor", "mentor@test.local",
                        candidateId, "Candidate", "cand@test.local", true));
        when(executionService.executeComplaintAction(eq(jobId), any(ExecuteComplaintActionRequest.class)))
                .thenReturn(new ExecuteComplaintActionResponse(
                        complaintId, "SYNCED", List.of(), false, null, null, null));

        InternalComplaintExecutionController controller =
                new InternalComplaintExecutionController(executionService, VALID_TOKEN);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

        String actionPayload = """
                {"complaintId":"%s","actionType":"REMOVE_ONLY","violationType":"POLICY_VIOLATION","violatingUserId":"%s","actorId":"%s","reason":"Test"}
                """.formatted(complaintId, candidateId, UUID.randomUUID());

        // 1. Không có token -> 401
        mockMvc.perform(get("/api/v1/jobs/internal/{jobId}/enrollment-context/{candidateId}", jobId, candidateId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/jobs/internal/{jobId}/execute-complaint-action", jobId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionPayload))
                .andExpect(status().isUnauthorized());

        // 2. Token sai -> 401
        mockMvc.perform(post("/api/v1/jobs/internal/{jobId}/execute-complaint-action", jobId)
                        .header("X-Internal-Service-Token", "wrong-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionPayload))
                .andExpect(status().isUnauthorized());

        // 3. Chỉ có JWT thường (CANDIDATE / HR / STAFF) -> 401 và không gọi executionService
        for (String role : List.of("CANDIDATE", "HR", "STAFF")) {
            setAuthenticatedUser(role);
            mockMvc.perform(get("/api/v1/jobs/internal/{jobId}/enrollment-context/{candidateId}", jobId, candidateId))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(post("/api/v1/jobs/internal/{jobId}/execute-complaint-action", jobId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(actionPayload))
                    .andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(executionService);
        clearSecurityContext();

        // 4. Token đúng -> 200
        mockMvc.perform(get("/api/v1/jobs/internal/{jobId}/enrollment-context/{candidateId}", jobId, candidateId)
                        .header("X-Internal-Service-Token", VALID_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.jobId").value(jobId.toString()));
        mockMvc.perform(post("/api/v1/jobs/internal/{jobId}/execute-complaint-action", jobId)
                        .header("X-Internal-Service-Token", VALID_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.syncStatus").value("SYNCED"));
    }

    @Test
    @DisplayName("JOB-01: InternalComplaintExecutionController fail-closed khi token cấu hình rỗng và giữ nguyên PreAuthorize các endpoint công khai")
    void internalComplaintExecutionController_failClosedWhenBlankAndPublicEndpointsUnchanged() throws Exception {
        ComplaintExecutionService executionService = mock(ComplaintExecutionService.class);
        InternalComplaintExecutionController controller =
                new InternalComplaintExecutionController(executionService, "");
        setAuthenticatedUser("ADMIN");

        UUID jobId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        ExecuteComplaintActionRequest req = new ExecuteComplaintActionRequest(
                UUID.randomUUID(), "REMOVE_ONLY", "POLICY_VIOLATION", candidateId, null, UUID.randomUUID(), "Test");

        assertThat(controller.getEnrollmentContext(jobId, candidateId, "").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.getEnrollmentContext(jobId, candidateId, "any-token").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.executeComplaintAction(jobId, req, "").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(controller.executeComplaintAction(jobId, req, "any-token").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        verifyNoInteractions(executionService);

        // Xác nhận các endpoint công khai vẫn giữ nguyên @PreAuthorize
        Method getEnrolledInterns = InternalComplaintExecutionController.class
                .getMethod("getEnrolledInterns", UUID.class, UserPrincipal.class);
        assertThat(getEnrolledInterns.getAnnotation(PreAuthorize.class).value())
                .isEqualTo("hasAnyRole('HR', 'MENTOR', 'STAFF', 'ADMIN')");

        Method listRestrictions = InternalComplaintExecutionController.class.getMethod("listActiveRestrictions");
        assertThat(listRestrictions.getAnnotation(PreAuthorize.class).value())
                .isEqualTo("hasAnyRole('STAFF', 'ADMIN')");

        Method liftRestriction = InternalComplaintExecutionController.class
                .getMethod("liftRestriction", UUID.class, UserPrincipal.class);
        assertThat(liftRestriction.getAnnotation(PreAuthorize.class).value())
                .isEqualTo("hasAnyRole('STAFF', 'ADMIN')");
    }
}

