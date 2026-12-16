package com.example.assessmentservice.service;

import com.example.assessmentservice.dto.SelfAssessmentDto.SelfAssessmentScoreInput;
import com.example.assessmentservice.dto.SelfAssessmentDto.SelfAssessmentSubmitResponse;
import com.example.assessmentservice.dto.SelfAssessmentDto.SubmitSelfAssessmentRequest;
import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.SelfAssessment;
import com.example.assessmentservice.entity.SelfAssessmentScore;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillMapping;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.exception.ConflictException;
import com.example.assessmentservice.exception.ResourceNotFoundException;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SelfAssessmentRepository;
import com.example.assessmentservice.repository.SelfAssessmentScoreRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import com.example.assessmentservice.skill.application.dto.ExternalRecordDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg02_step2_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class SelfAssessmentServiceStep2Test {

    @Autowired
    private SelfAssessmentService selfAssessmentService;

    @Autowired
    private SkillRecomputeService skillRecomputeService;

    @Autowired
    private EvaluationTemplateRepository templateRepository;

    @Autowired
    private SkillRepository skillRepository;

    @Autowired
    private SkillMappingRepository skillMappingRepository;

    @Autowired
    private SelfAssessmentRepository selfAssessmentRepository;

    @Autowired
    private SelfAssessmentScoreRepository selfAssessmentScoreRepository;

    @Autowired
    private SkillEvidenceRepository skillEvidenceRepository;

    @Autowired
    private SkillScoreRepository skillScoreRepository;

    private Skill javaSkill;
    private Skill sqlSkill;
    private Skill otherSkill;
    private EvaluationTemplate activeTemplate;
    private EvaluationTemplate inactiveTemplate;

    @BeforeEach
    void setUp() {
        javaSkill = skillRepository.save(Skill.builder()
                .code("JAVA_" + UUID.randomUUID().toString().substring(0, 6))
                .name("Java")
                .group("BACKEND")
                .active(true)
                .build());
        sqlSkill = skillRepository.save(Skill.builder()
                .code("SQL_" + UUID.randomUUID().toString().substring(0, 6))
                .name("SQL")
                .group("DATABASE")
                .active(true)
                .build());
        otherSkill = skillRepository.save(Skill.builder()
                .code("GIT_" + UUID.randomUUID().toString().substring(0, 6))
                .name("Git")
                .group("TOOLS")
                .active(true)
                .build());

        OffsetDateTime now = OffsetDateTime.now();
        activeTemplate = EvaluationTemplate.builder()
                .name("Java Backend – Thực tập")
                .position("Java Backend")
                .context("INTERNSHIP")
                .active(true)
                .createdAt(now)
                .updatedAt(now)
                .build();
        activeTemplate.getCriteria().add(EvaluationCriteria.builder()
                .template(activeTemplate)
                .skill(javaSkill)
                .description("OOP & Collections")
                .weight(new BigDecimal("50.00"))
                .minScore((short) 0)
                .required(true)
                .createdAt(now)
                .build());
        activeTemplate.getCriteria().add(EvaluationCriteria.builder()
                .template(activeTemplate)
                .skill(sqlSkill)
                .description("SQL Queries")
                .weight(new BigDecimal("50.00"))
                .minScore((short) 0)
                .required(true)
                .createdAt(now)
                .build());
        activeTemplate = templateRepository.saveAndFlush(activeTemplate);

        inactiveTemplate = EvaluationTemplate.builder()
                .name("Deprecated Template")
                .position("Legacy")
                .context("INTERNSHIP")
                .active(false)
                .createdAt(now)
                .updatedAt(now)
                .build();
        inactiveTemplate.getCriteria().add(EvaluationCriteria.builder()
                .template(inactiveTemplate)
                .skill(javaSkill)
                .weight(new BigDecimal("100.00"))
                .minScore((short) 0)
                .required(true)
                .createdAt(now)
                .build());
        inactiveTemplate = templateRepository.saveAndFlush(inactiveTemplate);
    }

    @Test
    void submitSelfAssessment_persistsAssessmentScoresAndUpdatesSkillScores() {
        UUID userId = UUID.randomUUID();
        SubmitSelfAssessmentRequest request = new SubmitSelfAssessmentRequest(
                activeTemplate.getId(),
                List.of(
                        new SelfAssessmentScoreInput(javaSkill.getId(), 85, "  Tự tin phần OOP  "),
                        new SelfAssessmentScoreInput(sqlSkill.getId(), 70, "   ")
                )
        );

        SelfAssessmentSubmitResponse response = selfAssessmentService.submitSelfAssessment(userId, request);

        assertThat(response.id()).isNotNull();
        assertThat(response.templateId()).isEqualTo(activeTemplate.getId());
        assertThat(response.scores()).hasSize(2);
        assertThat(response.nextAllowedAt()).isEqualTo(response.submittedAt().plusDays(7));

        List<SelfAssessmentScore> savedScores = selfAssessmentScoreRepository.findWithSkillByAssessmentId(response.id());
        assertThat(savedScores).hasSize(2);
        assertThat(savedScores)
                .filteredOn(s -> s.getSkill().getId().equals(javaSkill.getId()))
                .singleElement()
                .satisfies(s -> {
                    assertThat(s.getScore()).isEqualTo((short) 85);
                    assertThat(s.getNote()).isEqualTo("Tự tin phần OOP");
                });
        assertThat(savedScores)
                .filteredOn(s -> s.getSkill().getId().equals(sqlSkill.getId()))
                .singleElement()
                .satisfies(s -> assertThat(s.getNote()).isNull());

        SkillScore javaScore = skillScoreRepository.findByUserIdAndSkillId(userId, javaSkill.getId()).orElseThrow();
        assertThat(javaScore.getSelfScore()).isEqualTo((short) 85);
        assertThat(javaScore.getVerifiedScore()).isNull();

        List<SkillEvidence> javaEvidences = skillEvidenceRepository.findByUserIdAndSkillId(userId, javaSkill.getId());
        assertThat(javaEvidences).singleElement().satisfies(ev -> {
            assertThat(ev.getSource()).isEqualTo("SELF");
            assertThat(ev.isVerified()).isFalse();
            assertThat(ev.getScore()).isEqualTo((short) 85);
        });
    }

    @Test
    void submitSelfAssessment_blocksSecondSubmissionWithin7Days_withConflictException() {
        UUID userId = UUID.randomUUID();
        selfAssessmentRepository.saveAndFlush(SelfAssessment.builder()
                .userId(userId)
                .template(activeTemplate)
                .submittedAt(OffsetDateTime.now().minusDays(6).minusHours(23))
                .build());

        SubmitSelfAssessmentRequest retryRequest = new SubmitSelfAssessmentRequest(
                activeTemplate.getId(),
                List.of(new SelfAssessmentScoreInput(javaSkill.getId(), 90, "Thử gửi lại sớm"))
        );

        assertThatThrownBy(() -> selfAssessmentService.submitSelfAssessment(userId, retryRequest))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("7 ngày");
    }

    @Test
    void submitSelfAssessment_allowsResubmissionAfter7Days_andUpdatesLatestSelfScore() {
        UUID userId = UUID.randomUUID();
        selfAssessmentRepository.saveAndFlush(SelfAssessment.builder()
                .userId(userId)
                .template(activeTemplate)
                .submittedAt(OffsetDateTime.now().minusDays(7).minusMinutes(1))
                .build());

        SubmitSelfAssessmentRequest newRequest = new SubmitSelfAssessmentRequest(
                activeTemplate.getId(),
                List.of(new SelfAssessmentScoreInput(javaSkill.getId(), 92, "Sau 7 ngày"))
        );

        SelfAssessmentSubmitResponse response = selfAssessmentService.submitSelfAssessment(userId, newRequest);
        assertThat(response.id()).isNotNull();

        SkillScore javaScore = skillScoreRepository.findByUserIdAndSkillId(userId, javaSkill.getId()).orElseThrow();
        assertThat(javaScore.getSelfScore()).isEqualTo((short) 92);
    }

    @Test
    void submitSelfAssessment_preservesSelfScore_whenRecomputeSkillsRunsAfterwards() {
        UUID userId = UUID.randomUUID();
        selfAssessmentService.submitSelfAssessment(userId, new SubmitSelfAssessmentRequest(
                activeTemplate.getId(),
                List.of(new SelfAssessmentScoreInput(javaSkill.getId(), 75, "Tự chấm trước"))
        ));

        skillMappingRepository.save(SkillMapping.builder()
                .source("LMS")
                .sourceCode("JAVA_01")
                .skill(javaSkill)
                .weight(new BigDecimal("1.00"))
                .build());

        skillRecomputeService.recomputeSkills(userId, List.of(
                new ExternalRecordDto("LMS", "JAVA_01", "Java Core", (short) 88, OffsetDateTime.now())
        ));

        SkillScore javaScore = skillScoreRepository.findByUserIdAndSkillId(userId, javaSkill.getId()).orElseThrow();
        assertThat(javaScore.getVerifiedScore()).isEqualTo((short) 88);
        assertThat(javaScore.getSelfScore()).isEqualTo((short) 75);
    }

    @Test
    void submitSelfAssessment_rejectsInvalidInputsAndTemplates() {
        UUID userId = UUID.randomUUID();

        // Duplicate skillId
        assertThatThrownBy(() -> selfAssessmentService.submitSelfAssessment(userId,
                new SubmitSelfAssessmentRequest(activeTemplate.getId(), List.of(
                        new SelfAssessmentScoreInput(javaSkill.getId(), 80, null),
                        new SelfAssessmentScoreInput(javaSkill.getId(), 85, null)
                ))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("trùng lặp");

        // Score out of range
        assertThatThrownBy(() -> selfAssessmentService.submitSelfAssessment(userId,
                new SubmitSelfAssessmentRequest(activeTemplate.getId(), List.of(
                        new SelfAssessmentScoreInput(javaSkill.getId(), 101, null)
                ))))
                .isInstanceOf(IllegalArgumentException.class);

        // Skill not belonging to template
        assertThatThrownBy(() -> selfAssessmentService.submitSelfAssessment(userId,
                new SubmitSelfAssessmentRequest(activeTemplate.getId(), List.of(
                        new SelfAssessmentScoreInput(otherSkill.getId(), 70, null)
                ))))
                .isInstanceOf(IllegalArgumentException.class);

        // Unknown template
        assertThatThrownBy(() -> selfAssessmentService.submitSelfAssessment(userId,
                new SubmitSelfAssessmentRequest(UUID.randomUUID(), List.of(
                        new SelfAssessmentScoreInput(javaSkill.getId(), 70, null)
                ))))
                .isInstanceOf(ResourceNotFoundException.class);

        // Inactive template
        assertThatThrownBy(() -> selfAssessmentService.submitSelfAssessment(userId,
                new SubmitSelfAssessmentRequest(inactiveTemplate.getId(), List.of(
                        new SelfAssessmentScoreInput(javaSkill.getId(), 70, null)
                ))))
                .isInstanceOf(ResponseStatusException.class);
    }
}
