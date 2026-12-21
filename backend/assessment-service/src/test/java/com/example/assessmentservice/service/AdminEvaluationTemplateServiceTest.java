package com.example.assessmentservice.service;

import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.repository.EvaluationCriteriaRepository;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.EvaluationScoreRepository;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SelfAssessmentRepository;
import com.example.assessmentservice.repository.SkillRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminEvaluationTemplateServiceTest {

    @Mock
    private EvaluationTemplateRepository templateRepository;
    @Mock
    private EvaluationCriteriaRepository criteriaRepository;
    @Mock
    private SkillRepository skillRepository;
    @Mock
    private AdminChangeLogService changeLogService;
    @Mock
    private EvaluationRepository evaluationRepository;
    @Mock
    private EvaluationScoreRepository scoreRepository;
    @Mock
    private SelfAssessmentRepository selfAssessmentRepository;

    @InjectMocks
    private AdminEvaluationTemplateService service;

    private UUID adminId;
    private UUID staffId;
    private UUID templateId;
    private UUID skillId;
    private Skill skill;

    @BeforeEach
    void setUp() {
        adminId = UUID.randomUUID();
        staffId = UUID.randomUUID();
        templateId = UUID.randomUUID();
        skillId = UUID.randomUUID();
        skill = Skill.builder()
                .id(skillId)
                .code("TEAMWORK")
                .name("Làm việc nhóm")
                .group("SOFT_SKILL")
                .active(true)
                .build();

        ReflectionTestUtils.setField(service, "evaluationRepository", evaluationRepository);
        ReflectionTestUtils.setField(service, "scoreRepository", scoreRepository);
        ReflectionTestUtils.setField(service, "selfAssessmentRepository", selfAssessmentRepository);
    }

    @Test
    void createTemplate_supportsContextPositionActiveAndAuditLog() {
        when(templateRepository.save(any(EvaluationTemplate.class))).thenAnswer(inv -> {
            EvaluationTemplate t = inv.getArgument(0);
            t.setId(templateId);
            return t;
        });

        EvaluationTemplate saved = service.createTemplate(
                "Soft Skill – Thực tập IOC",
                "Đánh giá kỹ năng mềm",
                "All Positions",
                "INTERNSHIP",
                false,
                staffId
        );

        assertEquals("Soft Skill – Thực tập IOC", saved.getName());
        assertEquals("INTERNSHIP", saved.getContext());
        assertEquals("All Positions", saved.getPosition());
        assertEquals(Boolean.FALSE, saved.getActive());
        assertEquals(staffId, saved.getCreatedBy());
        verify(changeLogService).logChange(eq("TEMPLATE"), eq(templateId), eq("create"), isNull(), anyString(), eq(staffId));
    }

    @Test
    void addCriteria_savesCategoryAndDescription() {
        EvaluationTemplate tpl = EvaluationTemplate.builder()
                .id(templateId)
                .name("Soft Skill")
                .context("INTERNSHIP")
                .active(true)
                .criteria(new ArrayList<>())
                .build();

        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(tpl));
        when(skillRepository.findById(skillId)).thenReturn(Optional.of(skill));
        when(criteriaRepository.existsByTemplateIdAndSkillId(templateId, skillId)).thenReturn(false);
        when(criteriaRepository.save(any(EvaluationCriteria.class))).thenAnswer(inv -> {
            EvaluationCriteria c = inv.getArgument(0);
            c.setId(UUID.randomUUID());
            return c;
        });

        EvaluationCriteria saved = service.addCriteria(
                templateId,
                skillId,
                "Kỹ năng mềm",
                "Phối hợp tốt với nhóm và Mentor",
                BigDecimal.valueOf(25),
                (short) 50,
                true,
                staffId
        );

        assertEquals("Kỹ năng mềm", saved.getCategory());
        assertEquals("Phối hợp tốt với nhóm và Mentor", saved.getDescription());
        assertEquals(BigDecimal.valueOf(25), saved.getWeight());
    }

    @Test
    void setTemplateActive_rejectsActivatingEmptyTemplate() {
        EvaluationTemplate emptyTpl = EvaluationTemplate.builder()
                .id(templateId)
                .name("Empty")
                .context("INTERNSHIP")
                .active(false)
                .criteria(List.of())
                .build();
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(emptyTpl));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.setTemplateActive(templateId, true, adminId)
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void deleteTemplate_blocksStaffFromDeletingSystemOrAdminTemplates() {
        EvaluationTemplate systemTpl = EvaluationTemplate.builder()
                .id(templateId)
                .name("Mẫu hệ thống")
                .context("INTERNSHIP")
                .active(true)
                .createdBy(null)
                .criteria(new ArrayList<>())
                .build();
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(systemTpl));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.deleteTemplate(templateId, staffId, false)
        );
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        verify(templateRepository, never()).delete(any());
    }

    @Test
    void deleteTemplate_allowsStaffToDeleteOwnUnusedTemplate() {
        EvaluationTemplate staffTpl = EvaluationTemplate.builder()
                .id(templateId)
                .name("Mẫu của Staff")
                .context("INTERNSHIP")
                .active(false)
                .createdBy(staffId)
                .criteria(new ArrayList<>())
                .build();
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(staffTpl));
        when(evaluationRepository.existsByTemplateId(templateId)).thenReturn(false);

        service.deleteTemplate(templateId, staffId, false);

        verify(templateRepository).delete(staffTpl);
        verify(changeLogService).logChange(eq("TEMPLATE"), eq(templateId), eq("delete"), anyString(), isNull(), eq(staffId));
    }

    @Test
    void deleteTemplate_returns409WhenAlreadyUsedInEvaluations() {
        EvaluationTemplate usedTpl = EvaluationTemplate.builder()
                .id(templateId)
                .name("Mẫu đang dùng")
                .context("INTERNSHIP")
                .active(true)
                .createdBy(adminId)
                .criteria(new ArrayList<>())
                .build();
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(usedTpl));
        when(evaluationRepository.existsByTemplateId(templateId)).thenReturn(true);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.deleteTemplate(templateId, adminId, true)
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(templateRepository, never()).delete(any());
    }

    @Test
    void deleteCriteria_returns409WhenAlreadyScored() {
        UUID criteriaId = UUID.randomUUID();
        EvaluationTemplate tpl = EvaluationTemplate.builder().id(templateId).name("T").build();
        EvaluationCriteria c = EvaluationCriteria.builder()
                .id(criteriaId)
                .template(tpl)
                .skill(skill)
                .weight(BigDecimal.valueOf(20))
                .minScore((short) 0)
                .required(true)
                .createdAt(OffsetDateTime.now())
                .build();
        when(criteriaRepository.findById(criteriaId)).thenReturn(Optional.of(c));
        when(scoreRepository.existsByCriterionId(criteriaId)).thenReturn(true);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.deleteCriteria(templateId, criteriaId, adminId)
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(criteriaRepository, never()).delete(any());
    }

    @Test
    void createTemplate_startsInactiveBecauseNewTemplateHasNoCriteria() {
        when(templateRepository.save(any(EvaluationTemplate.class))).thenAnswer(inv -> {
            EvaluationTemplate t = inv.getArgument(0);
            t.setId(templateId);
            return t;
        });

        EvaluationTemplate saved = service.createTemplate(
                "Mẫu mới", "Mô tả", "Backend", "INTERNSHIP", true, adminId
        );
        assertEquals(Boolean.FALSE, saved.getActive());
    }

    @Test
    void deleteTemplate_returns409WhenUsedInSelfAssessments() {
        EvaluationTemplate usedTpl = EvaluationTemplate.builder()
                .id(templateId).name("Self").context("INTERNSHIP").active(false).createdBy(adminId).criteria(new ArrayList<>()).build();
        when(templateRepository.findWithCriteriaById(templateId)).thenReturn(Optional.of(usedTpl));
        when(evaluationRepository.existsByTemplateId(templateId)).thenReturn(false);
        when(selfAssessmentRepository.existsByTemplateId(templateId)).thenReturn(true);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.deleteTemplate(templateId, adminId, true)
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(templateRepository, never()).delete(any());
    }

    @Test
    void deleteCriteria_rejectsRemovingLastCriterionOfActiveTemplate() {
        UUID criteriaId = UUID.randomUUID();
        EvaluationTemplate activeTpl = EvaluationTemplate.builder().id(templateId).name("Active").active(true).build();
        EvaluationCriteria c = EvaluationCriteria.builder()
                .id(criteriaId).template(activeTpl).skill(skill).weight(BigDecimal.valueOf(100)).minScore((short) 0).required(true).build();
        when(criteriaRepository.findById(criteriaId)).thenReturn(Optional.of(c));
        when(scoreRepository.existsByCriterionId(criteriaId)).thenReturn(false);
        when(criteriaRepository.countByTemplateId(templateId)).thenReturn(1L);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.deleteCriteria(templateId, criteriaId, adminId)
        );
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(criteriaRepository, never()).delete(any());
    }
}
