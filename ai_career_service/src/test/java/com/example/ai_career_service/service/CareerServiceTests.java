package com.example.ai_career_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

import com.example.ai_career_service.dto.recommendation.SkillGapResponse;
import com.example.ai_career_service.integration.RecommendationDataSource;
import com.example.ai_career_service.integration.RecommendationSnapshot;
import com.example.ai_career_service.mapper.JobRecommendationMapper;
import com.example.ai_career_service.mapper.SkillGapMapper;
import com.example.ai_career_service.model.JobRecommendation;
import com.example.ai_career_service.provider.AIProvider;
import com.example.ai_career_service.repository.JobRecommendationRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CareerServiceTests {

    private static final UUID USER_ID = new UUID(0, 100);

    private static UUID jobId(int index) {
        return new UUID(0, index);
    }

    @Mock
    private RecommendationDataSource dataSource;

    @Mock
    private JobRecommendationRepository repository;

    @Mock
    private AIProvider aiProvider;

    private final Executor directExecutor = Runnable::run;

    private CareerService createService() {
        return new CareerService(
                dataSource,
                repository,
                aiProvider,
                new JobRecommendationMapper(new SkillGapMapper()),
                directExecutor);
    }

    @Test
    void ranksResultsAndUsesAiForTopFiveOnly() {
        List<RecommendationSnapshot.EligibleJob> jobs = java.util.stream.IntStream.rangeClosed(1, 7)
                .mapToObj(index -> new RecommendationSnapshot.EligibleJob(
                        jobId(index),
                        "revision-" + index,
                        List.of(new RecommendationSnapshot.SkillRequirement(
                                "Java", 100 - index * 5, RecommendationSnapshot.RequirementType.REQUIRED))))
                .toList();
        when(dataSource.loadSnapshot(USER_ID))
                .thenReturn(new RecommendationSnapshot(
                        "profile-v1",
                        List.of(new RecommendationSnapshot.VerifiedSkill("Java", 50)),
                        jobs));
        when(repository.findByUserIdAndJobId(any(), any())).thenReturn(Optional.empty());
        when(repository.save(any(JobRecommendation.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(aiProvider.generateExplanation(any())).thenReturn("AI explanation");

        CareerService service = createService();
        var recommendations = service.getRecommendations(USER_ID, 10);

        assertThat(recommendations).extracting("jobId")
                .containsExactly(jobId(7), jobId(6), jobId(5), jobId(4), jobId(3), jobId(2), jobId(1));
        assertThat(recommendations).extracting("explanation")
                .filteredOn("AI explanation"::equals)
                .hasSize(5);
        verify(aiProvider, times(5)).generateExplanation(any());
        verify(repository, times(7)).save(any(JobRecommendation.class));
    }

    @Test
    void usesAiExplanationWhenFiveOrFewerRecommendations() {
        List<RecommendationSnapshot.EligibleJob> jobs = java.util.stream.IntStream.rangeClosed(1, 5)
                .mapToObj(index -> new RecommendationSnapshot.EligibleJob(
                        jobId(index),
                        "revision-" + index,
                        List.of(new RecommendationSnapshot.SkillRequirement(
                                "Java", 100 - index * 5, RecommendationSnapshot.RequirementType.REQUIRED))))
                .toList();
        when(dataSource.loadSnapshot(USER_ID))
                .thenReturn(new RecommendationSnapshot(
                        "profile-v1",
                        List.of(new RecommendationSnapshot.VerifiedSkill("Java", 50)),
                        jobs));
        when(repository.findByUserIdAndJobId(any(), any())).thenReturn(Optional.empty());
        when(repository.save(any(JobRecommendation.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(aiProvider.generateExplanation(any())).thenReturn("AI explanation");

        CareerService service = createService();
        var recommendations = service.getRecommendations(USER_ID, 5);

        assertThat(recommendations).extracting("explanation")
                .filteredOn("AI explanation"::equals)
                .hasSize(5);
        verify(aiProvider, times(5)).generateExplanation(any());
        verify(repository, times(5)).save(any(JobRecommendation.class));
    }

    @Test
    void returnsDataBasedExplanationWhenAiProviderFailsWithoutCaching() {
        var job = new RecommendationSnapshot.EligibleJob(
                jobId(1),
                "revision-1",
                List.of(new RecommendationSnapshot.SkillRequirement(
                        "Java", 70, RecommendationSnapshot.RequirementType.REQUIRED)));
        when(dataSource.loadSnapshot(USER_ID))
                .thenReturn(new RecommendationSnapshot(
                        "profile-v1",
                        List.of(new RecommendationSnapshot.VerifiedSkill("Java", 80)),
                        List.of(job)));
        when(repository.findByUserIdAndJobId(USER_ID, jobId(1))).thenReturn(Optional.empty());
        doThrow(new IllegalStateException("provider unavailable"))
                .when(aiProvider).generateExplanation(any());

        CareerService service = createService();
        var recommendation = service.getRecommendations(USER_ID, 10).get(0);

        assertThat(recommendation.score()).isEqualTo(100);
        assertThat(recommendation.explanation()).contains("Java");
        assertThat(recommendation.explanation().split("\\s+")).hasSizeLessThanOrEqualTo(60);
        org.mockito.Mockito.verify(repository, org.mockito.Mockito.never()).save(any(JobRecommendation.class));
    }

    @Test
    void returnsDn06AndSkillGapsIncludingUnmetRequiredSkills() {
        var job = new RecommendationSnapshot.EligibleJob(
                jobId(1),
                "revision-1",
                List.of(
                        new RecommendationSnapshot.SkillRequirement(
                                "Java", 80, RecommendationSnapshot.RequirementType.REQUIRED),
                        new RecommendationSnapshot.SkillRequirement(
                                "Docker", 50, RecommendationSnapshot.RequirementType.PREFERRED)));
        when(dataSource.loadSnapshot(USER_ID))
                .thenReturn(new RecommendationSnapshot(
                        "profile-v1",
                        List.of(new RecommendationSnapshot.VerifiedSkill("Java", 60)),
                        List.of(job)));
        when(repository.findByUserIdAndJobId(USER_ID, jobId(1))).thenReturn(Optional.empty());
        when(repository.save(any(JobRecommendation.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(aiProvider.generateExplanation(any())).thenReturn("Skills need improvement");

        CareerService service = createService();
        var recommendation = service.getRecommendations(USER_ID, 10).get(0);

        assertThat(recommendation.score()).isEqualTo(52.5);
        assertThat(recommendation.belowMinimum()).isFalse();
        assertThat(recommendation.missingRequiredSkills()).containsExactly("Java");
        assertThat(recommendation.skillGaps()).containsExactly(
                new SkillGapResponse(
                        "Java", 60, 80, 20, true),
                new SkillGapResponse(
                        "Docker", null, 50, 50, false));
    }

    @Test
    void reusesExistingEntityWhenCacheIsExpiredToAvoidDuplicateKeyViolation() {
        UUID existingId = UUID.randomUUID();
        JobRecommendation existing = new JobRecommendation();
        existing.setId(existingId);
        existing.setUserId(USER_ID);
        existing.setJobId(jobId(1));
        existing.setCreatedAt(java.time.Instant.now().minus(java.time.Duration.ofDays(5))); // Expired > 24h
        existing.setInputHash("old-hash");

        var job = new RecommendationSnapshot.EligibleJob(
                jobId(1),
                "revision-1",
                List.of(new RecommendationSnapshot.SkillRequirement(
                        "Java", 80, RecommendationSnapshot.RequirementType.REQUIRED)));

        when(dataSource.loadSnapshot(USER_ID))
                .thenReturn(new RecommendationSnapshot(
                        "profile-v1",
                        List.of(new RecommendationSnapshot.VerifiedSkill("Java", 80)),
                        List.of(job)));
        when(repository.findByUserIdAndJobId(USER_ID, jobId(1))).thenReturn(Optional.of(existing));
        when(repository.save(any(JobRecommendation.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(aiProvider.generateExplanation(any())).thenReturn("Refreshed explanation");

        CareerService service = createService();
        var recommendations = service.getRecommendations(USER_ID, 10);

        assertThat(recommendations).hasSize(1);
        org.mockito.ArgumentCaptor<JobRecommendation> captor = org.mockito.ArgumentCaptor.forClass(JobRecommendation.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(existingId);
    }

    @Test
    void reusesCachedAiExplanationWhenTogglingDiverseFlagInsteadOfThrashing() {
        var job = new RecommendationSnapshot.EligibleJob(
                jobId(1),
                "revision-1",
                List.of(new RecommendationSnapshot.SkillRequirement(
                        "Java", 80, RecommendationSnapshot.RequirementType.REQUIRED)));
        var snapshot = new RecommendationSnapshot(
                "profile-v1",
                List.of(new RecommendationSnapshot.VerifiedSkill("Java", 80)),
                List.of(job));

        JobRecommendation cached = new JobRecommendation();
        cached.setUserId(USER_ID);
        cached.setJobId(jobId(1));
        cached.setExplanation("Cached AI explanation");
        cached.setCreatedAt(java.time.Instant.now());
        when(dataSource.loadSnapshot(USER_ID)).thenReturn(snapshot);
        when(repository.findByUserIdAndJobId(USER_ID, jobId(1))).thenReturn(Optional.empty());
        when(repository.save(any(JobRecommendation.class))).thenAnswer(inv -> {
            JobRecommendation r = inv.getArgument(0);
            cached.setInputHash(r.getInputHash());
            cached.setScore(r.getScore());
            cached.setExplanation(r.getExplanation());
            cached.setCreatedAt(r.getCreatedAt());
            return r;
        });
        when(aiProvider.generateExplanation(any())).thenReturn("Cached AI explanation");

        CareerService service = createService();
        service.getRecommendations(USER_ID, 10, true);

        // Toggle diverse=false -> same inputHash (without aiExplanation), cache hits without calling AI again
        when(repository.findByUserIdAndJobId(USER_ID, jobId(1))).thenReturn(Optional.of(cached));
        var secondCall = service.getRecommendations(USER_ID, 10, false);

        assertThat(secondCall.get(0).explanation()).isEqualTo("Cached AI explanation");
        verify(aiProvider, times(1)).generateExplanation(any());
        verify(repository, times(1)).save(any(JobRecommendation.class));
    }

    @Test
    void getMatchScoreScoresRequestedJob() {
        var betterJob = new RecommendationSnapshot.EligibleJob(
                jobId(1),
                "revision-1",
                List.of(new RecommendationSnapshot.SkillRequirement(
                        "Java", 40, RecommendationSnapshot.RequirementType.REQUIRED)));
        var requestedJob = new RecommendationSnapshot.EligibleJob(
                jobId(2),
                "revision-2",
                List.of(new RecommendationSnapshot.SkillRequirement(
                        "Java", 80, RecommendationSnapshot.RequirementType.REQUIRED)));
        when(dataSource.loadSnapshot(USER_ID))
                .thenReturn(new RecommendationSnapshot(
                        "profile-v1",
                        List.of(new RecommendationSnapshot.VerifiedSkill("Java", 40)),
                        List.of(betterJob, requestedJob)));

        CareerService service = createService();

        assertThat(service.getMatchScore(USER_ID, jobId(2))).isEqualTo(50);
        verifyNoInteractions(aiProvider, repository);
    }

    @Test
    void getMatchScoreReturnsZeroForNoSkillMatch() {
        var requestedJob = new RecommendationSnapshot.EligibleJob(
                jobId(1),
                "revision-1",
                List.of(new RecommendationSnapshot.SkillRequirement(
                        "Java", 80, RecommendationSnapshot.RequirementType.REQUIRED)));
        when(dataSource.loadSnapshot(USER_ID))
                .thenReturn(new RecommendationSnapshot(
                        "profile-v1",
                        List.of(new RecommendationSnapshot.VerifiedSkill("Python", 80)),
                        List.of(requestedJob)));

        CareerService service = createService();

        assertThat(service.getMatchScore(USER_ID, jobId(1))).isEqualTo(0);
        verifyNoInteractions(aiProvider, repository);
    }

    @Test
    void getMatchScoreRejectsMissingJob() {
        var otherJob = new RecommendationSnapshot.EligibleJob(
                jobId(1),
                "revision-1",
                List.of(new RecommendationSnapshot.SkillRequirement(
                        "Java", 80, RecommendationSnapshot.RequirementType.REQUIRED)));
        when(dataSource.loadSnapshot(USER_ID))
                .thenReturn(new RecommendationSnapshot("profile-v1", List.of(), List.of(otherJob)));

        CareerService service = createService();

        assertThatThrownBy(() -> service.getMatchScore(USER_ID, jobId(2)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verifyNoInteractions(aiProvider, repository);
    }

    @Test
    void getMatchScorePropagatesMissingCandidateNotFound() {
        var missingCandidate = new ResponseStatusException(HttpStatus.NOT_FOUND, "Candidate not found");
        when(dataSource.loadSnapshot(USER_ID)).thenThrow(missingCandidate);

        CareerService service = createService();

        assertThatThrownBy(() -> service.getMatchScore(USER_ID, jobId(1)))
                .isSameAs(missingCandidate)
                .extracting(exception -> ((ResponseStatusException) exception).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verifyNoInteractions(aiProvider, repository);
    }
}
