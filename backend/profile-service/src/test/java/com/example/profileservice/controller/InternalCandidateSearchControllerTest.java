package com.example.profileservice.controller;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.AssessmentServiceClient.BatchAssessmentResult;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.skill.api.InternalCandidateSearchController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class InternalCandidateSearchControllerTest {

    @Mock
    private CandidateProfileRepository profileRepo;

    @Mock
    private AssessmentServiceClient assessmentServiceClient;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                new InternalCandidateSearchController(profileRepo, assessmentServiceClient)).build();
    }

    @Test
    void searchWithSkillFilterReturns503WhenAssessmentServiceDegraded() throws Exception {
        UUID uid = UUID.randomUUID();
        when(profileRepo.findByVisibilityOrderByCreatedAtDesc(Visibility.PUBLIC))
                .thenReturn(List.of(CandidateProfile.builder().userId(uid).fullName("An").build()));
        when(assessmentServiceClient.getBatchUserAssessmentsWithStatus(anyCollection()))
                .thenReturn(new BatchAssessmentResult(Map.of(), true));

        mockMvc.perform(get("/api/v1/profiles/internal/public-candidates")
                        .param("skillCodes", "JAVA_CORE")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void searchWithoutSkillFilterMarksAssessmentsDegradedWhenAssessmentServiceFails() throws Exception {
        UUID uid = UUID.randomUUID();
        when(profileRepo.findByVisibilityOrderByCreatedAtDesc(Visibility.PUBLIC))
                .thenReturn(List.of(CandidateProfile.builder().userId(uid).fullName("An").build()));
        when(assessmentServiceClient.getBatchUserAssessmentsWithStatus(anyCollection()))
                .thenReturn(new BatchAssessmentResult(Map.of(), true));

        mockMvc.perform(get("/api/v1/profiles/internal/public-candidates")
                        .header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assessmentsDegraded").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(1));
    }
}
