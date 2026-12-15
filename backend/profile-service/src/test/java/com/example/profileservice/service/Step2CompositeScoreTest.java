package com.example.profileservice.service;

import com.example.profileservice.common.domain.Level;
import com.example.profileservice.entity.*;
import com.example.profileservice.repository.*;
import com.example.profileservice.skill.application.dto.ExternalRecordDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03_step2_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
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
class Step2CompositeScoreTest {

    @Autowired
    SkillRepository skillRepo;

    @Autowired
    SkillMappingRepository mappingRepo;

    @Autowired
    SkillEvidenceRepository evidenceRepo;

    @Autowired
    SkillScoreRepository scoreRepo;

    @Autowired
    ScoreWeightRepository scoreWeightRepo;

    @Autowired
    ScoreAdjustmentRepository adjustmentRepo;

    @Autowired
    CandidateCompositeScoreRepository compositeScoreRepo;

    @Autowired
    SkillRecomputeService skillRecomputeService;

    @Autowired
    CompositeScoreService compositeScoreService;

    @Autowired
    AdminScoreWeightService adminScoreWeightService;

    private void seedWeights(int lms, int exam, int internship, int mentor) {
        scoreWeightRepo.deleteAll();
        scoreWeightRepo.flush();
        OffsetDateTime now = OffsetDateTime.now();
        scoreWeightRepo.saveAll(List.of(
                ScoreWeight.builder().source("LMS").weight(BigDecimal.valueOf(lms)).updatedAt(now).build(),
                ScoreWeight.builder().source("EXAM").weight(BigDecimal.valueOf(exam)).updatedAt(now).build(),
                ScoreWeight.builder().source("INTERNSHIP").weight(BigDecimal.valueOf(internship)).updatedAt(now).build(),
                ScoreWeight.builder().source("MENTOR").weight(BigDecimal.valueOf(mentor)).updatedAt(now).build()
        ));
        scoreWeightRepo.flush();
    }

    @Test
    void twoTierFormula_threeSources_matchesHandCalculationAndReactsToWeightChange() {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        seedWeights(40, 35, 15, 10);

        Skill javaSkill = skillRepo.save(Skill.builder()
                .code("JAVA_CORE")
                .name("Java Core")
                .group("BACKEND")
                .active(true)
                .build());

        mappingRepo.saveAll(List.of(
                SkillMapping.builder().source("LMS").sourceCode("JAVA01").skill(javaSkill).weight(new BigDecimal("0.70")).build(),
                SkillMapping.builder().source("LMS").sourceCode("SPRING01").skill(javaSkill).weight(new BigDecimal("0.20")).build(),
                SkillMapping.builder().source("EXAM").sourceCode("JAVA_MID").skill(javaSkill).weight(new BigDecimal("1.00")).build(),
                SkillMapping.builder().source("PM").sourceCode("IOC_JAVA").skill(javaSkill).weight(new BigDecimal("0.60")).build()
        ));

        // Self evidence (must NOT affect verifiedScore)
        evidenceRepo.save(SkillEvidence.builder()
                .userId(userId)
                .skill(javaSkill)
                .source("SELF")
                .sourceRef("SELF_JAVA_CORE")
                .title("Tự khai Java")
                .score((short) 99)
                .recordedAt(OffsetDateTime.now())
                .verified(false)
                .build());

        // 3 verified sources: LMS (2 evidences: recent + decayed), EXAM, PM (-> INTERNSHIP)
        List<ExternalRecordDto> records = List.of(
                new ExternalRecordDto("LMS", "JAVA01", "Java Core", (short) 80, OffsetDateTime.now().minusDays(20)),
                new ExternalRecordDto("LMS", "SPRING01", "Spring Boot", (short) 60, OffsetDateTime.now().minusDays(400)),
                new ExternalRecordDto("EXAM", "JAVA_MID", "Thi giữa kỳ Java", (short) 90, OffsetDateTime.now().minusDays(10)),
                new ExternalRecordDto("PM", "IOC_JAVA", "Dự án IOC Java", (short) 85, OffsetDateTime.now().minusDays(5))
        );

        skillRecomputeService.recomputeSkills(userId, records);

        // Hand calculation:
        // LMS = (80*0.70*1.0 + 60*0.20*0.5) / (0.70*1.0 + 0.20*0.5) = 62 / 0.8 = 77.50
        // EXAM = 90.00
        // INTERNSHIP (PM) = 85.00
        // Tier 2 (40/35/15) = (77.50*40 + 90*35 + 85*15) / (40+35+15) = 7525 / 90 = 83.611... -> 84 (Vững)
        SkillScore saved = scoreRepo.findByUserIdAndSkillId(userId, javaSkill.getId()).orElseThrow();
        assertThat(saved.getVerifiedScore()).isEqualTo((short) 84);
        assertThat(saved.getSelfScore()).isEqualTo((short) 99);
        assertThat(saved.getLevel()).isEqualTo(Level.VUNG);

        CandidateCompositeScore composite = compositeScoreRepo.findById(userId).orElseThrow();
        assertThat(composite.getOverallScore()).isEqualTo((short) 84);
        assertThat(composite.getLevel()).isEqualTo(Level.VUNG.label());
        assertThat(composite.getVerifiedSkillCount()).isEqualTo(1);

        // Change weights -> score must change automatically:
        // (77.50*10 + 90*70 + 85*10) / 90 = 7925 / 90 = 88.055... -> 88 (Nâng cao)
        adminScoreWeightService.updateWeights(List.of(
                new AdminScoreWeightService.WeightUpdateRequest("LMS", BigDecimal.valueOf(10)),
                new AdminScoreWeightService.WeightUpdateRequest("EXAM", BigDecimal.valueOf(70)),
                new AdminScoreWeightService.WeightUpdateRequest("INTERNSHIP", BigDecimal.valueOf(10)),
                new AdminScoreWeightService.WeightUpdateRequest("MENTOR", BigDecimal.valueOf(10))
        ), adminId);

        SkillScore afterWeightChange = scoreRepo.findByUserIdAndSkillId(userId, javaSkill.getId()).orElseThrow();
        assertThat(afterWeightChange.getVerifiedScore()).isEqualTo((short) 88);
        assertThat(afterWeightChange.getLevel()).isEqualTo(Level.NANG_CAO);
        assertThat(compositeScoreRepo.findById(userId).orElseThrow().getOverallScore()).isEqualTo((short) 88);
    }

