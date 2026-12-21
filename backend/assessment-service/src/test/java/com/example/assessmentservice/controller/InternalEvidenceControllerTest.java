package com.example.assessmentservice.controller;

import com.example.assessmentservice.entity.Evaluation;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.repository.EvaluationRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.service.SkillRecomputeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InternalEvidenceControllerTest {

    private static final String INTERNAL_TOKEN = "test-internal-token";

    @Mock private SkillRecomputeService recomputeService;
    @Mock private SkillRepository skillRepo;
    @Mock private SkillMappingRepository mappingRepo;
    @Mock private SkillEvidenceRepository skillEvidenceRepository;
    @Mock private EvaluationRepository evaluationRepository;

    private InternalEvidenceController controller;

    @BeforeEach
    void setUp() {
        controller = new InternalEvidenceController(recomputeService, skillRepo, mappingRepo);
        ReflectionTestUtils.setField(controller, "internalServiceToken", INTERNAL_TOKEN);
        ReflectionTestUtils.setField(controller, "skillEvidenceRepository", skillEvidenceRepository);
        ReflectionTestUtils.setField(controller, "evaluationRepository", evaluationRepository);
    }

    @Test
    void mentorResolveEvidence_failsClosedWhenMentorOwnerCannotBeResolved() {
        UUID evidenceId = UUID.randomUUID();
        UUID mentorId = UUID.randomUUID();

        // Missing sourceRef
        SkillEvidence missingRef = SkillEvidence.builder()
                .id(evidenceId)
                .userId(UUID.randomUUID())
                .source("MENTOR")
                .sourceRef(null)
                .score((short) 70)
                .verified(true)
                .build();
        when(skillEvidenceRepository.findByIdWithSkill(evidenceId)).thenReturn(Optional.of(missingRef));

        ResponseStatusException ex1 = assertThrows(ResponseStatusException.class, () ->
                controller.mentorResolveEvidence(INTERNAL_TOKEN, evidenceId,
                        new InternalEvidenceController.MentorResolveEvidenceRequest(mentorId, "Sửa điểm", (short) 80, null, true)));
        assertEquals(HttpStatus.FORBIDDEN, ex1.getStatusCode());

        // Malformed UUID sourceRef
        missingRef.setSourceRef("not-a-uuid");
        ResponseStatusException ex2 = assertThrows(ResponseStatusException.class, () ->
                controller.mentorResolveEvidence(INTERNAL_TOKEN, evidenceId,
                        new InternalEvidenceController.MentorResolveEvidenceRequest(mentorId, "Sửa điểm", (short) 80, null, true)));
        assertEquals(HttpStatus.FORBIDDEN, ex2.getStatusCode());

        // Missing Evaluation row
        UUID evalId = UUID.randomUUID();
        missingRef.setSourceRef(evalId.toString());
        when(evaluationRepository.findById(evalId)).thenReturn(Optional.empty());
        ResponseStatusException ex3 = assertThrows(ResponseStatusException.class, () ->
                controller.mentorResolveEvidence(INTERNAL_TOKEN, evidenceId,
                        new InternalEvidenceController.MentorResolveEvidenceRequest(mentorId, "Sửa điểm", (short) 80, null, true)));
        assertEquals(HttpStatus.FORBIDDEN, ex3.getStatusCode());

        // Different Mentor owner
        when(evaluationRepository.findById(evalId)).thenReturn(Optional.of(
                Evaluation.builder().id(evalId).mentorId(UUID.randomUUID()).build()));
        ResponseStatusException ex4 = assertThrows(ResponseStatusException.class, () ->
                controller.mentorResolveEvidence(INTERNAL_TOKEN, evidenceId,
                        new InternalEvidenceController.MentorResolveEvidenceRequest(mentorId, "Sửa điểm", (short) 80, null, true)));
        assertEquals(HttpStatus.FORBIDDEN, ex4.getStatusCode());

        verify(skillEvidenceRepository, never()).save(any());
    }

    @Test
    void addLmsEvidence_validatesScoreRangeAndCourseIdLength_andIgnoresConcurrentMappingRace() {
        UUID userId = UUID.randomUUID();

        var negativeScore = new InternalEvidenceController.LmsEvidenceRequest();
        negativeScore.setUserId(userId);
        negativeScore.setCourseId("COURSE-1");
        negativeScore.setScore((short) -1);
        assertEquals(HttpStatus.BAD_REQUEST, controller.addLmsEvidence(INTERNAL_TOKEN, negativeScore).getStatusCode());

        var overScore = new InternalEvidenceController.LmsEvidenceRequest();
        overScore.setUserId(userId);
        overScore.setCourseId("COURSE-1");
        overScore.setScore((short) 101);
        assertEquals(HttpStatus.BAD_REQUEST, controller.addLmsEvidence(INTERNAL_TOKEN, overScore).getStatusCode());

        var blankCourseId = new InternalEvidenceController.LmsEvidenceRequest();
        blankCourseId.setUserId(userId);
        blankCourseId.setCourseId("   ");
        blankCourseId.setScore((short) 80);
        assertEquals(HttpStatus.BAD_REQUEST, controller.addLmsEvidence(INTERNAL_TOKEN, blankCourseId).getStatusCode());

        var tooLongCourseId = new InternalEvidenceController.LmsEvidenceRequest();
        tooLongCourseId.setUserId(userId);
        tooLongCourseId.setCourseId("C".repeat(51));
        tooLongCourseId.setScore((short) 80);
        assertEquals(HttpStatus.BAD_REQUEST, controller.addLmsEvidence(INTERNAL_TOKEN, tooLongCourseId).getStatusCode());

        // Valid request with concurrent mapping duplicate race succeeds idempotently
        Skill javaSkill = Skill.builder().id(UUID.randomUUID()).code("JAVA_CORE").name("Java Core").group("BACKEND").active(true).build();
        when(skillRepo.findByCode("JAVA_CORE")).thenReturn(Optional.of(javaSkill));
        when(mappingRepo.findBySourceAndSourceCode("LMS", "JAVA-101")).thenReturn(List.of());
        when(mappingRepo.save(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        var valid = new InternalEvidenceController.LmsEvidenceRequest();
        valid.setUserId(userId);
        valid.setCourseId(" JAVA-101 ");
        valid.setCourseName("Java Core Foundation");
        valid.setSkillCode("JAVA");
        valid.setScore((short) 100);
        assertEquals(HttpStatus.OK, controller.addLmsEvidence(INTERNAL_TOKEN, valid).getStatusCode());
        verify(recomputeService).recomputeSkills(eq(userId), argThat(list ->
                list.size() == 1 && "JAVA-101".equals(list.get(0).sourceCode())));
    }
}

