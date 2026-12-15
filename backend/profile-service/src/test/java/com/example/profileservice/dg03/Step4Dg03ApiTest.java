package com.example.profileservice.dg03;

import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.entity.BadgeRule;
import com.example.profileservice.entity.CandidateProfile;
import com.example.profileservice.entity.ChangeLog;
import com.example.profileservice.entity.ProfileBadge;
import com.example.profileservice.entity.ScoreAdjustment;
import com.example.profileservice.entity.ScoreWeight;
import com.example.profileservice.entity.Skill;
import com.example.profileservice.entity.SkillEvidence;
import com.example.profileservice.repository.BadgeRuleRepository;
import com.example.profileservice.repository.CandidateProfileRepository;
import com.example.profileservice.repository.ChangeLogRepository;
import com.example.profileservice.repository.ProfileBadgeRepository;
import com.example.profileservice.repository.ScoreAdjustmentRepository;
import com.example.profileservice.repository.ScoreWeightRepository;
import com.example.profileservice.repository.SkillEvidenceRepository;
import com.example.profileservice.repository.SkillRepository;
import com.example.profileservice.service.CompositeScoreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_step4_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=never",
        "app.auth.base-url=http://localhost:8081",
        "app.jwt.secret=404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970",
        "app.jwt.expiration-seconds=28800",
        "app.public-base-url=http://localhost:5173",
        "app.upload.dir=build/test-uploads",
        "app.mail.from=noreply@rikkeijobs.test",
        "app.lms.base-url=http://localhost:9000",
        "app.lms.service-key=test-key",
        "app.lms.verify-endpoint=/lms/sso/verify",
        "app.lms.timeout-seconds=5",
        "app.lms.max-retries=1",
        "app.minio.endpoint=http://localhost:9000",
        "app.minio.access-key=minioadmin",
        "app.minio.secret-key=minioadmin",
        "app.minio.secure=false",
        "app.minio.region=us-east-1",
        "app.minio.bucket=portfolio",
        "app.minio.verify-bucket-on-startup=false",
        "app.sync.nightly-enabled=false",
        "app.internal.service-token=test-internal-token"
})
@Transactional
class Step4Dg03ApiTest {

    private static final String INTERNAL_TOKEN = "test-internal-token";

    @Autowired
    WebApplicationContext wac;

    MockMvc mockMvc;

    @Autowired
    SkillRepository skillRepo;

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
    CandidateProfileRepository profileRepo;

    @Autowired
    CompositeScoreService compositeScoreService;

    @BeforeEach
    void seedWeights() {
        mockMvc = MockMvcBuilders.webAppContextSetup(wac)
                .apply(springSecurity())
                .build();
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
    void adjustSkillScore_requiresAdminAndValidReasonAndRange() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        Skill java = skillRepo.saveAndFlush(Skill.builder()
                .code("JAVA")
                .name("Java Core")
                .group("Backend")
                .active(true)
                .build());

        // No auth -> 401
        mockMvc.perform(put("/api/v1/admin/users/{id}/skills/{skillId}/score", userId, java.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":80,\"reason\":\"Valid reason\"}"))
                .andExpect(status().isUnauthorized());

        // Non-ADMIN (CANDIDATE) -> 403
        mockMvc.perform(put("/api/v1/admin/users/{id}/skills/{skillId}/score", userId, java.getId())
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-User-Role", "CANDIDATE")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":80,\"reason\":\"Valid reason\"}"))
                .andExpect(status().isForbidden());

