package com.example.assessmentservice.dg03;

import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.client.ProfileServiceClient.InternshipSummary;
import com.example.assessmentservice.entity.BadgeRule;
import com.example.assessmentservice.entity.ChangeLog;
import com.example.assessmentservice.entity.ScoreAdjustment;
import com.example.assessmentservice.entity.ScoreWeight;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillMapping;
import com.example.assessmentservice.repository.BadgeRuleRepository;
import com.example.assessmentservice.repository.ChangeLogRepository;
import com.example.assessmentservice.repository.ProfileBadgeRepository;
import com.example.assessmentservice.repository.ScoreAdjustmentRepository;
import com.example.assessmentservice.repository.ScoreWeightRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.service.AdminScoreWeightService;
import com.example.assessmentservice.service.SkillRecomputeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_step6_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.internal.service-token=test-internal-token"
})
@Transactional
class Dg03AcceptanceVerificationTest {

    private static final String INTERNAL_TOKEN = "test-internal-token";

    @Autowired
    WebApplicationContext wac;

    MockMvc mockMvc;

    @Autowired
    SkillRepository skillRepo;

    @Autowired
    SkillMappingRepository mappingRepo;

    @Autowired
    SkillEvidenceRepository evidenceRepo;

    @Autowired
    ScoreWeightRepository scoreWeightRepo;

    @Autowired
    BadgeRuleRepository badgeRuleRepo;

    @Autowired
    ProfileBadgeRepository profileBadgeRepo;

    @Autowired
    ScoreAdjustmentRepository adjustmentRepo;

    @Autowired
    ChangeLogRepository changeLogRepo;

    @Autowired
    SkillRecomputeService skillRecomputeService;

    @Autowired
    AdminScoreWeightService adminScoreWeightService;

    @MockitoBean
    ProfileServiceClient profileServiceClient;