    @Test
    void manualAdjustment_isPreservedAcrossRecomputesUntilRemoved() {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        seedWeights(25, 25, 25, 25);

        Skill sqlSkill = skillRepo.save(Skill.builder()
                .code("SQL")
                .name("SQL")
                .group("DATABASE")
                .active(true)
                .build());
        mappingRepo.save(SkillMapping.builder()
                .source("EXAM")
                .sourceCode("SQL01")
                .skill(sqlSkill)
                .weight(BigDecimal.ONE)
                .build());

        skillRecomputeService.recomputeSkills(userId, List.of(
                new ExternalRecordDto("EXAM", "SQL01", "SQL Exam", (short) 90, OffsetDateTime.now().minusDays(3))
        ));
        assertThat(scoreRepo.findByUserIdAndSkillId(userId, sqlSkill.getId()).orElseThrow().getVerifiedScore())
                .isEqualTo((short) 90);

        // Admin manually overrides score to 65
        ScoreAdjustment adjustment = adjustmentRepo.saveAndFlush(ScoreAdjustment.builder()
                .userId(userId)
                .skillId(sqlSkill.getId())
                .oldScore((short) 90)
                .newScore((short) 65)
                .reason("Kiểm tra thực hành chưa đạt")
                .adminId(adminId)
                .createdAt(OffsetDateTime.now())
                .build());

        // Recompute again with higher exam score -> sticky manual score 65 must stay
        skillRecomputeService.recomputeSkills(userId, List.of(
                new ExternalRecordDto("EXAM", "SQL01", "SQL Exam", (short) 95, OffsetDateTime.now())
        ));
        SkillScore stickyScore = scoreRepo.findByUserIdAndSkillId(userId, sqlSkill.getId()).orElseThrow();
        assertThat(stickyScore.getVerifiedScore()).isEqualTo((short) 65);
        assertThat(stickyScore.getLevel()).isEqualTo(Level.KHA);
        assertThat(compositeScoreRepo.findById(userId).orElseThrow().getOverallScore()).isEqualTo((short) 65);

        // Admin removes adjustment -> recompute reverts to evidence score (95)
        adjustment.setRemovedAt(OffsetDateTime.now());
        adjustmentRepo.saveAndFlush(adjustment);
        skillRecomputeService.recomputeComposite(userId);

        SkillScore reverted = scoreRepo.findByUserIdAndSkillId(userId, sqlSkill.getId()).orElseThrow();
        assertThat(reverted.getVerifiedScore()).isEqualTo((short) 95);
        assertThat(reverted.getLevel()).isEqualTo(Level.NANG_CAO);
        assertThat(compositeScoreRepo.findById(userId).orElseThrow().getOverallScore()).isEqualTo((short) 95);
    }

    @Test
    void compositeOverallScore_averagesOnlyVerifiedSkillsAndExcludesSelfOnlySkills() {
        UUID userId = UUID.randomUUID();
        seedWeights(25, 25, 25, 25);

        Skill javaSkill = skillRepo.save(Skill.builder().code("JAVA_CORE").name("Java").group("BACKEND").active(true).build());
        Skill sqlSkill = skillRepo.save(Skill.builder().code("SQL").name("SQL").group("DATABASE").active(true).build());
        Skill reactSkill = skillRepo.save(Skill.builder().code("REACT").name("React").group("FRONTEND").active(true).build());

        evidenceRepo.saveAll(List.of(
                SkillEvidence.builder().userId(userId).skill(javaSkill).source("LMS").sourceRef("J1").title("Java")
                        .score((short) 88).recordedAt(OffsetDateTime.now()).verified(true).build(),
                SkillEvidence.builder().userId(userId).skill(sqlSkill).source("MENTOR").sourceRef("M1").title("SQL Mentor")
                        .score((short) 71).recordedAt(OffsetDateTime.now()).verified(true).build(),
                SkillEvidence.builder().userId(userId).skill(reactSkill).source("SELF").sourceRef("SELF_REACT").title("Self React")
                        .score((short) 95).recordedAt(OffsetDateTime.now()).verified(false).build()
        ));
        evidenceRepo.flush();

        CandidateCompositeScore composite = compositeScoreService.recomputeComposite(userId);

        // (88 + 71) / 2 = 79.5 -> 80 (Vững); React self-only is NOT averaged in
        assertThat(composite.getOverallScore()).isEqualTo((short) 80);
        assertThat(composite.getLevel()).isEqualTo(Level.VUNG.label());
        assertThat(composite.getVerifiedSkillCount()).isEqualTo(2);

        SkillScore reactScore = scoreRepo.findByUserIdAndSkillId(userId, reactSkill.getId()).orElseThrow();
        assertThat(reactScore.getVerifiedScore()).isNull();
        assertThat(reactScore.getSelfScore()).isEqualTo((short) 95);
    }
}
