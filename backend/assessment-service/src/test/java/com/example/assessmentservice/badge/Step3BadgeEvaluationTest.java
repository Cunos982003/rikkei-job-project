package com.example.assessmentservice.badge;

import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.client.ProfileServiceClient.InternshipSummary;
import com.example.assessmentservice.entity.BadgeRule;
import com.example.assessmentservice.entity.ProfileBadge;
import com.example.assessmentservice.entity.ScoreWeight;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.repository.BadgeRuleRepository;
import com.example.assessmentservice.repository.ProfileBadgeRepository;
import com.example.assessmentservice.repository.ScoreWeightRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.service.CompositeScoreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_step3_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
@Transactional
class Step3BadgeEvaluationTest {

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
    CompositeScoreService compositeScoreService;

    @MockitoBean
    ProfileServiceClient profileServiceClient;

    @BeforeEach
    void setUpWeights() {
        when(profileServiceClient.tryGetInternshipSummary(any()))
                .thenReturn(Optional.of(new InternshipSummary(List.of(), false)));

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
    void javaExpertBadge_requiresTwoSourcesAnd85Score_autoGrantsRevokesAndReGrants() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        Skill java = skillRepo.saveAndFlush(Skill.builder()
                .code("JAVA")
                .name("Java Core")
                .group("Backend")
                .active(true)
                .build());

        BadgeRule javaExpertRule = badgeRuleRepo.saveAndFlush(BadgeRule.builder()
                .code("BR-JAVA-EXPERT")
                .name("Java Thành thạo")
                .icon("award")
                .description("Đạt điểm Java >= 85 từ ít nhất 2 nguồn xác thực")
                .skillId(java.getId())
                .minScore(BigDecimal.valueOf(85))
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"SKILL_THRESHOLD\",\"skillCodes\":[\"JAVA\",\"JAVA_CORE\"],\"minScore\":85,\"minSources\":2,\"needInternshipTask\":false}")
                .build());

        evidenceRepo.saveAndFlush(SkillEvidence.builder()
                .userId(userId)
                .skill(java)
                .source("LMS")
                .sourceRef("LMS-JAVA-1")
                .title("Java Fundamentals")
                .score((short) 92)
                .recordedAt(now.minusDays(5))
                .verified(true)
                .build());

        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();

        SkillEvidence examEvidence = evidenceRepo.saveAndFlush(SkillEvidence.builder()
                .userId(userId)
                .skill(java)
                .source("EXAM")
                .sourceRef("EXAM-JAVA-1")
                .title("Java Certification Exam")
                .score((short) 86)
                .recordedAt(now.minusDays(3))
                .verified(true)
                .build());

