package com.example.profileservice.controller;

import com.example.profileservice.entity.Skill;
import com.example.profileservice.entity.SkillScore;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.SkillRepository;
import com.example.profileservice.repository.SkillScoreRepository;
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

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class InternalSkillScoreApiTest {

    @Mock
    private SkillScoreRepository scoreRepo;

    @Mock
    private SkillRepository skillRepo;

    @Mock
    private CandidateProfileRepository profileRepo;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new InternalSkillScoreController(scoreRepo, skillRepo, profileRepo)).build();
    }

    @Test
    @DisplayName("401 khi không có token")
    void getSkillScores_unauthorized_whenNoToken() throws Exception {
        UUID userId = UUID.randomUUID();
        mockMvc.perform(get("/api/v1/profiles/internal/{userId}/skill-scores", userId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.statusCode").value(401));
    }

    @Test
    @DisplayName("200 trả về danh sách điểm đúng các trường khi có token")
    void getSkillScores_success_withToken() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();

        Skill skill = Skill.builder()
                .id(skillId)
                .code("JAVA_CORE")
                .name("Java Core")
                .group("Programming")
                .build();

        SkillScore score = SkillScore.builder()
                .userId(userId)
                .skillId(skillId)
                .verifiedScore((short) 85)
                .selfScore((short) 90)
                .level("Vững")
                .updatedAt(OffsetDateTime.now())
                .build();

        when(scoreRepo.findByUserId(userId)).thenReturn(List.of(score));
        when(skillRepo.findById(skillId)).thenReturn(Optional.of(skill));

        mockMvc.perform(get("/api/v1/profiles/internal/{userId}/skill-scores", userId)
                .header("Authorization", "Bearer valid-token")
                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].skillId").value(skillId.toString()))
                .andExpect(jsonPath("$.data[0].skillCode").value("JAVA_CORE"))
                .andExpect(jsonPath("$.data[0].skillName").value("Java Core"))
                .andExpect(jsonPath("$.data[0].verifiedScore").value(85))
                .andExpect(jsonPath("$.data[0].selfScore").value(90));
    }

    @Test
    @DisplayName("200 trả về mảng rỗng khi userId không có điểm nào")
    void getSkillScores_emptyList_whenNoScores() throws Exception {
        UUID userId = UUID.randomUUID();
        when(scoreRepo.findByUserId(userId)).thenReturn(Collections.emptyList());

        mockMvc.perform(get("/api/v1/profiles/internal/{userId}/skill-scores", userId)
                .header("Authorization", "Bearer valid-token")
                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.statusCode").value(200))
                .andExpect(jsonPath("$.data", hasSize(0)));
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
        Skill skill = Skill.builder()
                .id(skillId)
                .code("JAVA_CORE")
                .name("Java Core")
                .group("Programming")
                .active(true)
                .build();
        SkillScore score = SkillScore.builder()
                .userId(uid)
                .skillId(skillId)
                .verifiedScore((short) 85)
                .selfScore((short) 90)
                .level("Nâng cao")
                .updatedAt(OffsetDateTime.now())
                .build();

        when(profileRepo.findAllById(List.of(uid))).thenReturn(List.of(profile));
        when(scoreRepo.findByUserIdIn(List.of(uid))).thenReturn(List.of(score));
        when(skillRepo.findAll()).thenReturn(List.of(skill));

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