        // STAFF -> 403 (admin only)
        mockMvc.perform(put("/api/v1/admin/users/{id}/skills/{skillId}/score", userId, java.getId())
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-User-Role", "STAFF")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":80,\"reason\":\"Valid reason\"}"))
                .andExpect(status().isForbidden());

        // ADMIN with blank reason -> 400
        mockMvc.perform(put("/api/v1/admin/users/{id}/skills/{skillId}/score", userId, java.getId())
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", adminId.toString())
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":80,\"reason\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        // ADMIN with score > 100 -> 400
        mockMvc.perform(put("/api/v1/admin/users/{id}/skills/{skillId}/score", userId, java.getId())
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", adminId.toString())
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":105,\"reason\":\"Out of bounds\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adjustAndRemoveSkillScore_preservesStickyOverrideUpdatesBadgesAndWritesAuditLogs() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        profileRepo.saveAndFlush(CandidateProfile.builder()
                .userId(userId)
                .fullName("Candidate DG03")
                .visibility(Visibility.PUBLIC)
                .build());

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
                .description("Đạt điểm Java >= 85 từ ít nhất 2 nguồn xác thực")
                .skillId(java.getId())
                .minScore(BigDecimal.valueOf(85))
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"SKILL_THRESHOLD\",\"skillCodes\":[\"JAVA\",\"JAVA_CORE\"],\"minScore\":85,\"minSources\":2}")
                .build());

        evidenceRepo.saveAllAndFlush(List.of(
                SkillEvidence.builder()
                        .userId(userId).skill(java).source("LMS").sourceRef("LMS-1")
                        .title("Java Core").score((short) 90).recordedAt(now.minusDays(5)).verified(true).build(),
                SkillEvidence.builder()
                        .userId(userId).skill(java).source("EXAM").sourceRef("EXAM-1")
                        .title("Java Exam").score((short) 86).recordedAt(now.minusDays(2)).verified(true).build()
        ));

        // Initial score = (90*40 + 86*35)/75 = 88 -> BR-JAVA-EXPERT granted
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).hasSize(1);

        // Admin lowers manual score to 70 -> composite becomes 70, badge auto-revoked, change_logs recorded
        mockMvc.perform(put("/api/v1/admin/users/{id}/skills/{skillId}/score", userId, java.getId())
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", adminId.toString())
                        .header("X-User-Role", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":70,\"reason\":\"Phúc khảo phát hiện lỗi chấm tự động\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.oldScore").value(88))
                .andExpect(jsonPath("$.data.newScore").value(70))
                .andExpect(jsonPath("$.data.reason").value("Phúc khảo phát hiện lỗi chấm tự động"))
                .andExpect(jsonPath("$.data.active").value(true))
                .andExpect(jsonPath("$.data.currentOverallScore").value(70));

        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();
        List<ScoreAdjustment> adjustments = adjustmentRepo.findByUserIdAndRemovedAtIsNull(userId);
        assertThat(adjustments).hasSize(1);

        List<ChangeLog> logs = changeLogRepo.findByEntityAndEntityId(
                "SCORE_ADJUSTMENT", adjustments.get(0).getId(), Pageable.unpaged()).getContent();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getOldValue()).isEqualTo("88");
        assertThat(logs.get(0).getNewValue()).isEqualTo("70");
        assertThat(logs.get(0).getReason()).isEqualTo("Phúc khảo phát hiện lỗi chấm tự động");

        // Recomputing preserves sticky manual adjustment
        compositeScoreService.recomputeComposite(userId);

        // Verify GET /profiles/{userId}/competency reflects adjusted score, contributions, and revoked badge
        mockMvc.perform(get("/api/v1/profiles/{userId}/competency", userId)
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", userId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallScore").value(70))
                .andExpect(jsonPath("$.data.badges[0].code").value("BR-JAVA-EXPERT"))
                .andExpect(jsonPath("$.data.badges[0].granted").value(false))
                .andExpect(jsonPath("$.data.badges[0].revokedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.skills[0].skillCode").value("JAVA"))
                .andExpect(jsonPath("$.data.skills[0].verifiedScore").value(70))
                .andExpect(jsonPath("$.data.skills[0].manuallyAdjusted").value(true))
                .andExpect(jsonPath("$.data.skills[0].adjustmentReason").value("Phúc khảo phát hiện lỗi chấm tự động"))
                .andExpect(jsonPath("$.data.skills[0].contributions", hasSize(2)));

        // Admin removes manual adjustment -> score reverts to 88, BR-JAVA-EXPERT re-granted!
        mockMvc.perform(delete("/api/v1/admin/users/{id}/skills/{skillId}/score", userId, java.getId())
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", adminId.toString())
                        .header("X-User-Role", "ADMIN")
                        .param("reason", "Gỡ chỉnh tay để dùng lại điểm nguồn"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false))
                .andExpect(jsonPath("$.data.removedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.currentOverallScore").value(88));

        List<ProfileBadge> activeAfterRestore = profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId);
        assertThat(activeAfterRestore).hasSize(1);

        mockMvc.perform(get("/api/v1/profiles/{userId}/badges", userId)
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-User-Role", "RECRUITER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").value("BR-JAVA-EXPERT"))
                .andExpect(jsonPath("$.data[0].granted").value(true))
                .andExpect(jsonPath("$.data[0].grantedType").value("AUTO"));
    }

    @Test
    void badgesAndCompetency_respectVisibilityPrivacy() throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID otherCandidateId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();

        CandidateProfile profile = profileRepo.saveAndFlush(CandidateProfile.builder()
                .userId(ownerId)
                .fullName("Private Candidate")
                .visibility(Visibility.PRIVATE)
                .build());

        // Non-owner viewing private profile -> 404
        mockMvc.perform(get("/api/v1/profiles/{userId}/badges", ownerId)
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", otherCandidateId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/profiles/{userId}/competency", ownerId)
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", otherCandidateId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isNotFound());

        // Owner viewing /me/badges & /me/competency -> 200
        mockMvc.perform(get("/api/v1/profiles/me/badges")
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", ownerId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mockMvc.perform(get("/api/v1/profiles/me/competency")
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", ownerId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.overallScore").value(0));

        // STAFF can view private profile -> 200
        mockMvc.perform(get("/api/v1/profiles/{userId}/competency", ownerId)
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", staffId.toString())
                        .header("X-User-Role", "STAFF"))
                .andExpect(status().isOk());

        // After changing visibility to PUBLIC, other user can view -> 200
        profile.setVisibility(Visibility.PUBLIC);
        profileRepo.saveAndFlush(profile);

        mockMvc.perform(get("/api/v1/profiles/{userId}/badges", ownerId)
                        .header("X-Internal-Service-Token", INTERNAL_TOKEN)
                        .header("X-User-Id", otherCandidateId.toString())
                        .header("X-User-Role", "CANDIDATE"))
                .andExpect(status().isOk());
    }
}
