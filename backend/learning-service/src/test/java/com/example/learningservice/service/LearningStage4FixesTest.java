package com.example.learningservice.service;

import com.example.learningservice.client.JobServiceClient;
import com.example.learningservice.client.LmsClient;
import com.example.learningservice.client.ProfileServiceClient;
import com.example.learningservice.controller.MentorLearningPathController;
import com.example.learningservice.exception.ForbiddenException;
import com.example.learningservice.model.dto.lms.LmsEnrollmentDto;
import com.example.learningservice.model.dto.response.LearningPathResponse;
import com.example.learningservice.model.entity.Enrollment;
import com.example.learningservice.model.entity.EnrollmentStatus;
import com.example.learningservice.model.entity.LearningPath;
import com.example.learningservice.model.entity.LearningPathStatus;
import com.example.learningservice.model.entity.LearningPathStep;
import com.example.learningservice.model.entity.SkillCourseMapping;
import com.example.learningservice.model.entity.StepStatus;
import com.example.learningservice.repository.CandidateTargetRepository;
import com.example.learningservice.repository.EnrollmentRepository;
import com.example.learningservice.repository.LearningPathRepository;
import com.example.learningservice.repository.LearningPathStepRepository;
import com.example.learningservice.repository.SkillCourseMappingRepository;
import com.example.learningservice.repository.TargetPositionRepository;
import com.example.learningservice.security.UserContextHelper;
import com.example.learningservice.service.impl.CourseSuggestionServiceImpl;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LearningStage4FixesTest {

    private static final String TEST_SECRET = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    @Test
    void lrn02_failedSkillSyncKeepsSkillSyncedFalseAndRetriesSuccessfullyNextRefresh() {
        GapAnalysisService gapAnalysisService = mock(GapAnalysisService.class);
        SkillCourseMappingRepository mappingRepo = mock(SkillCourseMappingRepository.class);
        EnrollmentRepository enrollmentRepo = mock(EnrollmentRepository.class);
        CandidateTargetRepository targetRepo = mock(CandidateTargetRepository.class);
        TargetPositionRepository posRepo = mock(TargetPositionRepository.class);
        ProfileServiceClient profileClient = mock(ProfileServiceClient.class);
        LmsClient lmsClient = mock(LmsClient.class);
        LearningPathRepository pathRepo = mock(LearningPathRepository.class);
        LearningPathStepRepository stepRepo = mock(LearningPathStepRepository.class);

        CourseSuggestionServiceImpl service = new CourseSuggestionServiceImpl(
                gapAnalysisService, mappingRepo, enrollmentRepo, targetRepo, posRepo,
                profileClient, lmsClient, pathRepo, stepRepo);

        UUID userId = UUID.randomUUID();
        Enrollment enr = Enrollment.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .lmsCourseId("CRS-MULTI")
                .skillId("JAVA_CORE")
                .status(EnrollmentStatus.IN_PROGRESS)
                .progress(BigDecimal.valueOf(50))
                .skillSynced(false)
                .enrolledAt(Instant.now())
                .build();

        SkillCourseMapping mapJava = SkillCourseMapping.builder()
                .skillId("JAVA_CORE").lmsCourseId("CRS-MULTI").courseName("Fullstack Java").build();
        SkillCourseMapping mapSpring = SkillCourseMapping.builder()
                .skillId("SPRING_BOOT").lmsCourseId("CRS-MULTI").courseName("Fullstack Java").build();

        when(enrollmentRepo.findByUserId(userId)).thenReturn(List.of(enr));
        when(enrollmentRepo.findByUserIdOrderByEnrolledAtDesc(userId)).thenReturn(List.of(enr));
        when(mappingRepo.findAll()).thenReturn(List.of(mapJava, mapSpring));
        when(mappingRepo.findBySkillIdAndLmsCourseId("JAVA_CORE", "CRS-MULTI")).thenReturn(Optional.of(mapJava));
        when(mappingRepo.findByLmsCourseId("CRS-MULTI")).thenReturn(List.of(mapJava, mapSpring));
        when(lmsClient.getStudentEnrollments(userId.toString())).thenReturn(List.of(
                LmsEnrollmentDto.builder()
                        .courseId("CRS-MULTI")
                        .status("COMPLETED")
                        .progress(BigDecimal.valueOf(100))
                        .score(BigDecimal.valueOf(90))
                        .build()));

        // First attempt: SPRING_BOOT sync fails -> skillSynced must remain false
        when(profileClient.syncLmsSkillEvidence(eq(userId), eq("JAVA_CORE"), eq("CRS-MULTI"), eq("Fullstack Java"), eq((short) 90)))
                .thenReturn(true);
        when(profileClient.syncLmsSkillEvidence(eq(userId), eq("SPRING_BOOT"), eq("CRS-MULTI"), eq("Fullstack Java"), eq((short) 90)))
                .thenReturn(false)
                .thenReturn(true);

        service.refreshEnrollments(userId, "Bearer t");
        assertThat(enr.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
        assertThat(enr.isSkillSynced()).isFalse();

        // Second attempt (retry): succeeds -> skillSynced becomes true
        service.refreshEnrollments(userId, "Bearer t");
        assertThat(enr.isSkillSynced()).isTrue();
        verify(profileClient, times(2)).syncLmsSkillEvidence(eq(userId), eq("SPRING_BOOT"), eq("CRS-MULTI"), eq("Fullstack Java"), eq((short) 90));
    }

    @Test
    void lrn03_userContextHelperRejectsJwtMissingRoleClaim() {
        UserContextHelper helper = new UserContextHelper(TEST_SECRET, "prod");
        String tokenWithoutRole = Jwts.builder()
                .subject(UUID.randomUUID().toString())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        assertThatThrownBy(() -> helper.resolveCandidateUserId(null, null, "Bearer " + tokenWithoutRole))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void lrn04_mentorLearningPathControllerEnforcesMentorAssignment() {
        LearningPathService pathService = mock(LearningPathService.class);
        JobServiceClient jobClient = mock(JobServiceClient.class);
        UserContextHelper helper = new UserContextHelper(TEST_SECRET, "test");

        MentorLearningPathController controller = new MentorLearningPathController(pathService, helper, jobClient);

        UUID mentorId = UUID.randomUUID();
        UUID assignedCandidateId = UUID.randomUUID();
        UUID otherCandidateId = UUID.randomUUID();

        when(jobClient.isMentorAssignedToCandidate(mentorId, null, otherCandidateId)).thenReturn(false);
        assertThatThrownBy(() -> controller.getCandidateLearningPath(
                otherCandidateId, mentorId.toString(), "MENTOR", null))
                .isInstanceOf(ForbiddenException.class);

        when(jobClient.isMentorAssignedToCandidate(mentorId, null, assignedCandidateId)).thenReturn(true);
        when(pathService.getMyLearningPath(assignedCandidateId, null))
                .thenReturn(LearningPathResponse.builder().id(UUID.randomUUID()).build());

        var ok = controller.getCandidateLearningPath(assignedCandidateId, mentorId.toString(), "MENTOR", null);
        assertThat(ok.getBody()).isNotNull();
        assertThat(ok.getBody().success()).isTrue();
        assertThat(ok.getBody().data()).isNotNull();
    }
}
