package com.example.profileservice.service;

import com.example.profileservice.client.ProfileNotificationClient;
import com.example.profileservice.common.domain.Visibility;
import com.example.profileservice.dto.EvaluationCriteriaDto;
import com.example.profileservice.dto.EvaluationTemplateDto;
import com.example.profileservice.dto.MentorEvaluationDto.*;
import com.example.profileservice.entity.*;
import com.example.profileservice.exception.ConflictException;
import com.example.profileservice.exception.ResourceNotFoundException;
import com.example.profileservice.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MentorEvaluationServiceTest {

    @Mock
    private EvaluationTemplateRepository templateRepository;
    @Mock
    private EvaluationCriteriaRepository criteriaRepository;
    @Mock
    private EvaluationRepository evaluationRepository;
    @Mock
    private CandidateProfileRepository profileRepository;
    @Mock
    private SkillEvidenceRepository skillEvidenceRepository;
    @Mock
    private SkillRecomputeService skillRecomputeService;
    @Mock
    private SkillRepository skillRepository;
    @Mock
    private EvaluationScoreRepository scoreRepository;
    @Mock
    private ProfileNotificationClient notificationClient;

    @InjectMocks
    private MentorEvaluationService service;

    private UUID mentor1Id;
    private UUID mentor2Id;
    private UUID candidateId;
    private UUID hrId;
    private UUID templateId;
    private UUID criterionJavaId;
    private UUID criterionSqlId;
    private Skill javaSkill;
    private Skill sqlSkill;
    private EvaluationCriteria criterionJava;
    private EvaluationCriteria criterionSql;
    private EvaluationTemplate template;

    @BeforeEach
    void setUp() {
        mentor1Id = UUID.randomUUID();
        mentor2Id = UUID.randomUUID();
        candidateId = UUID.randomUUID();
        hrId = UUID.randomUUID();
        templateId = UUID.randomUUID();
        criterionJavaId = UUID.randomUUID();
        criterionSqlId = UUID.randomUUID();

        javaSkill = Skill.builder().id(UUID.randomUUID()).code("JAVA").name("Java").group("BACKEND").active(true).build();
        sqlSkill = Skill.builder().id(UUID.randomUUID()).code("SQL").name("SQL").group("DATABASE").active(true).build();

        template = EvaluationTemplate.builder()
                .id(templateId)
                .name("Java Backend – Thực tập")
                .position("Java Backend")
                .context("INTERNSHIP")
                .active(true)
                .createdAt(OffsetDateTime.now())
                .updatedAt(OffsetDateTime.now())
                .build();

        criterionJava = EvaluationCriteria.builder()
                .id(criterionJavaId)
                .template(template)
                .skill(javaSkill)
                .description("OOP & Spring")
                .weight(BigDecimal.valueOf(50))
                .minScore((short) 0)
                .required(true)
                .createdAt(OffsetDateTime.now())
                .build();

        criterionSql = EvaluationCriteria.builder()
                .id(criterionSqlId)
                .template(template)
                .skill(sqlSkill)
                .description("Query & Index")
                .weight(BigDecimal.valueOf(50))
                .minScore((short) 0)
                .required(true)
                .createdAt(OffsetDateTime.now().plusSeconds(1))
                .build();

        template.setCriteria(List.of(criterionJava, criterionSql));

        ReflectionTestUtils.setField(service, "skillRepository", skillRepository);
        ReflectionTestUtils.setField(service, "scoreRepository", scoreRepository);
        ReflectionTestUtils.setField(service, "notificationClient", notificationClient);
    }

    @Test
    void submitMissingCriterionScoreThrows400() {
        UUID evalId = UUID.randomUUID();
        Evaluation evaluation = Evaluation.builder()
                .id(evalId)
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .status(Evaluation.STATUS_DRAFT)
                .scores(new ArrayList<>())
                .build();
        evaluation.getScores().add(EvaluationScore.builder()
                .id(new EvaluationScoreId(evalId, criterionJavaId))
                .evaluation(evaluation)
                .criterion(criterionJava)
                .score((short) 85)
                .build());

        when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(evaluation));
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(template));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.submitEvaluation(mentor1Id, evalId));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(skillEvidenceRepository, never()).save(any());
        verify(skillRecomputeService, never()).recomputeSkills(any(UUID.class), anyList());
    }

    @Test
    void submitAllCriteriaCreatesVerifiedMentorEvidenceAndRecomputesSkills() {
        UUID evalId = UUID.randomUUID();
        Evaluation evaluation = Evaluation.builder()
                .id(evalId)
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .status(Evaluation.STATUS_DRAFT)
                .scores(new ArrayList<>())
                .build();
        evaluation.getScores().add(EvaluationScore.builder()
                .id(new EvaluationScoreId(evalId, criterionJavaId))
                .evaluation(evaluation)
                .criterion(criterionJava)
                .score((short) 90)
                .comment("Code sạch")
                .build());
        evaluation.getScores().add(EvaluationScore.builder()
                .id(new EvaluationScoreId(evalId, criterionSqlId))
                .evaluation(evaluation)
                .criterion(criterionSql)
                .score((short) 80)
                .comment("Viết JOIN tốt")
                .build());

        when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(evaluation));
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(template));
        when(evaluationRepository.save(any(Evaluation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(skillEvidenceRepository.findByUserIdAndSkillIdAndSourceAndSourceRef(any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        when(skillEvidenceRepository.save(any(SkillEvidence.class))).thenAnswer(inv -> inv.getArgument(0));

        EvaluationDetailResponse result = service.submitEvaluation(mentor1Id, evalId);

        assertEquals(Evaluation.STATUS_SUBMITTED, result.status());
        assertNotNull(result.submittedAt());

        ArgumentCaptor<SkillEvidence> evidenceCaptor = ArgumentCaptor.forClass(SkillEvidence.class);
        verify(skillEvidenceRepository, times(2)).save(evidenceCaptor.capture());
        for (SkillEvidence ev : evidenceCaptor.getAllValues()) {
            assertEquals("MENTOR", ev.getSource());
            assertTrue(ev.isVerified());
            assertEquals(evalId.toString(), ev.getSourceRef());
            assertEquals(candidateId, ev.getUserId());
        }

        verify(skillRecomputeService, times(1)).recomputeSkills(candidateId, List.of());
    }

    @Test
    void updateSubmittedEvaluationThrows409() {
        UUID evalId = UUID.randomUUID();
        Evaluation evaluation = Evaluation.builder()
                .id(evalId)
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .status(Evaluation.STATUS_SUBMITTED)
                .build();

        when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(evaluation));

        assertThrows(
                ConflictException.class,
                () -> service.updateEvaluation(mentor1Id, evalId, new UpdateEvaluationRequest("Sửa", List.of())));
    }

    @Test
    void otherMentorUpdatingEvaluationThrows404() {
        UUID evalId = UUID.randomUUID();
        Evaluation evaluation = Evaluation.builder()
                .id(evalId)
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .status(Evaluation.STATUS_DRAFT)
                .build();

        when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(evaluation));

        assertThrows(
                ResourceNotFoundException.class,
                () -> service.updateEvaluation(mentor2Id, evalId, new UpdateEvaluationRequest("Sửa trộm", List.of())));
    }

    @Test
    void getProfileEvaluationsEnforcesCandidateAndPublicHrAccess() {
        UUID evalId = UUID.randomUUID();
        Evaluation submittedEval = Evaluation.builder()
                .id(evalId)
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .status(Evaluation.STATUS_SUBMITTED)
                .submittedAt(OffsetDateTime.now())
                .scores(List.of())
                .build();

        when(evaluationRepository.findDetailedByUserIdAndStatus(candidateId, Evaluation.STATUS_SUBMITTED))
                .thenReturn(List.of(submittedEval));

        // Candidate views own evaluations
        List<EvaluationDetailResponse> ownResult = service.getProfileEvaluations(candidateId, candidateId, "CANDIDATE");
        assertEquals(1, ownResult.size());
        assertEquals("Java Backend – Thực tập", ownResult.get(0).templateName());

        // HR views PUBLIC profile -> allowed
        CandidateProfile publicProfile = CandidateProfile.builder()
                .userId(candidateId)
                .visibility(Visibility.PUBLIC)
                .build();
        when(profileRepository.findById(candidateId)).thenReturn(Optional.of(publicProfile));
        List<EvaluationDetailResponse> hrPublicResult = service.getProfileEvaluations(candidateId, hrId, "HR");
        assertEquals(1, hrPublicResult.size());

        // HR views PRIVATE profile -> 403 Forbidden
        CandidateProfile privateProfile = CandidateProfile.builder()
                .userId(candidateId)
                .visibility(Visibility.PRIVATE)
                .build();
        when(profileRepository.findById(candidateId)).thenReturn(Optional.of(privateProfile));
        assertThrows(
                AccessDeniedException.class,
                () -> service.getProfileEvaluations(candidateId, hrId, "HR"));
    }

    @Test
    void getTemplatesFiltersByContextAndPosition() {
        EvaluationTemplate interviewTemplate = EvaluationTemplate.builder()
                .id(UUID.randomUUID())
                .name("Phỏng vấn kỹ thuật chung")
                .position(null)
                .context("INTERVIEW")
                .active(true)
                .criteria(List.of())
                .build();

        when(templateRepository.findAllActiveWithCriteriaOrderByNameAsc())
                .thenReturn(List.of(template, interviewTemplate));

        List<EvaluationTemplateDto> internOnly = service.getTemplates("Java Backend", "INTERNSHIP");
        assertEquals(1, internOnly.size());
        assertEquals("Java Backend – Thực tập", internOnly.get(0).name());

        List<EvaluationTemplateDto> interviewOnly = service.getTemplates(null, "INTERVIEW");
        assertEquals(1, interviewOnly.size());
        assertEquals("Phỏng vấn kỹ thuật chung", interviewOnly.get(0).name());
    }

    @Test
    void createEvaluationWithAllowDuplicateCreatesNewPeriodDraftAndComputesWeightedAverage() {
        criterionJava.setCategory("Kiến thức chuyên môn");
        criterionSql.setCategory("Kiến thức chuyên môn");
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(template));
        when(evaluationRepository.save(any(Evaluation.class))).thenAnswer(inv -> {
            Evaluation ev = inv.getArgument(0);
            if (ev.getId() == null) {
                ev.setId(UUID.randomUUID());
            }
            return ev;
        });

        CreateEvaluationRequest req = new CreateEvaluationRequest(
                templateId,
                candidateId,
                "INTERNSHIP",
                "IOC-2026-B1",
                null,
                "Tiến bộ rõ rệt giữa kỳ",
                List.of(
                        new ScoreInput(criterionJavaId, (short) 90, "Tốt"),
                        new ScoreInput(criterionSqlId, (short) 80, "Khá")
                ),
                "Đánh giá giữa kỳ",
                true
        );

        EvaluationDetailResponse created = service.createEvaluation(mentor1Id, req);

        assertEquals(Evaluation.STATUS_DRAFT, created.status());
        assertEquals("Đánh giá giữa kỳ", created.periodLabel());
        assertEquals(85.0, created.averageScore());
        assertEquals("Kiến thức chuyên môn", created.scores().get(0).category());
        verify(evaluationRepository, never())
                .findFirstByMentorIdAndUserIdAndContextAndBatchIdOrderByUpdatedAtDesc(any(), any(), any(), any());
    }

    @Test
    void updateEvaluation_shouldAllowSwitchingTemplateWhileDraftAndClearOldScores() {
        UUID evalId = UUID.randomUUID();
        UUID nextTemplateId = UUID.randomUUID();
        EvaluationTemplate nextTemplate = EvaluationTemplate.builder()
                .id(nextTemplateId)
                .name("Soft Skill – Thực tập")
                .context("INTERNSHIP")
                .active(true)
                .criteria(new ArrayList<>())
                .build();

        Evaluation draft = Evaluation.builder()
                .id(evalId)
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .status(Evaluation.STATUS_DRAFT)
                .scores(new ArrayList<>(List.of(
                        EvaluationScore.builder()
                                .id(new EvaluationScoreId(evalId, criterionJavaId))
                                .criterion(criterionJava)
                                .score((short) 80)
                                .build()
                )))
                .build();

        when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(draft));
        when(templateRepository.findWithCriteriaById(nextTemplateId)).thenReturn(Optional.of(nextTemplate));
        when(evaluationRepository.saveAndFlush(any(Evaluation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(evaluationRepository.save(any(Evaluation.class))).thenAnswer(inv -> inv.getArgument(0));

        EvaluationDetailResponse updated = service.updateEvaluation(
                mentor1Id,
                evalId,
                new UpdateEvaluationRequest(nextTemplateId, "Chuyển sang mẫu mềm", List.of(), "Đánh giá giữa kỳ")
        );

        assertEquals(nextTemplateId, updated.templateId());
        assertEquals("Soft Skill – Thực tập", updated.templateName());
        assertTrue(updated.scores().isEmpty());
        verify(evaluationRepository).saveAndFlush(draft);
    }

    @Test
    void submitEvaluation_shouldSendInAppNotificationToCandidate() {
        UUID evalId = UUID.randomUUID();
        template.setCriteria(new ArrayList<>(List.of(criterionJava)));
        Evaluation draft = Evaluation.builder()
                .id(evalId)
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .periodLabel("Đánh giá cuối kỳ")
                .status(Evaluation.STATUS_DRAFT)
                .scores(new ArrayList<>(List.of(
                        EvaluationScore.builder()
                                .id(new EvaluationScoreId(evalId, criterionJavaId))
                                .criterion(criterionJava)
                                .score((short) 90)
                                .build()
                )))
                .build();

        when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(draft));
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(template));
        when(evaluationRepository.save(any(Evaluation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(skillEvidenceRepository.findByUserIdAndSkillIdAndSourceAndSourceRef(any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        when(skillEvidenceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        EvaluationDetailResponse submitted = service.submitEvaluation(mentor1Id, evalId);

        assertEquals(Evaluation.STATUS_SUBMITTED, submitted.status());
        verify(notificationClient).sendMentorEvaluationSubmitted(
                eq(candidateId),
                eq(evalId),
                any(),
                eq("Java Backend – Thực tập"),
                eq("Đánh giá cuối kỳ"),
                eq(90.0),
                eq("INTERNSHIP")
        );
    }

    @Test
    void addCriterionToTemplate_shouldCreateCustomSkillAndCriterionWhenNameProvided() {
        EvaluationTemplate emptyTemplate = EvaluationTemplate.builder()
                .id(templateId)
                .name("Mẫu phiếu đánh giá Soft Skill")
                .context("INTERNSHIP")
                .active(true)
                .criteria(new ArrayList<>())
                .build();
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(emptyTemplate));
        when(skillRepository.findByActiveTrue()).thenReturn(List.of(javaSkill));
        when(skillRepository.existsByCode(any())).thenReturn(false);
        when(skillRepository.save(any(Skill.class))).thenAnswer(inv -> {
            Skill s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });
        when(criteriaRepository.existsByTemplateIdAndSkillId(eq(templateId), any())).thenReturn(false);
        when(criteriaRepository.save(any(EvaluationCriteria.class))).thenAnswer(inv -> {
            EvaluationCriteria c = inv.getArgument(0);
            c.setId(UUID.randomUUID());
            return c;
        });

        EvaluationCriteriaDto created = service.addCriterionToTemplate(
                mentor1Id,
                templateId,
                new AddCriterionRequest(null, "Giao tiếp & Thuyết trình", "Kỹ năng mềm", "Trình bày rõ ràng", BigDecimal.valueOf(25), (short) 0, true)
        );

        assertEquals("Giao tiếp & Thuyết trình", created.skillName());
        assertEquals("Kỹ năng mềm", created.category());
        assertEquals(BigDecimal.valueOf(25), created.weight());
    }
}