        compositeScoreService.recomputeComposite(userId);
        List<ProfileBadge> activeBadges = profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId);
        assertThat(activeBadges).hasSize(1);
        assertThat(activeBadges.get(0).getBadgeRuleId()).isEqualTo(javaExpertRule.getId());
        assertThat(activeBadges.get(0).getGrantedType()).isEqualTo("AUTO");

        examEvidence.setScore((short) 50);
        evidenceRepo.saveAndFlush(examEvidence);

        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();
        List<ProfileBadge> historyAfterRevoke = profileBadgeRepo.findByUserIdOrderByGrantedAtDesc(userId);
        assertThat(historyAfterRevoke).hasSize(1);
        assertThat(historyAfterRevoke.get(0).getRevokedAt()).isNotNull();
        assertThat(historyAfterRevoke.get(0).getRevokeReason()).isNotBlank();

        examEvidence.setScore((short) 90);
        evidenceRepo.saveAndFlush(examEvidence);

        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).hasSize(1);
        List<ProfileBadge> fullHistory = profileBadgeRepo.findByUserIdOrderByGrantedAtDesc(userId);
        assertThat(fullHistory).hasSize(2);
        assertThat(fullHistory.stream().filter(b -> b.getRevokedAt() == null).count()).isEqualTo(1);
        assertThat(fullHistory.stream().filter(b -> b.getRevokedAt() != null).count()).isEqualTo(1);
    }

    @Test
    void iocCompletionBadge_normalizesScoreScaleAndRevokesBelowThreshold() {
        UUID userId = UUID.randomUUID();

        badgeRuleRepo.saveAndFlush(BadgeRule.builder()
                .code("BR-IOC-COMPLETE")
                .name("Hoàn thành IOC")
                .icon("check-circle")
                .description("Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0")
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"IOC_COMPLETION\",\"minFinalScore\":7.0}")
                .build());

        when(profileServiceClient.tryGetInternshipSummary(userId))
                .thenReturn(Optional.of(new InternshipSummary(List.of(6.50), false)));
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();

        when(profileServiceClient.tryGetInternshipSummary(userId))
                .thenReturn(Optional.of(new InternshipSummary(List.of(7.80), false)));
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).hasSize(1);

        when(profileServiceClient.tryGetInternshipSummary(userId))
                .thenReturn(Optional.of(new InternshipSummary(List.of(6.90), false)));
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();

        when(profileServiceClient.tryGetInternshipSummary(userId))
                .thenReturn(Optional.of(new InternshipSummary(List.of(8.10), false)));
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).hasSize(1);
    }

    @Test
    void manualBadge_isNeverAutoRevokedWhenScoreDropsBelowThreshold() {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        Skill java = skillRepo.saveAndFlush(Skill.builder()
                .code("JAVA")
                .name("Java Core")
                .group("Backend")
                .active(true)
                .build());

        BadgeRule rule = badgeRuleRepo.saveAndFlush(BadgeRule.builder()
                .code("BR-JAVA-EXPERT")
                .name("Java Thành thạo")
                .skillId(java.getId())
                .minScore(BigDecimal.valueOf(85))
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"SKILL_THRESHOLD\",\"skillCodes\":[\"JAVA\"],\"minScore\":85,\"minSources\":2}")
                .build());

        profileBadgeRepo.saveAndFlush(ProfileBadge.builder()
                .userId(userId)
                .badgeRuleId(rule.getId())
                .grantedType("MANUAL")
                .grantedAt(now.minusDays(1))
                .grantReason("Admin đặc cách cấp")
                .grantAdminId(adminId)
                .build());

        evidenceRepo.saveAndFlush(SkillEvidence.builder()
                .userId(userId)
                .skill(java)
                .source("LMS")
                .sourceRef("LMS-LOW")
                .title("Java Basics")
                .score((short) 40)
                .recordedAt(now)
                .verified(true)
                .build());

        compositeScoreService.recomputeComposite(userId);

        List<ProfileBadge> active = profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId);
        assertThat(active).hasSize(1);
        assertThat(active.get(0).getGrantedType()).isEqualTo("MANUAL");
        assertThat(active.get(0).getRevokedAt()).isNull();
    }

    @Test
    void legacyRuleWithoutRuleJson_checksSkillIdMinScoreAndInternshipTask() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        Skill sql = skillRepo.saveAndFlush(Skill.builder()
                .code("SQL")
                .name("SQL")
                .group("Database")
                .active(true)
                .build());

        evidenceRepo.saveAndFlush(SkillEvidence.builder()
                .userId(userId)
                .skill(sql)
                .source("LMS")
                .sourceRef("LMS-SQL-1")
                .title("SQL Optimization Course")
                .score((short) 85)
                .recordedAt(now)
                .verified(true)
                .build());

        badgeRuleRepo.saveAndFlush(BadgeRule.builder()
                .code("BR-SQL-LEGACY")
                .name("SQL Thực chiến")
                .skillId(sql.getId())
                .minScore(BigDecimal.valueOf(80))
                .needInternshipTask(true)
                .ruleJson(null)
                .build());

        when(profileServiceClient.tryGetInternshipSummary(userId))
                .thenReturn(Optional.of(new InternshipSummary(List.of(), false)));
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();

        when(profileServiceClient.tryGetInternshipSummary(userId))
                .thenReturn(Optional.of(new InternshipSummary(List.of(6.0), true)));
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).hasSize(1);
    }

    @Test
    void manuallyRevokedBadge_isNotAutoReGranted() {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        BadgeRule rule = badgeRuleRepo.saveAndFlush(BadgeRule.builder()
                .code("BR-IOC-MANUAL-REVOKE")
                .name("Hoàn thành IOC")
                .icon("check-circle")
                .description("Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0")
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"IOC_COMPLETION\",\"minFinalScore\":7.0}")
                .build());

        when(profileServiceClient.tryGetInternshipSummary(userId))
                .thenReturn(Optional.of(new InternshipSummary(List.of(8.5), true)));
        compositeScoreService.recomputeComposite(userId);

        List<ProfileBadge> granted = profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId);
        assertThat(granted).hasSize(1);

        ProfileBadge badge = granted.get(0);
        badge.setRevokedAt(OffsetDateTime.now());
        badge.setRevokeAdminId(adminId);
        badge.setRevokeReason("Admin thu hồi thủ công do vi phạm");
        profileBadgeRepo.saveAndFlush(badge);

        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();
        assertThat(profileBadgeRepo.findByUserIdOrderByGrantedAtDesc(userId)).hasSize(1);
    }

    @Test
    void iocCompletionBadge_isNotRevokedWhenProfileServiceIsUnavailable() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();

        Skill java = skillRepo.saveAndFlush(Skill.builder()
                .code("JAVA")
                .name("Java Core")
                .group("Backend")
                .active(true)
                .build());

        BadgeRule iocRule = badgeRuleRepo.saveAndFlush(BadgeRule.builder()
                .code("BR-IOC-OUTAGE")
                .name("Hoàn thành IOC")
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"IOC_COMPLETION\",\"minFinalScore\":7.0}")
                .build());

        BadgeRule nonIocRule = badgeRuleRepo.saveAndFlush(BadgeRule.builder()
                .code("BR-JAVA-BASIC")
                .name("Java Cơ bản")
                .skillId(java.getId())
                .minScore(BigDecimal.valueOf(70))
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"SKILL_THRESHOLD\",\"skillCodes\":[\"JAVA\"],\"minScore\":70,\"minSources\":1,\"needInternshipTask\":false}")
                .build());

        evidenceRepo.saveAndFlush(SkillEvidence.builder()
                .userId(userId)
                .skill(java)
                .source("LMS")
                .sourceRef("LMS-JAVA-OUTAGE")
                .title("Java Course")
                .score((short) 80)
                .recordedAt(now)
                .verified(true)
                .build());

        when(profileServiceClient.tryGetInternshipSummary(userId))
                .thenReturn(Optional.of(new InternshipSummary(List.of(8.2), true)));
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).hasSize(2);

        // Simulate transient profile-service outage -> IOC badge must stay active
        when(profileServiceClient.tryGetInternshipSummary(userId))
                .thenReturn(Optional.empty());
        compositeScoreService.recomputeComposite(userId);
        List<ProfileBadge> activeDuringOutage = profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId);
        assertThat(activeDuringOutage).extracting(ProfileBadge::getBadgeRuleId)
                .containsExactlyInAnyOrder(iocRule.getId(), nonIocRule.getId());
    }
}