    @BeforeEach
    void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac)
                .apply(springSecurity())
                .build();
        when(profileServiceClient.tryGetInternshipSummary(any()))
                .thenReturn(java.util.Optional.of(new InternshipSummary(List.of(), false)));

        scoreWeightRepo.deleteAll();
        scoreWeightRepo.flush();
        OffsetDateTime now = OffsetDateTime.now();
        scoreWeightRepo.saveAll(List.of(
                ScoreWeight.builder().source("LMS").weight(BigDecimal.valueOf(40)).updatedAt(now).build(),
                ScoreWeight.builder().source("EXAM").weight(BigDecimal.valueOf(35)).updatedAt(now).build(),
                ScoreWeight.builder().source("INTERNSHIP").weight(BigDecimal.valueOf(15)).updatedAt(now).build(),
                ScoreWeight.builder().source("MENTOR").weight(BigDecimal.valueOf(10)).updatedAt(now).build()
        ));
        scoreWeightRepo.flush();
    }

    @Test
    void dg03_allFourAcceptanceCriteria_matchHandCalculationWeightChangeBadgesAndManualAdjustment() throws Exception {
        UUID candidateId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        when(profileServiceClient.canViewProfile(any(), eq(candidateId), any())).thenReturn(true);

        Skill java = skillRepo.saveAndFlush(Skill.builder()
                .code("JAVA")
                .name("Java Core")
                .group("Backend")
                .active(true)
                .build());

        badgeRuleRepo.saveAndFlush(BadgeRule.builder()
                .code("BR-JAVA-EXPERT")
                .name("Java Thành thạo")
                .icon("☕")
                .description("Đạt điểm Java >= 85 từ >= 2 nguồn xác thực")
                .skillId(java.getId())
                .minScore(BigDecimal.valueOf(85))
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"SKILL_THRESHOLD\",\"skillCodes\":[\"JAVA\",\"JAVA_CORE\"],\"minScore\":85,\"minSources\":2}")
                .build());

        mappingRepo.saveAllAndFlush(List.of(
                SkillMapping.builder().source("LMS").sourceCode("JAVA01").skill(java).weight(new BigDecimal("0.70")).build(),
                SkillMapping.builder().source("LMS").sourceCode("JAVA02").skill(java).weight(new BigDecimal("0.60")).build(),
                SkillMapping.builder().source("EXAM").sourceCode("EXAM-JAVA-01").skill(java).weight(new BigDecimal("1.00")).build(),
                SkillMapping.builder().source("PM").sourceCode("PM-JAVA-01").skill(java).weight(new BigDecimal("1.00")).build()
        ));

        evidenceRepo.saveAllAndFlush(List.of(
                SkillEvidence.builder().userId(candidateId).skill(java).source("LMS").sourceRef("JAVA01")
                        .title("Java 01").score((short) 80).recordedAt(now.minusDays(10)).verified(true).build(),
                SkillEvidence.builder().userId(candidateId).skill(java).source("LMS").sourceRef("JAVA02")
                        .title("Java 02").score((short) 60).recordedAt(now.minusDays(400)).verified(true).build(),
                SkillEvidence.builder().userId(candidateId).skill(java).source("EXAM").sourceRef("EXAM-JAVA-01")
                        .title("Exam Java").score((short) 92).recordedAt(now.minusDays(5)).verified(true).build(),
                SkillEvidence.builder().userId(candidateId).skill(java).source("PM").sourceRef("PM-JAVA-01")
                        .title("PM Sprint Java").score((short) 88).recordedAt(now.minusDays(3)).verified(true).build()
        ));

        skillRecomputeService.recomputeSkills(candidateId, List.of());

        mockMvc.perform(get("/api/v1/profiles/{userId}/competency", candidateId)
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", candidateId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallScore").value(83))
                .andExpect(jsonPath("$.data.level").value("Vững"))
                .andExpect(jsonPath("$.data.skills[0].verifiedScore").value(83))
                .andExpect(jsonPath("$.data.skills[0].contributions", hasSize(3)))
                .andExpect(jsonPath("$.data.badges[0].code").value("BR-JAVA-EXPERT"))
                .andExpect(jsonPath("$.data.badges[0].granted").value(false));

        adminScoreWeightService.updateWeights(
                List.of(
                        new AdminScoreWeightService.WeightUpdateRequest("LMS", BigDecimal.valueOf(10)),
                        new AdminScoreWeightService.WeightUpdateRequest("EXAM", BigDecimal.valueOf(60)),
                        new AdminScoreWeightService.WeightUpdateRequest("INTERNSHIP", BigDecimal.valueOf(20)),
                        new AdminScoreWeightService.WeightUpdateRequest("MENTOR", BigDecimal.valueOf(10))
                ),
                adminId
        );
        // ASSESS-02 defers bulk recompute to afterCommit async worker; trigger explicitly inside uncommitted @Transactional test
        skillRecomputeService.recomputeComposite(candidateId);

        mockMvc.perform(get("/api/v1/profiles/{userId}/competency", candidateId)
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", candidateId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallScore").value(89))
                .andExpect(jsonPath("$.data.skills[0].verifiedScore").value(89))
                .andExpect(jsonPath("$.data.badges[0].code").value("BR-JAVA-EXPERT"))
                .andExpect(jsonPath("$.data.badges[0].granted").value(true));

        mockMvc.perform(put("/api/v1/admin/users/{id}/skills/{skillId}/score", candidateId, java.getId())
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", adminId.toString())
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":75,\"reason\":\"\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/admin/users/{id}/skills/{skillId}/score", candidateId, java.getId())
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", adminId.toString())
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":75,\"reason\":\"Hạ điểm do phúc khảo code review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.oldScore").value(89))
                .andExpect(jsonPath("$.data.newScore").value(75))
                .andExpect(jsonPath("$.data.currentOverallScore").value(75));

        List<ScoreAdjustment> adjustments = adjustmentRepo.findByUserIdOrderByCreatedAtDesc(candidateId);
        assertThat(adjustments).hasSize(1);
        assertThat(adjustments.get(0).getReason()).isEqualTo("Hạ điểm do phúc khảo code review");

        List<ChangeLog> logs = changeLogRepo.findByEntityAndEntityId(
                "SCORE_ADJUSTMENT", adjustments.get(0).getId(), Pageable.unpaged()).getContent();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getOldValue()).isEqualTo("89");
        assertThat(logs.get(0).getNewValue()).isEqualTo("75");

        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(candidateId)).isEmpty();
        mockMvc.perform(get("/api/v1/profiles/{userId}/badges", candidateId)
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", candidateId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").value("BR-JAVA-EXPERT"))
                .andExpect(jsonPath("$.data[0].granted").value(false))
                .andExpect(jsonPath("$.data[0].revokedAt").isNotEmpty());
    }
}
