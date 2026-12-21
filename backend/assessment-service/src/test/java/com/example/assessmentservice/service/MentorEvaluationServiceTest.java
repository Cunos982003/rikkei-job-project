package com.example.assessmentservice.service;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.client.ProfileServiceClient.CandidateSummary;
import com.example.assessmentservice.dto.EvaluationTemplateDto;
import com.example.assessmentservice.dto.MentorEvaluationDto.*;
import com.example.assessmentservice.entity.*;
import com.example.assessmentservice.exception.ConflictException;
import com.example.assessmentservice.exception.ResourceNotFoundException;
import com.example.assessmentservice.repository.*;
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
    private ProfileServiceClient profileServiceClient;
    @Mock
    private SkillEvidenceRepository skillEvidenceRepository;
    @Mock
    private SkillRecomputeService skillRecomputeService;
    @Mock
    private AssessmentNotificationClient notificationClient;
    @Mock
    private MentorJdEvaluationService mentorJdEvaluationService;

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

        ReflectionTestUtils.setField(service, "notificationClient", notificationClient);
        service.setMentorJdEvaluationService(mentorJdEvaluationService);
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

        when(evaluationRepository.findByIdForUpdate(evalId)).thenReturn(Optional.of(evaluation));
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

        when(evaluationRepository.findByIdForUpdate(evalId)).thenReturn(Optional.of(evaluation));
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

        when(evaluationRepository.findByIdForUpdate(evalId)).thenReturn(Optional.of(evaluation));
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

        when(evaluationRepository.findByIdForUpdate(evalId)).thenReturn(Optional.of(evaluation));
        lenient().when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(evaluation));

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

        List<EvaluationDetailResponse> ownResult = service.getProfileEvaluations(candidateId, candidateId, "CANDIDATE");
        assertEquals(1, ownResult.size());
        assertEquals("Java Backend – Thực tập", ownResult.get(0).templateName());

        when(profileServiceClient.getCandidateSummary(candidateId))
                .thenReturn(Optional.of(new CandidateSummary(candidateId, "Candidate", "c@test.com", null, "PUBLIC")));
        List<EvaluationDetailResponse> hrPublicResult = service.getProfileEvaluations(candidateId, hrId, "HR");
        assertEquals(1, hrPublicResult.size());

        when(profileServiceClient.getCandidateSummary(candidateId))
                .thenReturn(Optional.of(new CandidateSummary(candidateId, "Candidate", "c@test.com", null, "PRIVATE")));
        assertThrows(
                AccessDeniedException.class,
                () -> service.getProfileEvaluations(candidateId, hrId, "HR"));
    }

    @Test
    void getTemplatesFiltersByContextPositionAndExcludesEmptyTemplates() {
        EvaluationTemplate interviewTemplate = EvaluationTemplate.builder()
                .id(UUID.randomUUID())
                .name("Phỏng vấn kỹ thuật chung")
                .position(null)
                .context("INTERVIEW")
                .active(true)
                .criteria(List.of(criterionJava))
                .build();
        EvaluationTemplate emptyTemplate = EvaluationTemplate.builder()
                .id(UUID.randomUUID())
                .name("Mẫu rỗng chưa cấu hình")
                .position(null)
                .context("INTERNSHIP")
                .active(true)
                .criteria(List.of())
                .build();

        when(templateRepository.findAllActiveWithCriteriaOrderByNameAsc())
                .thenReturn(List.of(template, interviewTemplate, emptyTemplate));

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

        EvaluationDetailResponse created = service.createEvaluation(mentor1Id, "mentor1@test.com", "MENTOR", req);

        assertEquals(Evaluation.STATUS_DRAFT, created.status());
        assertEquals("Đánh giá giữa kỳ", created.periodLabel());
        assertEquals(85.0, created.averageScore());
        assertEquals("Kiến thức chuyên môn", created.scores().get(0).category());
        verify(mentorJdEvaluationService).enforceMentorCanEvaluateTemplate(
                mentor1Id, "mentor1@test.com", "MENTOR", candidateId, "INTERNSHIP", null);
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
                .criteria(new ArrayList<>(List.of(criterionSql)))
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

        when(evaluationRepository.findByIdForUpdate(evalId)).thenReturn(Optional.of(draft));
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

        when(evaluationRepository.findByIdForUpdate(evalId)).thenReturn(Optional.of(draft));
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
    void createEvaluationTemplate_failsClosedWhenUnassignedOrGuardMissing() {
        CreateEvaluationRequest req = new CreateEvaluationRequest(
                templateId, candidateId, "INTERNSHIP", "IOC-2026-B1", null, "Nhận xét", List.of(), "Đợt 1", false
        );

        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Không được phân công"))
                .when(mentorJdEvaluationService)
                .enforceMentorCanEvaluateTemplate(mentor2Id, "mentor2@test.com", "MENTOR", candidateId, "INTERNSHIP", null);

        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class, () ->
                service.createEvaluation(mentor2Id, "mentor2@test.com", "MENTOR", req));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());
        verify(evaluationRepository, never()).save(any());

        service.setMentorJdEvaluationService(null);
        ResponseStatusException unavailable = assertThrows(ResponseStatusException.class, () ->
                service.createEvaluation(mentor2Id, "mentor2@test.com", "MENTOR", req));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, unavailable.getStatusCode());
    }

    @Test
    void submitEvaluation_rechecksMentorAssignmentWhenRoleIsMentor() {
        UUID evalId = UUID.randomUUID();
        Evaluation draft = Evaluation.builder()
                .id(evalId)
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .status(Evaluation.STATUS_DRAFT)
                .scores(new ArrayList<>())
                .build();

        when(evaluationRepository.findByIdForUpdate(evalId)).thenReturn(Optional.of(draft));
        when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(draft));
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Đã thu hồi phân công"))
                .when(mentorJdEvaluationService)
                .enforceMentorCanEvaluateTemplate(mentor1Id, "mentor1@test.com", "MENTOR", candidateId, "INTERNSHIP", null);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                service.submitEvaluation(mentor1Id, "mentor1@test.com", "MENTOR", evalId));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        verify(skillEvidenceRepository, never()).save(any());
    }

    @Test
    void getProfileEvaluations_blocksUnassignedMentorAndHidesOtherMentorsInterviewEval() {
        when(mentorJdEvaluationService.canMentorReadCandidateEvaluations(mentor2Id, "m2@test.com", candidateId))
                .thenReturn(false);
        assertThrows(AccessDeniedException.class, () ->
                service.getProfileEvaluations(candidateId, mentor2Id, "MENTOR", "m2@test.com"));

        Evaluation ownInterview = Evaluation.builder()
                .id(UUID.randomUUID())
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context(Evaluation.CONTEXT_INTERVIEW)
                .status(Evaluation.STATUS_SUBMITTED)
                .scores(List.of())
                .build();
        Evaluation otherInterview = Evaluation.builder()
                .id(UUID.randomUUID())
                .template(template)
                .userId(candidateId)
                .mentorId(mentor2Id)
                .context(Evaluation.CONTEXT_INTERVIEW)
                .status(Evaluation.STATUS_SUBMITTED)
                .scores(List.of())
                .build();
        Evaluation otherInternship = Evaluation.builder()
                .id(UUID.randomUUID())
                .template(template)
                .userId(candidateId)
                .mentorId(mentor2Id)
                .context(Evaluation.CONTEXT_INTERNSHIP)
                .status(Evaluation.STATUS_SUBMITTED)
                .scores(List.of())
                .build();

        when(mentorJdEvaluationService.canMentorReadCandidateEvaluations(mentor1Id, "m1@test.com", candidateId))
                .thenReturn(true);
        when(evaluationRepository.findDetailedByUserIdAndStatus(candidateId, Evaluation.STATUS_SUBMITTED))
                .thenReturn(List.of(ownInterview, otherInterview, otherInternship));

        List<EvaluationDetailResponse> visible = service.getProfileEvaluations(candidateId, mentor1Id, "MENTOR", "m1@test.com");
        assertEquals(2, visible.size());
        assertTrue(visible.stream().noneMatch(e -> e.id().equals(otherInterview.getId())));
    }

    @Test
    void submitEvaluation_acquiresPessimisticLockAndRejectsAlreadySubmitted() {
        UUID evalId = UUID.randomUUID();
        Evaluation submitted = Evaluation.builder()
                .id(evalId)
                .template(template)
                .userId(candidateId)
                .mentorId(mentor1Id)
                .context("INTERNSHIP")
                .status(Evaluation.STATUS_SUBMITTED)
                .scores(new ArrayList<>())
                .build();

        when(evaluationRepository.findByIdForUpdate(evalId)).thenReturn(Optional.of(submitted));
        when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(submitted));

        assertThrows(ConflictException.class, () -> service.submitEvaluation(mentor1Id, evalId));
        verify(evaluationRepository).findByIdForUpdate(evalId);
        verify(skillEvidenceRepository, never()).save(any());
    }
}
