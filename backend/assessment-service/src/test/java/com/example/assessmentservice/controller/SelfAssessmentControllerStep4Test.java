package com.example.assessmentservice.controller;

import com.example.assessmentservice.client.LearningTargetClient;
import com.example.assessmentservice.client.LearningTargetClient.CandidateTargetSummary;
import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.service.SkillRecomputeService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import javax.crypto.SecretKey;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:dg02_step4_db;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false",
        "app.jwt.secret=404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970"
})
class SelfAssessmentControllerStep4Test {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private SkillRepository skillRepository;

    @Autowired
    private EvaluationTemplateRepository templateRepository;

    @Autowired
    private SkillEvidenceRepository skillEvidenceRepository;

    @Autowired
    private SkillRecomputeService skillRecomputeService;

    @MockitoBean
    private LearningTargetClient learningTargetClient;

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    private MockMvc mockMvc;
    private Skill javaSkill;
    private Skill sqlSkill;
    private EvaluationTemplate template;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();

        javaSkill = skillRepository.save(Skill.builder()
                .code("JAVA_S4_" + UUID.randomUUID().toString().substring(0, 6))
                .name("Java")
                .group("BACKEND")
                .active(true)
                .build());
        sqlSkill = skillRepository.save(Skill.builder()
                .code("SQL_S4_" + UUID.randomUUID().toString().substring(0, 6))
                .name("SQL")
                .group("DATABASE")
                .active(true)
                .build());

        OffsetDateTime now = OffsetDateTime.now();
        template = EvaluationTemplate.builder()
                .name("Java Backend – Thực tập")
                .position("Java Backend")
                .context("INTERNSHIP")
                .active(true)
                .createdAt(now)
                .updatedAt(now)
                .build();
        template.getCriteria().add(EvaluationCriteria.builder()
                .template(template)
                .skill(javaSkill)
                .description("OOP & Collections")
                .weight(new BigDecimal("50.00"))
                .minScore((short) 0)
                .required(true)
                .createdAt(now)
                .build());
        template.getCriteria().add(EvaluationCriteria.builder()
                .template(template)
                .skill(sqlSkill)
                .description("SQL Queries")
                .weight(new BigDecimal("50.00"))
                .minScore((short) 0)
                .required(true)
                .createdAt(now.plusSeconds(1))
                .build());
        template = templateRepository.saveAndFlush(template);
    }

    @Test
    void candidateCanGetTemplateSubmitAndViewComparison_andSecondSubmitWithin7DaysReturns409() throws Exception {
        UUID candidateId = UUID.randomUUID();
        String candidateJwt = buildJwt(candidateId, "ROLE_CANDIDATE");

        when(learningTargetClient.getCurrentTarget(candidateId)).thenReturn(Optional.of(
                new CandidateTargetSummary(candidateId, "POSITION", UUID.randomUUID(), null, "Java Backend Fresher")
        ));

        // Seed verified evidence (Java = 60, SQL = no measured evidence)
        skillEvidenceRepository.save(SkillEvidence.builder()
                .userId(candidateId)
                .skill(javaSkill)
                .source("EXAM")
                .sourceRef("EXAM-JAVA-01")
                .title("Java Exam")
                .score((short) 60)
                .recordedAt(OffsetDateTime.now())
                .verified(true)
                .build());
        skillRecomputeService.recomputeSkills(candidateId, List.of());

        // 1. GET template (/api/v1/me/self-assessment/template)
        mockMvc.perform(get("/api/v1/me/self-assessment/template")
                        .header("Authorization", "Bearer " + candidateJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.templateId").value(template.getId().toString()))
                .andExpect(jsonPath("$.data.skills.length()").value(2));

        // 2. POST submit (/api/v1/me/self-assessments) -> 201 Created
        String payload = """
                {
                  "templateId": "%s",
                  "scores": [
                    {"skillId": "%s", "score": 85, "note": "Tự tin Java"},
                    {"skillId": "%s", "score": 70, "note": "Chưa thi SQL"}
                  ]
                }
                """.formatted(template.getId(), javaSkill.getId(), sqlSkill.getId());

        mockMvc.perform(post("/api/v1/me/self-assessments")
                        .header("Authorization", "Bearer " + candidateJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.templateId").value(template.getId().toString()))
                .andExpect(jsonPath("$.data.scores.length()").value(2));

        // 3. Second submit within 7 days -> 409 Conflict
        mockMvc.perform(post("/api/v1/me/self-assessments")
                        .header("Authorization", "Bearer " + candidateJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.statusCode").value(409));

        // 4. GET skill comparison (/me/skill-comparison alias)
        mockMvc.perform(get("/me/skill-comparison")
                        .header("Authorization", "Bearer " + candidateJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].skillName").value("Java"))
                .andExpect(jsonPath("$.data[0].measured").value(60))
                .andExpect(jsonPath("$.data[0].self").value(85))
                .andExpect(jsonPath("$.data[0].gap").value(25))
                .andExpect(jsonPath("$.data[0].flag").value("OVER"))
                .andExpect(jsonPath("$.data[1].skillName").value("SQL"))
                .andExpect(jsonPath("$.data[1].measured").isEmpty())
                .andExpect(jsonPath("$.data[1].self").value(70))
                .andExpect(jsonPath("$.data[1].flag").value("NO_DATA"));
    }

    @Test
    void enforcesRbacAndValidationRules() throws Exception {
        UUID hrId = UUID.randomUUID();
        String hrJwt = buildJwt(hrId, "ROLE_HR");
        String candidateJwt = buildJwt(UUID.randomUUID(), "ROLE_CANDIDATE");

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/v1/me/self-assessment/template"))
                .andExpect(status().isUnauthorized());

        // Non-candidate role (HR) -> 403
        mockMvc.perform(get("/api/v1/me/self-assessment/template")
                        .header("Authorization", "Bearer " + hrJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/me/skill-comparison")
                        .header("Authorization", "Bearer " + hrJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/me/self-assessments")
                        .header("Authorization", "Bearer " + hrJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"templateId":"%s","scores":[{"skillId":"%s","score":80}]}
                                """.formatted(template.getId(), javaSkill.getId())))
                .andExpect(status().isForbidden());

        // Invalid score (>100) -> 400
        mockMvc.perform(post("/api/v1/me/self-assessments")
                        .header("Authorization", "Bearer " + candidateJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"templateId":"%s","scores":[{"skillId":"%s","score":105}]}
                                """.formatted(template.getId(), javaSkill.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.statusCode").value(400));
    }

    private String buildJwt(UUID userId, String role) {
        byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            byte[] padded = new byte[32];
            System.arraycopy(keyBytes, 0, padded, 0, keyBytes.length);
            keyBytes = padded;
        }
        SecretKey key = Keys.hmacShaKeyFor(keyBytes);
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId.toString())
                .claim("userId", userId.toString())
                .claim("role", role)
                .claim("roles", List.of(role))
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(3600)))
                .signWith(key)
                .compact();
    }
}
