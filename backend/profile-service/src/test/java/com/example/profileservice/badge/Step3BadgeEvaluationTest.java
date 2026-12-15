package com.example.profileservice.badge;

import com.example.profileservice.entity.BadgeRule;
import com.example.profileservice.entity.ProfileBadge;
import com.example.profileservice.entity.ScoreWeight;
import com.example.profileservice.entity.Skill;
import com.example.profileservice.entity.SkillEvidence;
import com.example.profileservice.repository.BadgeRuleRepository;
import com.example.profileservice.repository.ProfileBadgeRepository;
import com.example.profileservice.repository.ScoreWeightRepository;
import com.example.profileservice.repository.SkillEvidenceRepository;
import com.example.profileservice.repository.SkillRepository;
import com.example.profileservice.service.CompositeScoreService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_step3_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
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
        "app.sync.nightly-enabled=false"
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

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUpTablesAndWeights() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS internships (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    batch_id VARCHAR(100) NOT NULL,
                    final_score NUMERIC(5,2)
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS internship_tasks (
                    id UUID PRIMARY KEY,
                    internship_id UUID NOT NULL,
                    title VARCHAR(300) NOT NULL
                )
                """);
        jdbcTemplate.update("DELETE FROM internship_tasks");
        jdbcTemplate.update("DELETE FROM internships");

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

        // 1 source with 92 -> score >= 85, but only 1 source -> NOT granted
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

        // Add 2nd verified source (EXAM = 86) -> composite = (92*40 + 86*35)/75 = 89 >= 85 -> AUTO granted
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

        // Drop EXAM score to 50 -> composite = (92*40 + 50*35)/75 = 72 < 85 -> AUTO revoked, history kept
        examEvidence.setScore((short) 50);
        evidenceRepo.saveAndFlush(examEvidence);

        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();
        List<ProfileBadge> historyAfterRevoke = profileBadgeRepo.findByUserIdOrderByGrantedAtDesc(userId);
        assertThat(historyAfterRevoke).hasSize(1);
        assertThat(historyAfterRevoke.get(0).getRevokedAt()).isNotNull();
        assertThat(historyAfterRevoke.get(0).getRevokeReason()).isNotBlank();

        // Restore EXAM score to 90 -> composite = 91 >= 85 -> re-granted new AUTO row, keeping revoked history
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
        UUID internshipId = UUID.randomUUID();

        badgeRuleRepo.saveAndFlush(BadgeRule.builder()
                .code("BR-IOC-COMPLETE")
                .name("Hoàn thành IOC")
                .icon("check-circle")
                .description("Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0")
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"IOC_COMPLETION\",\"minFinalScore\":7.0}")
                .build());

        // Below 7.0 -> not granted
        jdbcTemplate.update(
                "INSERT INTO internships (id, user_id, batch_id, final_score) VALUES (?, ?, ?, ?)",
                internshipId, userId, "IOC-2026-S1", BigDecimal.valueOf(6.50));
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();

        // 0-10 scale >= 7.0 -> granted
        jdbcTemplate.update("UPDATE internships SET final_score = ? WHERE id = ?", BigDecimal.valueOf(7.80), internshipId);
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).hasSize(1);

        // Drop below 7.0 -> revoked
        jdbcTemplate.update("UPDATE internships SET final_score = ? WHERE id = ?", BigDecimal.valueOf(6.90), internshipId);
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();

        // 0-100 scale (81.0 -> normalized 8.1 >= 7.0) -> granted again
        jdbcTemplate.update("UPDATE internships SET final_score = ? WHERE id = ?", BigDecimal.valueOf(81.00), internshipId);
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

        // Low score on 1 source -> fails AUTO rule, but MANUAL must remain intact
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

        // Score >= 80, but no internship task -> not granted
        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();

        // Add internship + accepted task -> granted
        UUID internshipId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO internships (id, user_id, batch_id, final_score) VALUES (?, ?, ?, ?)",
                internshipId, userId, "IOC-2026-S2", BigDecimal.valueOf(6.0));
        jdbcTemplate.update(
                "INSERT INTO internship_tasks (id, internship_id, title) VALUES (?, ?, ?)",
                UUID.randomUUID(), internshipId, "Optimize SQL Queries");

        compositeScoreService.recomputeComposite(userId);
        assertThat(profileBadgeRepo.findByUserIdAndRevokedAtIsNull(userId)).hasSize(1);
    }
}
