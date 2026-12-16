package com.example.assessmentservice.service;

import com.example.assessmentservice.client.LearningTargetClient;
import com.example.assessmentservice.client.LearningTargetClient.CandidateTargetSummary;
import com.example.assessmentservice.dto.SelfAssessmentDto.ComparisonFlag;
import com.example.assessmentservice.dto.SelfAssessmentDto.SelfAssessmentScoreInput;
import com.example.assessmentservice.dto.SelfAssessmentDto.SelfAssessmentTemplateResponse;
import com.example.assessmentservice.dto.SelfAssessmentDto.SkillComparisonItem;
import com.example.assessmentservice.dto.SelfAssessmentDto.SubmitSelfAssessmentRequest;
import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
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
import static org.mockito.Mockito.when;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg02_step3_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class SelfAssessmentServiceStep3Test {

    @Autowired
    private SelfAssessmentService selfAssessmentService;

    @Autowired
    private EvaluationTemplateRepository templateRepository;

    @Autowired
    private SkillRepository skillRepository;

    @Autowired
    private SkillScoreRepository skillScoreRepository;

    @MockitoBean
    private LearningTargetClient learningTargetClient;

    private Skill javaSkill;
    private Skill springSkill;
    private Skill reactSkill;
    private Skill sqlSkill;
    private Skill gitSkill;
    private Skill dockerSkill;

    private EvaluationTemplate javaTemplate;
    private EvaluationTemplate frontendTemplate;
    private EvaluationTemplate defaultTemplate;

    @BeforeEach
    void setUp() {
        javaSkill = saveSkill("JAVA_S3_" + shortId(), "Java", "BACKEND");
        springSkill = saveSkill("SPRING_S3_" + shortId(), "Spring Boot", "BACKEND");
        reactSkill = saveSkill("REACT_S3_" + shortId(), "React", "FRONTEND");
        sqlSkill = saveSkill("SQL_S3_" + shortId(), "SQL", "DATABASE");
        gitSkill = saveSkill("GIT_S3_" + shortId(), "Git", "TOOLS");
        dockerSkill = saveSkill("DOCKER_S3_" + shortId(), "Docker", "DEVOPS");

        javaTemplate = saveTemplate("Java Backend – Thực tập", "Java Backend", "INTERNSHIP", List.of(javaSkill, springSkill, sqlSkill));
        frontendTemplate = saveTemplate("Frontend / Mobile – Thực tập", "Frontend / Mobile", "INTERNSHIP", List.of(reactSkill, gitSkill));
        defaultTemplate = saveTemplate("Phỏng vấn kỹ thuật chung", null, "INTERVIEW", List.of(javaSkill, sqlSkill, gitSkill));
    }

    @Test
    void getSelfAssessmentTemplate_selectsMatchingPositionFromDt01() {
        UUID userId = UUID.randomUUID();
        when(learningTargetClient.getCurrentTarget(userId)).thenReturn(Optional.of(
                new CandidateTargetSummary(userId, "POSITION", UUID.randomUUID(), null, "Java Backend Fresher")
        ));

        SelfAssessmentTemplateResponse response = selfAssessmentService.getSelfAssessmentTemplate(userId);

        assertThat(response.templateId()).isEqualTo(javaTemplate.getId());
        assertThat(response.name()).isEqualTo("Java Backend – Thực tập");
        assertThat(response.skills()).extracting("skillName").containsExactly("Java", "Spring Boot", "SQL");
    }

    @Test
    void getSelfAssessmentTemplate_supportsJobTargetKeywordAndFallbackDefault() {
        UUID feUser = UUID.randomUUID();
        when(learningTargetClient.getCurrentTarget(feUser)).thenReturn(Optional.of(
                new CandidateTargetSummary(feUser, "JOB", null, "job-fe-1", "Senior React Frontend Developer")
        ));
        SelfAssessmentTemplateResponse feResponse = selfAssessmentService.getSelfAssessmentTemplate(feUser);
        assertThat(feResponse.templateId()).isEqualTo(frontendTemplate.getId());

        UUID noTargetUser = UUID.randomUUID();
        when(learningTargetClient.getCurrentTarget(noTargetUser)).thenReturn(Optional.empty());
        SelfAssessmentTemplateResponse defaultResponse = selfAssessmentService.getSelfAssessmentTemplate(noTargetUser);
        assertThat(defaultResponse.templateId()).isEqualTo(defaultTemplate.getId());

        UUID unmatchedUser = UUID.randomUUID();
        when(learningTargetClient.getCurrentTarget(unmatchedUser)).thenReturn(Optional.of(
                new CandidateTargetSummary(unmatchedUser, "POSITION", UUID.randomUUID(), null, "Tester")
        ));
        SelfAssessmentTemplateResponse fallbackResponse = selfAssessmentService.getSelfAssessmentTemplate(unmatchedUser);
        assertThat(fallbackResponse.templateId()).isEqualTo(defaultTemplate.getId());
    }

    @Test
    void getSkillComparison_computesGapFlagsAtExactBoundariesAndHandlesNoData() {
        UUID userId = UUID.randomUUID();
        EvaluationTemplate boundaryTemplate = saveTemplate(
                "Boundary Check Template",
                "Custom",
                "INTERNSHIP",
                List.of(javaSkill, springSkill, reactSkill, sqlSkill, gitSkill)
        );

        // Verified scores (measured): Java=70, Spring=70, React=70, SQL=70, Git=null, Docker=75 (no self)
        saveMeasuredSkillScore(userId, javaSkill, (short) 70);
        saveMeasuredSkillScore(userId, springSkill, (short) 70);
        saveMeasuredSkillScore(userId, reactSkill, (short) 70);
        saveMeasuredSkillScore(userId, sqlSkill, (short) 70);
        saveMeasuredSkillScore(userId, dockerSkill, (short) 75);

        selfAssessmentService.submitSelfAssessment(userId, new SubmitSelfAssessmentRequest(
                boundaryTemplate.getId(),
                List.of(
                        new SelfAssessmentScoreInput(javaSkill.getId(), 86, "Lệch +16 -> OVER"),
                        new SelfAssessmentScoreInput(springSkill.getId(), 85, "Lệch +15 -> MATCH"),
                        new SelfAssessmentScoreInput(reactSkill.getId(), 54, "Lệch -16 -> UNDER"),
                        new SelfAssessmentScoreInput(sqlSkill.getId(), 55, "Lệch -15 -> MATCH"),
                        new SelfAssessmentScoreInput(gitSkill.getId(), 80, "Chưa có dữ liệu đo")
                )
        ));

        List<SkillComparisonItem> items = selfAssessmentService.getSkillComparison(userId);
        assertThat(items).hasSize(6);

        assertThat(findBySkill(items, javaSkill)).satisfies(item -> {
            assertThat(item.measured()).isEqualTo(70);
            assertThat(item.self()).isEqualTo(86);
            assertThat(item.gap()).isEqualTo(16);
            assertThat(item.flag()).isEqualTo(ComparisonFlag.OVER);
            assertThat(item.note()).isEqualTo("Lệch +16 -> OVER");
        });

        assertThat(findBySkill(items, springSkill)).satisfies(item -> {
            assertThat(item.gap()).isEqualTo(15);
            assertThat(item.flag()).isEqualTo(ComparisonFlag.MATCH);
        });

        assertThat(findBySkill(items, reactSkill)).satisfies(item -> {
            assertThat(item.gap()).isEqualTo(-16);
            assertThat(item.flag()).isEqualTo(ComparisonFlag.UNDER);
        });

        assertThat(findBySkill(items, sqlSkill)).satisfies(item -> {
            assertThat(item.gap()).isEqualTo(-15);
            assertThat(item.flag()).isEqualTo(ComparisonFlag.MATCH);
        });

        assertThat(findBySkill(items, gitSkill)).satisfies(item -> {
            assertThat(item.measured()).isNull();
            assertThat(item.self()).isEqualTo(80);
            assertThat(item.gap()).isNull();
            assertThat(item.flag()).isEqualTo(ComparisonFlag.NO_DATA);
            assertThat(item.note()).isEqualTo("Chưa có dữ liệu đo");
        });

        assertThat(findBySkill(items, dockerSkill)).satisfies(item -> {
            assertThat(item.measured()).isEqualTo(75);
            assertThat(item.self()).isNull();
            assertThat(item.gap()).isNull();
            assertThat(item.flag()).isEqualTo(ComparisonFlag.NO_DATA);
        });
    }

    private SkillComparisonItem findBySkill(List<SkillComparisonItem> items, Skill skill) {
        return items.stream()
                .filter(i -> i.skillId().equals(skill.getId()))
                .findFirst()
                .orElseThrow();
    }

    private Skill saveSkill(String code, String name, String group) {
        return skillRepository.save(Skill.builder()
                .code(code)
                .name(name)
                .group(group)
                .active(true)
                .build());
    }

    private EvaluationTemplate saveTemplate(String name, String position, String context, List<Skill> skills) {
        OffsetDateTime now = OffsetDateTime.now();
        EvaluationTemplate template = EvaluationTemplate.builder()
                .name(name)
                .position(position)
                .context(context)
                .active(true)
                .createdAt(now)
                .updatedAt(now)
                .build();
        for (int i = 0; i < skills.size(); i++) {
            template.getCriteria().add(EvaluationCriteria.builder()
                    .template(template)
                    .skill(skills.get(i))
                    .description("Mô tả " + skills.get(i).getName())
                    .weight(new BigDecimal("20.00"))
                    .minScore((short) 0)
                    .required(true)
                    .createdAt(now.plusSeconds(i))
                    .build());
        }
        return templateRepository.saveAndFlush(template);
    }

    private void saveMeasuredSkillScore(UUID userId, Skill skill, short verifiedScore) {
        skillScoreRepository.save(SkillScore.builder()
                .userId(userId)
                .skillId(skill.getId())
                .verifiedScore(verifiedScore)
                .level("Khá")
                .updatedAt(OffsetDateTime.now())
                .build());
    }

    private String shortId() {
        return UUID.randomUUID().toString().substring(0, 6);
    }
}
