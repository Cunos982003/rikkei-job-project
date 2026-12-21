package com.example.assessmentservice.service;

import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.repository.EvaluationCriteriaRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminSkillServiceTest {

    @Mock
    private SkillRepository skillRepository;
    @Mock
    private SkillEvidenceRepository skillEvidenceRepository;
    @Mock
    private EvaluationCriteriaRepository evaluationCriteriaRepository;
    @Mock
    private AdminChangeLogService changeLogService;
    @Mock
    private JdbcTemplate jdbcTemplate;

    @InjectMocks
    private AdminSkillService service;

    @Test
    void createSkill_checksDuplicateCodeCaseInsensitively() {
        when(skillRepository.existsByCodeIgnoreCase("JAVA_CORE")).thenReturn(true);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.createSkill("  java_core ", "Java Core", "Backend", UUID.randomUUID())
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(skillRepository, never()).save(any());
    }

    @Test
    void deactivateSkill_softDeactivatesWhenReferencedInOtherFkTables() {
        UUID skillId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        Skill skill = Skill.builder().id(skillId).code("JAVA").name("Java").group("Backend").active(true).build();
        service.setJdbcTemplate(jdbcTemplate);

        when(skillRepository.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillEvidenceRepository.countBySkillId(skillId)).thenReturn(0L);
        when(evaluationCriteriaRepository.countBySkillId(skillId)).thenReturn(0L);
        when(jdbcTemplate.queryForObject(anyString(), eq(Boolean.class),
                eq(skillId), eq(skillId), eq(skillId), eq(skillId), eq(skillId), eq(skillId)))
                .thenReturn(Boolean.TRUE);

        service.deactivateSkill(skillId, adminId);

        assertFalse(skill.getActive());
        verify(skillRepository).save(skill);
        verify(skillRepository, never()).delete(any());
    }
}

