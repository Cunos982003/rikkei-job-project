package com.example.profileservice.controller;

import com.example.profileservice.client.AssessmentServiceClient;
import com.example.profileservice.client.AssessmentServiceClient.SkillScoreSummaryItem;
import com.example.profileservice.client.AssessmentServiceClient.UserAssessmentSummary;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.skill.api.InternalSkillScoreController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class InternalSkillScoreApiTest {

    @Mock
    private CandidateProfileRepository profileRepo;

    @Mock
    private AssessmentServiceClient assessmentServiceClient;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new InternalSkillScoreController(profileRepo, assessmentServiceClient)).build();
    }

    @Test
    @DisplayName("200 trả về danh sách public candidate user IDs")
    void getPublicUserIds_success() throws Exception {
        UUID uid1 = UUID.randomUUID();
        UUID uid2 = UUID.randomUUID();
        when(profileRepo.findUserIdsByVisibility(com.example.profileservice.common.domain.Visibility.PUBLIC))
                .thenReturn(List.of(uid1, uid2));

        mockMvc.perform(get("/api/v1/profiles/internal/public-user-ids")
                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0]").value(uid1.toString()))
                .andExpect(jsonPath("$.data[1]").value(uid2.toString()));
    }

    @Test
    @DisplayName("200 trả về batch summary ứng viên không bị N+1")
    void getBatchCandidateSummaries_success() throws Exception {
        UUID uid = UUID.randomUUID();
        com.example.profileservice.entity.CandidateProfile profile = com.example.profileservice.entity.CandidateProfile.builder()
                .userId(uid)
                .fullName("Nguyễn Văn A")
                .headline("Java Engineer")
                .program("Lập trình Java")
                .avatarUrl("https://example.com/avatar.png")
                .build();

        UUID skillId = UUID.randomUUID();
        UserAssessmentSummary summary = new UserAssessmentSummary(
                uid,
                85,
                "Nâng cao",
                List.of(new SkillScoreSummaryItem(skillId, "JAVA_CORE", "Java Core", (short) 85, (short) 90, "Nâng cao"))
        );

        when(profileRepo.findAllById(List.of(uid))).thenReturn(List.of(profile));
        when(assessmentServiceClient.getBatchUserAssessments(List.of(uid))).thenReturn(Map.of(uid, summary));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/profiles/internal/batch-summary")
                .contentType(MediaType.APPLICATION_JSON)
                .content("[\"" + uid + "\"]")
                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].userId").value(uid.toString()))
                .andExpect(jsonPath("$.data[0].fullName").value("Nguyễn Văn A"))
                .andExpect(jsonPath("$.data[0].overallScore").value(85))
                .andExpect(jsonPath("$.data[0].skills", hasSize(1)))
                .andExpect(jsonPath("$.data[0].skills[0].name").value("Java Core"))
                .andExpect(jsonPath("$.data[0].skills[0].score").value(85));
    }
}
