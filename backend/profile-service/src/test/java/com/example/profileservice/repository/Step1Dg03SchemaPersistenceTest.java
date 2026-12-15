package com.example.profileservice.repository;

import com.example.profileservice.entity.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_step1_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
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
class Step1Dg03SchemaPersistenceTest {

    @Autowired
    SkillRepository skillRepository;

    @Autowired
    ScoreAdjustmentRepository scoreAdjustmentRepository;

    @Autowired
    CandidateCompositeScoreRepository compositeScoreRepository;

    @Autowired
    BadgeRuleRepository badgeRuleRepository;

    @Autowired
    ProfileBadgeRepository profileBadgeRepository;

    @Test
    void repositories_persistAndQueryDg03Entities() {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        Skill javaSkill = skillRepository.save(Skill.builder()
                .code("JAVA_CORE")
                .name("Java Core")
                .group("BACKEND")
                .active(true)
                .build());

        // 1. ScoreAdjustment: save active, query active, then mark removed
        ScoreAdjustment adj = scoreAdjustmentRepository.save(ScoreAdjustment.builder()
                .userId(userId)
                .skillId(javaSkill.getId())
                .oldScore((short) 75)
                .newScore((short) 92)
                .reason("Admin duyệt điểm thực tế")
                .adminId(adminId)
                .createdAt(OffsetDateTime.now())
                .build());

        assertThat(scoreAdjustmentRepository.findByUserIdAndSkillIdAndRemovedAtIsNull(userId, javaSkill.getId()))
                .isPresent()
                .get()
                .extracting(ScoreAdjustment::getNewScore)
                .isEqualTo((short) 92);

        adj.setRemovedAt(OffsetDateTime.now());
        scoreAdjustmentRepository.saveAndFlush(adj);
        assertThat(scoreAdjustmentRepository.findByUserIdAndSkillIdAndRemovedAtIsNull(userId, javaSkill.getId()))
                .isEmpty();

        // 2. CandidateCompositeScore
        compositeScoreRepository.save(CandidateCompositeScore.builder()
                .userId(userId)
                .overallScore((short) 88)
                .level("Nâng cao")
                .verifiedSkillCount(3)
                .updatedAt(OffsetDateTime.now())
                .build());

        assertThat(compositeScoreRepository.findById(userId))
                .isPresent()
                .get()
                .extracting(CandidateCompositeScore::getOverallScore, CandidateCompositeScore::getLevel)
                .containsExactly((short) 88, "Nâng cao");

        // 3. BadgeRule + ProfileBadge
        BadgeRule rule = badgeRuleRepository.save(BadgeRule.builder()
                .code("BR-JAVA-EXPERT")
                .name("Java Thành thạo")
                .icon("☕")
                .description("Java >= 85 từ >= 2 nguồn")
                .skillId(javaSkill.getId())
                .minScore(new BigDecimal("85.00"))
                .needInternshipTask(false)
                .ruleJson("{\"type\":\"SKILL_THRESHOLD\",\"skillCodes\":[\"JAVA\",\"JAVA_CORE\"],\"minScore\":85,\"minSources\":2}")
                .build());

        assertThat(badgeRuleRepository.findByCode("BR-JAVA-EXPERT")).isPresent();

        ProfileBadge granted = profileBadgeRepository.save(ProfileBadge.builder()
                .userId(userId)
                .badgeRuleId(rule.getId())
                .grantedType("AUTO")
                .grantedAt(OffsetDateTime.now())
                .grantReason("Đạt ngưỡng tự động")
                .build());

        assertThat(profileBadgeRepository.findByUserIdAndBadgeRuleIdAndRevokedAtIsNull(userId, rule.getId()))
                .isPresent();

        granted.setRevokedAt(OffsetDateTime.now());
        granted.setRevokeReason("Điểm rớt dưới ngưỡng");
        profileBadgeRepository.saveAndFlush(granted);

        assertThat(profileBadgeRepository.findByUserIdAndRevokedAtIsNull(userId)).isEmpty();
        assertThat(profileBadgeRepository.findByUserIdOrderByGrantedAtDesc(userId)).hasSize(1);
    }
}
