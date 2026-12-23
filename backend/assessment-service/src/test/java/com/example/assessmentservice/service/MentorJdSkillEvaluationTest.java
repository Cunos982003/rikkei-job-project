package com.example.assessmentservice.service;

import com.example.assessmentservice.client.JobInternalClient;
import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.client.ProfileServiceClient.MentorAssignedCandidateRow;
import com.example.assessmentservice.client.RecruitmentInternalClient;
import com.example.assessmentservice.dto.MentorEvaluationDto.*;
import com.example.assessmentservice.dto.MentorJdEvaluationDtos;
import com.example.assessmentservice.entity.Evaluation;
import com.example.assessmentservice.entity.EvaluationJdSkillScore;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MentorJdSkillEvaluationTest {

    @Mock private EvaluationTemplateRepository templateRepository;
    @Mock private EvaluationCriteriaRepository criteriaRepository;
    @Mock private EvaluationRepository evaluationRepository;
    @Mock private EvaluationJdSkillScoreRepository jdSkillScoreRepository;
    @Mock private ProfileServiceClient profileServiceClient;
    @Mock private JobInternalClient jobInternalClient;
    @Mock private RecruitmentInternalClient recruitmentInternalClient;
    @Mock private SkillEvidenceRepository skillEvidenceRepository;
    @Mock private SkillRecomputeService skillRecomputeService;
    @Mock private SkillRepository skillRepository;
    @Mock private JdbcTemplate jdbcTemplate;

    private CanonicalSkillResolver resolver;
    private MentorEvaluationService evaluationService;
    private MentorJdEvaluationService jdEvaluationService;

    @BeforeEach
    void setUp() {
        resolver = new CanonicalSkillResolver(skillRepository);
        evaluationService = new MentorEvaluationService(
                templateRepository,
                criteriaRepository,
                evaluationRepository,
                profileServiceClient,
                skillEvidenceRepository,
                skillRecomputeService);
        evaluationService.setJdSkillScoreRepository(jdSkillScoreRepository);
        evaluationService.setJobInternalClient(jobInternalClient);
        evaluationService.setCanonicalSkillResolver(resolver);
        evaluationService.setSkillRepository(skillRepository);

        jdEvaluationService = new MentorJdEvaluationService(
                profileServiceClient,
                jobInternalClient,
                recruitmentInternalClient,
                evaluationRepository,
                jdSkillScoreRepository,
                skillRepository,
                resolver,
                evaluationService,
                jdbcTemplate);
        evaluationService.setMentorJdEvaluationService(jdEvaluationService);
    }

    @Test
    void canonicalSkillResolver_mapsCodeAliasAndName() {
        Skill javaSkill = Skill.builder().id(UUID.randomUUID()).code("JAVA_CORE").name("Java Core").group("BACKEND").active(true).build();
        Skill springSkill = Skill.builder().id(UUID.randomUUID()).code("SPRING_BOOT").name("Spring Boot").group("BACKEND").active(true).build();
        List<Skill> catalog = List.of(javaSkill, springSkill);

        assertEquals(javaSkill.getId(), resolver.resolveFromCatalog(catalog, "JAVA_CORE", "JAVA_CORE", "Java Core").orElseThrow().getId());
        assertEquals(javaSkill.getId(), resolver.resolveFromCatalog(catalog, "Java", null, "Java").orElseThrow().getId());
        assertEquals(springSkill.getId(), resolver.resolveFromCatalog(catalog, springSkill.getId().toString(), null, "Spring Boot").orElseThrow().getId());
    }

    @Test
    void getCandidateJdsForMentor_blocksUnassignedCandidateWith403() {
        UUID mentorId = UUID.randomUUID();
        UUID assignedUser = UUID.randomUUID();
        UUID unassignedUser = UUID.randomUUID();

        when(profileServiceClient.getMentorAssignedCandidates(mentorId, "mentor1@rikkeijobs.test"))
                .thenReturn(List.of(new ProfileServiceClient.MentorAssignedCandidateRow(
                        assignedUser, "An", "an@test.com", "K20", List.of("IOC-2026-B1"), List.of(), 1, 3L)));
        when(profileServiceClient.getMentorInternships("mentor1@rikkeijobs.test")).thenReturn(List.of());
        when(jobInternalClient.getMentorEnrolledCandidates(mentorId, "mentor1@rikkeijobs.test")).thenReturn(List.of());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                jdEvaluationService.getCandidateJdsForMentor(mentorId, "mentor1@rikkeijobs.test", "MENTOR", unassignedUser));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    void createJdSkillEvaluation_blocksUnassignedCandidateWith403() {
        UUID mentorId = UUID.randomUUID();
        UUID unassignedUser = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();

        when(profileServiceClient.getMentorAssignedCandidates(mentorId, "mentor1@rikkeijobs.test")).thenReturn(List.of());
        when(profileServiceClient.getMentorInternships("mentor1@rikkeijobs.test")).thenReturn(List.of());
        when(jobInternalClient.getMentorEnrolledCandidates(mentorId, "mentor1@rikkeijobs.test")).thenReturn(List.of());

        CreateEvaluationRequest req = new CreateEvaluationRequest(
                null,
                unassignedUser,
                Evaluation.CONTEXT_INTERNSHIP,
                "IOC-2026-B1",
                null,
                "Nhận xét",
                null,
                "Đợt 1",
                false,
                Evaluation.MODE_JD_SKILL,
                jobId,
                List.of()
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                evaluationService.createEvaluation(mentorId, "mentor1@rikkeijobs.test", "MENTOR", req));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    void getJdEvaluationContext_blocksJobNotBelongingToCandidateWith403() {
        UUID mentorId = UUID.randomUUID();
        UUID assignedUser = UUID.randomUUID();
        UUID unrelatedPrivateJobId = UUID.randomUUID();

        when(profileServiceClient.getMentorAssignedCandidates(mentorId, "mentor1@rikkeijobs.test"))
                .thenReturn(List.of(new ProfileServiceClient.MentorAssignedCandidateRow(
                        assignedUser, "An", "an@test.com", "K20", List.of("IOC-2026-B1"), List.of(), 1, 3L)));
        when(profileServiceClient.getMentorInternships("mentor1@rikkeijobs.test")).thenReturn(List.of());
        when(jobInternalClient.getMentorEnrolledCandidates(mentorId, "mentor1@rikkeijobs.test")).thenReturn(List.of());

        JobInternalClient.JobSkillsDetailRow privateJd = new JobInternalClient.JobSkillsDetailRow(
                unrelatedPrivateJobId, "Other Company Secret JD", "Intern", UUID.randomUUID(), "OtherCorp",
                "PRIVATE", "APPROVED", UUID.randomUUID(), "other@rikkeijobs.test", "Other Mentor",
                "IOC-2026-B2", "Đợt B2", List.of(UUID.randomUUID()),
                List.of(new JobInternalClient.JobSkillItem("JAVA_CORE", "JAVA_CORE", "Java Core", true, 75))
        );
        when(jobInternalClient.getJobSkillsDetail(unrelatedPrivateJobId)).thenReturn(Optional.of(privateJd));
        when(profileServiceClient.getCandidateInternships(assignedUser)).thenReturn(List.of());
        when(recruitmentInternalClient.getCandidatePlacements(assignedUser)).thenReturn(List.of());
        when(jobInternalClient.getCandidateJds(eq(assignedUser), any())).thenReturn(List.of());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                jdEvaluationService.getJdEvaluationContext(
                        mentorId, "mentor1@rikkeijobs.test", "MENTOR", unrelatedPrivateJobId, assignedUser, null));
        assertEquals(403, ex.getStatusCode().value());
    }

    @Test
    void submitJdSkillEvaluation_rejectsMissingSkillAndCreatesVerifiedEvidenceWhenComplete() {
        UUID mentorId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID evalId = UUID.randomUUID();
        Skill javaSkill = Skill.builder().id(UUID.randomUUID()).code("JAVA_CORE").name("Java Core").group("BACKEND").active(true).build();

        Evaluation eval = Evaluation.builder()
                .id(evalId)
                .evaluationMode(Evaluation.MODE_JD_SKILL)
                .userId(userId)
                .mentorId(mentorId)
                .context(Evaluation.CONTEXT_INTERNSHIP)
                .jobId(jobId)
                .jobTitleSnapshot("Java Banking Intern")
                .batchId("IOC-2026-B1")
                .status(Evaluation.STATUS_DRAFT)
                .build();

        JobInternalClient.JobSkillsDetailRow jdDetail = new JobInternalClient.JobSkillsDetailRow(
                jobId, "Java Banking Intern", "Intern", UUID.randomUUID(), "Rikkeisoft",
                "PRIVATE", "APPROVED", mentorId, "mentor1@rikkeijobs.test", "Mentor 1",
                "IOC-2026-B1", "Đợt B1", List.of(userId),
                List.of(
                        new JobInternalClient.JobSkillItem("JAVA_CORE", "JAVA_CORE", "Java Core", true, 75),
                        new JobInternalClient.JobSkillItem("SQL", "SQL", "SQL", true, 70)
                ));

        EvaluationJdSkillScore javaScore = EvaluationJdSkillScore.builder()
                .id(UUID.randomUUID())
                .evaluation(eval)
                .skill(javaSkill)
                .jobSkillRef("JAVA_CORE")
                .skillCode("JAVA_CORE")
                .skillName("Java Core")
                .required(true)
                .minScore((short) 75)
                .weight(BigDecimal.valueOf(2))
                .score((short) 88)
                .build();

        when(evaluationRepository.findByIdForUpdate(evalId)).thenReturn(Optional.of(eval));
        when(evaluationRepository.findDetailedById(evalId)).thenReturn(Optional.of(eval));
        when(jobInternalClient.getJobSkillsDetail(jobId)).thenReturn(Optional.of(jdDetail));

        // 1. Missing SQL -> 400 Bad Request
        when(jdSkillScoreRepository.findDetailedByEvaluationId(evalId)).thenReturn(List.of(javaScore));
        ResponseStatusException missingEx = assertThrows(ResponseStatusException.class, () ->
                evaluationService.submitEvaluation(mentorId, evalId));
        assertEquals(400, missingEx.getStatusCode().value());

        // 2. Complete scores -> SUBMITTED + SkillEvidence + recomputeSkills
        Skill sqlSkill = Skill.builder().id(UUID.randomUUID()).code("SQL").name("SQL").group("DATA").active(true).build();
        EvaluationJdSkillScore sqlScore = EvaluationJdSkillScore.builder()
                .id(UUID.randomUUID())
                .evaluation(eval)
                .skill(sqlSkill)
                .jobSkillRef("SQL")
                .skillCode("SQL")
                .skillName("SQL")
                .required(true)
                .minScore((short) 70)
                .weight(BigDecimal.valueOf(2))
                .score((short) 82)
                .build();
        when(jdSkillScoreRepository.findDetailedByEvaluationId(evalId)).thenReturn(List.of(javaScore, sqlScore));
        when(evaluationRepository.save(any(Evaluation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(skillEvidenceRepository.findByUserIdAndSkillIdAndSourceAndSourceRef(any(), any(), any(), any()))
                .thenReturn(Optional.empty());
        when(skillEvidenceRepository.save(any(SkillEvidence.class))).thenAnswer(inv -> inv.getArgument(0));

        EvaluationDetailResponse result = evaluationService.submitEvaluation(mentorId, evalId);
        assertEquals(Evaluation.STATUS_SUBMITTED, result.status());
        assertEquals(Evaluation.MODE_JD_SKILL, result.evaluationMode());
        assertEquals(85.0, result.averageScore());
        verify(skillEvidenceRepository, times(2)).save(any(SkillEvidence.class));
        verify(skillRecomputeService, times(1)).recomputeSkills(userId, List.of());
    }

    @Test
    void enforceMentorCanEvaluateTemplate_validatesInterviewRoundAssignment() {
        UUID mentorId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID assignedRoundId = UUID.randomUUID();
        UUID otherRoundId = UUID.randomUUID();

        when(recruitmentInternalClient.getMentorInterviewRounds("mentor1@rikkeijobs.test"))
                .thenReturn(List.of(new RecruitmentInternalClient.MentorInterviewRoundItem(
                        assignedRoundId, 1, "Tech Round", "mentor1@rikkeijobs.test",
                        null, null, UUID.randomUUID(), UUID.randomUUID(), candidateId, "cand@test.com"
                )));

        assertDoesNotThrow(() -> jdEvaluationService.enforceMentorCanEvaluateTemplate(
                mentorId, "mentor1@rikkeijobs.test", "MENTOR", candidateId, "INTERVIEW", assignedRoundId));

        ResponseStatusException wrongRound = assertThrows(ResponseStatusException.class, () ->
                jdEvaluationService.enforceMentorCanEvaluateTemplate(
                        mentorId, "mentor1@rikkeijobs.test", "MENTOR", candidateId, "INTERVIEW", otherRoundId));
        assertEquals(403, wrongRound.getStatusCode().value());

        assertTrue(jdEvaluationService.canMentorReadCandidateEvaluations(mentorId, "mentor1@rikkeijobs.test", candidateId));
    }

    @Test
    void getAssignedJdsAndCandidatesForJd_supportsBatchFirstFlowAndEnforcesJdAccess() {
        UUID mentorId = UUID.randomUUID();
        UUID candA = UUID.randomUUID();
        UUID candB = UUID.randomUUID();
        UUID jdBatch1 = UUID.randomUUID();
        UUID jdBatch2 = UUID.randomUUID();
        UUID forbiddenJd = UUID.randomUUID();

        when(profileServiceClient.getMentorAssignedCandidates(mentorId, "mentor1@rikkeijobs.test"))
                .thenReturn(List.of(
                        new MentorAssignedCandidateRow(candA, "Khổng Thị Hà", "candidate30@rikkeijobs.test", "BE-01",
                                List.of("1212"), List.of(jdBatch1), 0, 0L),
                        new MentorAssignedCandidateRow(candB, "La Minh Khang", "candidate31@rikkeijobs.test", "FE-01",
                                List.of("IOC-2026-B2"), List.of(jdBatch2), 0, 0L)
                ));
        when(profileServiceClient.getMentorInternships("mentor1@rikkeijobs.test")).thenReturn(List.of());
        when(jobInternalClient.getMentorEnrolledCandidates(mentorId, "mentor1@rikkeijobs.test")).thenReturn(List.of());
        when(profileServiceClient.getCandidateInternships(candA)).thenReturn(List.of());
        when(profileServiceClient.getCandidateInternships(candB)).thenReturn(List.of());
        when(recruitmentInternalClient.getCandidatePlacements(candA)).thenReturn(List.of());
        when(recruitmentInternalClient.getCandidatePlacements(candB)).thenReturn(List.of());

        when(jobInternalClient.getCandidateJds(candA, Set.of(jdBatch1))).thenReturn(List.of(
                new JobInternalClient.CandidateJobSummaryRow(
                        jdBatch1, "Thực tập sinh Backend", "Backend Intern",
                        UUID.randomUUID(), "Rikkeisoft", "PRIVATE", "APPROVED",
                        mentorId, "mentor1@rikkeijobs.test", "Mentor 1",
                        "1212", "Đợt 1212", 6, List.of()
                )
        ));
        when(jobInternalClient.getCandidateJds(candB, Set.of(jdBatch2))).thenReturn(List.of(
                new JobInternalClient.CandidateJobSummaryRow(
                        jdBatch2, "Thực tập sinh Frontend", "Frontend Intern",
                        UUID.randomUUID(), "Rikkeisoft", "PRIVATE", "APPROVED",
                        mentorId, "mentor1@rikkeijobs.test", "Mentor 1",
                        "IOC-2026-B2", "Đợt B2", 4, List.of()
                )
        ));
        when(evaluationRepository.findDetailedByMentorId(mentorId)).thenReturn(List.of());

        MentorJdEvaluationDtos.MentorAssignedJdsResponse allBatches = jdEvaluationService.getAssignedJds(
                mentorId, "mentor1@rikkeijobs.test", "MENTOR", null, null);
        assertEquals(2, allBatches.batches().size());
        assertEquals(2, allBatches.jds().size());

        MentorJdEvaluationDtos.MentorAssignedJdsResponse batch1Only = jdEvaluationService.getAssignedJds(
                mentorId, "mentor1@rikkeijobs.test", "MENTOR", "1212", null);
        assertEquals(1, batch1Only.jds().size());
        assertEquals(jdBatch1, batch1Only.jds().get(0).jobId());
        assertEquals(1, batch1Only.jds().get(0).candidateCount());

        when(jobInternalClient.getJobSkillsDetail(jdBatch1)).thenReturn(Optional.of(
                new JobInternalClient.JobSkillsDetailRow(
                        jdBatch1, "Thực tập sinh Backend", "Backend Intern", UUID.randomUUID(), "Rikkeisoft",
                        "PRIVATE", "APPROVED", mentorId, "mentor1@rikkeijobs.test", "Mentor 1",
                        "1212", "Đợt 1212", List.of(candA), List.of()
                )
        ));
        List<MentorJdEvaluationDtos.JdAssignedCandidateItemDto> jdCandidates =
                jdEvaluationService.getAssignedCandidatesForJd(mentorId, "mentor1@rikkeijobs.test", "MENTOR", jdBatch1, "1212", null);
        assertEquals(1, jdCandidates.size());
        assertEquals(candA, jdCandidates.get(0).userId());

        when(jobInternalClient.getJobSkillsDetail(forbiddenJd)).thenReturn(Optional.of(
                new JobInternalClient.JobSkillsDetailRow(
                        forbiddenJd, "Forbidden JD", "Intern", UUID.randomUUID(), "Other Co",
                        "PRIVATE", "APPROVED", UUID.randomUUID(), "other@test.com", "Other Mentor",
                        "IOC-X", "Đợt X", List.of(UUID.randomUUID()), List.of()
                )
        ));
        ResponseStatusException forbiddenEx = assertThrows(ResponseStatusException.class, () ->
                jdEvaluationService.getAssignedCandidatesForJd(
                        mentorId, "mentor1@rikkeijobs.test", "MENTOR", forbiddenJd, null, null));
        assertEquals(403, forbiddenEx.getStatusCode().value());
    }

    @Test
    void getAssignedCandidatesForJd_excludesUnenrolledCandidateInSameBatchOfOtherMentorPrivateJd() {
        UUID mentorId = UUID.randomUUID();
        UUID otherMentorId = UUID.randomUUID();
        UUID candInBatch = UUID.randomUUID();
        UUID otherMentorPrivateJd = UUID.randomUUID();

        when(profileServiceClient.getMentorAssignedCandidates(mentorId, "mentor1@rikkeijobs.test"))
                .thenReturn(List.of(
                        new MentorAssignedCandidateRow(candInBatch, "Ứng viên Batch 1212", "cand@rikkeijobs.test", "BE-01",
                                List.of("1212"), List.of(), 0, 0L)
                ));
        when(profileServiceClient.getMentorInternships("mentor1@rikkeijobs.test")).thenReturn(List.of());
        when(jobInternalClient.getMentorEnrolledCandidates(mentorId, "mentor1@rikkeijobs.test")).thenReturn(List.of());
        when(profileServiceClient.getCandidateInternships(candInBatch)).thenReturn(List.of(
                new ProfileServiceClient.CandidateInternshipDetailRow(
                        UUID.randomUUID(), candInBatch, "1212", "Đợt 1212", "Nhóm 1", "Đề tài A",
                        null, null, null, null, null, null, null, null, 0L, null)
        ));
        when(recruitmentInternalClient.getCandidatePlacements(candInBatch)).thenReturn(List.of());
        when(jobInternalClient.getCandidateJds(eq(candInBatch), any())).thenReturn(List.of(
                new JobInternalClient.CandidateJobSummaryRow(
                        otherMentorPrivateJd, "JD Private của Mentor khác", "Backend",
                        UUID.randomUUID(), "Rikkeisoft", "PRIVATE", "APPROVED",
                        otherMentorId, "other@rikkeijobs.test", "Other Mentor",
                        "1212", "Đợt 1212", 4, List.of()
                )
        ));
        when(jobInternalClient.getJobSkillsDetail(otherMentorPrivateJd)).thenReturn(Optional.of(
                new JobInternalClient.JobSkillsDetailRow(
                        otherMentorPrivateJd, "JD Private của Mentor khác", "Backend",
                        UUID.randomUUID(), "Rikkeisoft", "PRIVATE", "APPROVED",
                        otherMentorId, "other@rikkeijobs.test", "Other Mentor",
                        "1212", "Đợt 1212", List.of(), List.of()
                )
        ));
        when(evaluationRepository.findDetailedByMentorId(mentorId)).thenReturn(List.of());

        MentorJdEvaluationDtos.MentorAssignedJdsResponse step1 = jdEvaluationService.getAssignedJds(
                mentorId, "mentor1@rikkeijobs.test", "MENTOR", "1212", null);
        assertTrue(step1.jds().isEmpty(), "Step 1 must not list another mentor's Private JD when candidate is not enrolled");

        ResponseStatusException step2Ex = assertThrows(ResponseStatusException.class, () ->
                jdEvaluationService.getAssignedCandidatesForJd(
                        mentorId, "mentor1@rikkeijobs.test", "MENTOR", otherMentorPrivateJd, "1212", null));
        assertEquals(403, step2Ex.getStatusCode().value());
    }
}
