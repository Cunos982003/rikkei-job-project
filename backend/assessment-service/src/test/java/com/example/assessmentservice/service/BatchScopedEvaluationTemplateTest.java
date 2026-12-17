package com.example.assessmentservice.service;

import com.example.assessmentservice.dto.EvaluationTemplateDto;
import com.example.assessmentservice.entity.EvaluationCriteria;
import com.example.assessmentservice.entity.EvaluationTemplate;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.repository.EvaluationCriteriaRepository;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.EvaluationScoreRepository;
import com.example.assessmentservice.repository.EvaluationTemplateRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BatchScopedEvaluationTemplateTest {

    @Mock private EvaluationTemplateRepository templateRepository;
    @Mock private EvaluationCriteriaRepository criteriaRepository;
    @Mock private SkillRepository skillRepository;
    @Mock private AdminChangeLogService changeLogService;
    @Mock private EvaluationRepository evaluationRepository;
    @Mock private EvaluationScoreRepository scoreRepository;
    @Mock private com.example.assessmentservice.client.ProfileServiceClient profileServiceClient;
    @Mock private SkillEvidenceRepository skillEvidenceRepository;
    @Mock private SkillRecomputeService skillRecomputeService;

    @Test
    void createTemplate_bindsBatchForInternshipAndClearsBatchForInterview() {
        AdminEvaluationTemplateService adminService = new AdminEvaluationTemplateService(
                templateRepository, criteriaRepository, skillRepository, changeLogService);
        when(templateRepository.save(any(EvaluationTemplate.class))).thenAnswer(inv -> {
            EvaluationTemplate t = inv.getArgument(0);
            if (t.getId() == null) t.setId(UUID.randomUUID());
            return t;
        });

        UUID staffId = UUID.randomUUID();
        EvaluationTemplate iocTemplate = adminService.createTemplate(
                "Java Backend Đợt 1",
                "Khung chấm đợt 1",
                "Java Backend",
                "INTERNSHIP",
                "IOC-2026-B1",
                "Đợt thực tập IOC Mùa Thu 2026",
                false,
                staffId
        );
        assertEquals("IOC-2026-B1", iocTemplate.getBatchId());
        assertEquals("Đợt thực tập IOC Mùa Thu 2026", iocTemplate.getBatchName());

        EvaluationTemplate interviewTemplate = adminService.createTemplate(
                "Phỏng vấn kỹ thuật",
                "Dùng cho phỏng vấn",
                "All",
                "INTERVIEW",
                "IOC-2026-B1",
                "Đợt 1",
                false,
                staffId
        );
        assertNull(interviewTemplate.getBatchId());
        assertNull(interviewTemplate.getBatchName());
    }

    @Test
    void cloneTemplateToBatch_deepCopiesCriteriaIntoTargetBatch() {
        AdminEvaluationTemplateService adminService = new AdminEvaluationTemplateService(
                templateRepository, criteriaRepository, skillRepository, changeLogService);
        UUID sourceId = UUID.randomUUID();
        UUID staffId = UUID.randomUUID();
        Skill javaSkill = Skill.builder().id(UUID.randomUUID()).code("JAVA").name("Java").group("BACKEND").active(true).build();
        Skill sqlSkill = Skill.builder().id(UUID.randomUUID()).code("SQL").name("SQL").group("DATABASE").active(true).build();

        EvaluationTemplate source = EvaluationTemplate.builder()
                .id(sourceId)
                .name("Java Backend – Thực tập")
                .position("Java Backend")
                .context("INTERNSHIP")
                .active(true)
                .criteria(new ArrayList<>())
                .build();
        source.getCriteria().add(EvaluationCriteria.builder()
                .id(UUID.randomUUID()).template(source).skill(javaSkill).category("Kiến thức chuyên môn")
                .weight(new BigDecimal("60")).minScore((short) 70).required(true).createdAt(OffsetDateTime.now()).build());
        source.getCriteria().add(EvaluationCriteria.builder()
                .id(UUID.randomUUID()).template(source).skill(sqlSkill).category("Kiến thức chuyên môn")
                .weight(new BigDecimal("40")).minScore((short) 65).required(true).createdAt(OffsetDateTime.now()).build());

        when(templateRepository.findWithCriteriaById(sourceId)).thenReturn(Optional.of(source));
        when(templateRepository.save(any(EvaluationTemplate.class))).thenAnswer(inv -> {
            EvaluationTemplate t = inv.getArgument(0);
            if (t.getId() == null) t.setId(UUID.randomUUID());
            return t;
        });
        when(criteriaRepository.save(any(EvaluationCriteria.class))).thenAnswer(inv -> inv.getArgument(0));

        EvaluationTemplate cloned = adminService.cloneTemplateToBatch(
                sourceId, "IOC-2026-B2", "Đợt thực tập Mùa Đông 2026", "Java Backend – Đợt 2", staffId);

        assertEquals("IOC-2026-B2", cloned.getBatchId());
        assertEquals("Đợt thực tập Mùa Đông 2026", cloned.getBatchName());
        assertEquals("Java Backend – Đợt 2", cloned.getName());
        assertEquals("INTERNSHIP", cloned.getContext());
        assertTrue(Boolean.TRUE.equals(cloned.getActive()));
        assertEquals(2, cloned.getCriteria().size());
        verify(criteriaRepository, times(2)).save(any(EvaluationCriteria.class));
    }

    @Test
    void mentorEvaluationGetTemplates_prioritizesTargetBatchAndRespectsIncludeGlobal() {
        MentorEvaluationService mentorService = new MentorEvaluationService(
                templateRepository, criteriaRepository, evaluationRepository,
                profileServiceClient, skillEvidenceRepository, skillRecomputeService);

        Skill s = Skill.builder().id(UUID.randomUUID()).code("JAVA").name("Java").active(true).build();
        EvaluationTemplate globalTpl = buildTemplate("A - Mẫu chuẩn chung", null, "INTERNSHIP", s);
        EvaluationTemplate batch1Tpl = buildTemplate("Z - Mẫu riêng Đợt 1", "IOC-2026-B1", "INTERNSHIP", s);
        EvaluationTemplate batch2Tpl = buildTemplate("B - Mẫu riêng Đợt 2", "IOC-2026-B2", "INTERNSHIP", s);

        when(templateRepository.findAllActiveWithCriteriaOrderByNameAsc())
                .thenReturn(List.of(globalTpl, batch2Tpl, batch1Tpl));

        List<EvaluationTemplateDto> withGlobal = mentorService.getTemplates(null, "INTERNSHIP", "IOC-2026-B1", true);
        assertEquals(2, withGlobal.size());
        assertEquals("IOC-2026-B1", withGlobal.get(0).batchId(), "Batch-specific template must appear first");
        assertNull(withGlobal.get(1).batchId(), "Global fallback template should appear second");

        List<EvaluationTemplateDto> batchOnly = mentorService.getTemplates(null, "INTERNSHIP", "IOC-2026-B1", false);
        assertEquals(1, batchOnly.size());
        assertEquals("IOC-2026-B1", batchOnly.get(0).batchId());
    }

    private EvaluationTemplate buildTemplate(String name, String batchId, String context, Skill skill) {
        EvaluationTemplate t = EvaluationTemplate.builder()
                .id(UUID.randomUUID())
                .name(name)
                .batchId(batchId)
                .context(context)
                .active(true)
                .createdAt(OffsetDateTime.now())
                .updatedAt(OffsetDateTime.now())
                .criteria(new ArrayList<>())
                .build();
        t.getCriteria().add(EvaluationCriteria.builder()
                .id(UUID.randomUUID()).template(t).skill(skill)
                .weight(new BigDecimal("100")).minScore((short) 60).required(true)
                .createdAt(OffsetDateTime.now()).build());
        return t;
    }
}
