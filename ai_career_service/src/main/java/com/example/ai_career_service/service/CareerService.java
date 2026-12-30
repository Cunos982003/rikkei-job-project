package com.example.ai_career_service.service;

import com.example.ai_career_service.dto.prompt.RecommendationPrompt;
import com.example.ai_career_service.dto.recommendation.JobRecommendationResponse;
import com.example.ai_career_service.dto.recommendation.SkillGapResponse;
import com.example.ai_career_service.enums.AiFeature;
import com.example.ai_career_service.exception.AiDisabledException;
import com.example.ai_career_service.integration.RecommendationDataSource;
import com.example.ai_career_service.integration.RecommendationSnapshot;
import com.example.ai_career_service.mapper.JobRecommendationMapper;
import com.example.ai_career_service.metrics.AiMetrics;
import com.example.ai_career_service.model.JobRecommendation;
import com.example.ai_career_service.provider.AIProvider;
import com.example.ai_career_service.repository.JobRecommendationRepository;
import com.example.ai_career_service.utils.JobMatchScorer;
import com.example.ai_career_service.utils.RecommendationExplanation;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@Slf4j
public class CareerService {

    private static final int AI_EXPLANATION_LIMIT = 5;
    private static final Duration CACHE_TTL = Duration.ofHours(24);
    private static final long AI_TIMEOUT_SECONDS = 10;
    private static final String EXPLANATION_SYSTEM_PROMPT =
            "Bạn là trợ lý tuyển dụng. Giải thích ngắn gọn bằng tiếng Việt (tối đa 60 từ) "
                    + "mức độ phù hợp của ứng viên với công việc dựa trên kỹ năng đã xác thực và kỹ năng còn thiếu.";

    private final RecommendationDataSource dataSource;
    private final JobRecommendationRepository repository;
    private final AIProvider aiProvider;
    private final JobRecommendationMapper recommendationMapper;
    private final Executor aiExecutor;
    private final AiGatewayService aiGatewayService;
    private AiMetrics aiMetrics;
    private AiConfigService aiConfigService;

    @Value("${app.ai.recommendation-timeout-seconds:10}")
    private long recommendationTimeoutSeconds = AI_TIMEOUT_SECONDS;

    @Autowired(required = false)
    public void setAiMetrics(AiMetrics aiMetrics) {
        this.aiMetrics = aiMetrics;
    }

    @Autowired(required = false)
    public void setAiConfigService(AiConfigService aiConfigService) {
        this.aiConfigService = aiConfigService;
    }

    @Autowired
    public CareerService(
            RecommendationDataSource dataSource,
            JobRecommendationRepository repository,
            AIProvider aiProvider,
            JobRecommendationMapper recommendationMapper,
            @Qualifier("aiRecommendationExecutor") Executor aiExecutor,
            AiGatewayService aiGatewayService) {
        this.dataSource = dataSource;
        this.repository = repository;
        this.aiProvider = aiProvider;
        this.recommendationMapper = recommendationMapper;
        this.aiExecutor = aiExecutor;
        this.aiGatewayService = aiGatewayService;
    }

    CareerService(
            RecommendationDataSource dataSource,
            JobRecommendationRepository repository,
            AIProvider aiProvider,
            JobRecommendationMapper recommendationMapper,
            Executor aiExecutor) {
        this(dataSource, repository, aiProvider, recommendationMapper, aiExecutor, null);
    }

    public List<JobRecommendationResponse> getRecommendations(UUID userId, int limit) {
        return getRecommendations(userId, limit, true);
    }

    public List<JobRecommendationResponse> getRecommendations(UUID userId, int limit, boolean diverse) {
        RecommendationSnapshot snapshot = dataSource.loadSnapshot(userId);
        Instant now = Instant.now();
        List<ScoredJob> allScored = snapshot.eligibleJobs().stream()
                .map(job -> new ScoredJob(job, JobMatchScorer.score(snapshot.verifiedSkills(), job.requirements())))
                .sorted((first, second) -> Double.compare(second.match().score(), first.match().score()))
                .toList();
        List<ScoredJob> jobs = diverse
                ? selectDiverseTopJobs(allScored, limit)
                : allScored.stream().limit(limit).toList();

        List<PendingRecommendation> pending = new java.util.ArrayList<>();
        JobRecommendationResponse[] results = new JobRecommendationResponse[jobs.size()];
        for (int index = 0; index < jobs.size(); index++) {
            ScoredJob scoredJob = jobs.get(index);
            RecommendationSnapshot.EligibleJob job = scoredJob.job();
            RecommendationPrompt prompt = RecommendationExplanation.createPrompt(snapshot, job);
            boolean aiExplanation = index < AI_EXPLANATION_LIMIT;
            String inputHash = inputHash(snapshot, job);
            var existingOpt = repository.findByUserIdAndJobId(userId, job.jobId());
            boolean cacheValid = existingOpt
                    .filter(item -> item.getCreatedAt().isAfter(now.minus(CACHE_TTL)))
                    .filter(item -> item.getInputHash().equals(inputHash))
                    .isPresent();

            if (cacheValid) {
                JobRecommendation recommendation = existingOpt.get();
                results[index] = toResponse(recommendation, scoredJob.match(), job);
                continue;
            }

            String fallback = RecommendationExplanation.fallback(prompt);
            long timeoutSeconds = Math.max(1L, recommendationTimeoutSeconds);
            CompletableFuture<ExplanationOutcome> explanation = aiExplanation
                    ? CompletableFuture.supplyAsync(
                                    () -> aiGatewayService != null
                                            ? aiGatewayService.execute(
                                                            userId,
                                                            AiFeature.RECOMMEND,
                                                            EXPLANATION_SYSTEM_PROMPT,
                                                            prompt.toUserPrompt(),
                                                            180,
                                                            false,
                                                            (int) timeoutSeconds)
                                                    .content()
                                            : aiProvider.generateExplanation(prompt),
                                    aiExecutor)
                            .orTimeout(timeoutSeconds, TimeUnit.SECONDS)
                            .handle((text, error) -> {
                                Throwable cause = error instanceof CompletionException && error.getCause() != null
                                        ? error.getCause()
                                        : error;
                                if (cause instanceof AiDisabledException) {
                                    return new ExplanationOutcome(AiDisabledException.DEFAULT_MESSAGE, false);
                                }
                                if (error != null || text == null || text.isBlank()) {
                                    if (aiMetrics != null) {
                                        String activeProvider = aiConfigService != null
                                                ? aiConfigService.getCurrentConfig().getProvider()
                                                : "mock";
                                        aiMetrics.recordFallback(activeProvider);
                                    }
                                    log.warn(
                                            "AI explanation unavailable for job {}; using data-based fallback ({})",
                                            job.jobId(),
                                            cause != null ? cause.getMessage() : "blank response");
                                    log.debug("AI explanation fallback stacktrace for job {}", job.jobId(), error);
                                    return new ExplanationOutcome(fallback, false);
                                }
                                return new ExplanationOutcome(text, true);
                            })
                    : CompletableFuture.completedFuture(new ExplanationOutcome(fallback, true));

            pending.add(new PendingRecommendation(
                    index, job, scoredJob.match(), inputHash, existingOpt.orElse(null), explanation, now));
        }
        for (PendingRecommendation item : pending) {
            ExplanationOutcome outcome = item.explanation().join();
            double authoritativeScore = dataSource
                    .fetchAuthoritativeMatchScore(userId, item.job().jobId())
                    .orElse(item.match().score());
            JobRecommendation recommendation = item.cached() != null
                    ? item.cached()
                    : repository.findByUserIdAndJobId(userId, item.job().jobId())
                            .orElseGet(JobRecommendation::new);
            recommendation.setUserId(userId);
            recommendation.setJobId(item.job().jobId());
            recommendation.setScore(authoritativeScore);
            recommendation.setExplanation(RecommendationExplanation.limitWords(outcome.text()));
            recommendation.setCreatedAt(item.createdAt());
            recommendation.setInputHash(item.inputHash());
            JobRecommendation saved = outcome.cacheable()
                    ? saveRecommendationSafely(recommendation, userId, item.job().jobId())
                    : recommendation;
            results[item.index()] = toResponse(saved, item.match(), item.job());
        }
        return java.util.Arrays.stream(results)
                .sorted(java.util.Comparator.comparingDouble(JobRecommendationResponse::score).reversed())
                .toList();
    }

    public double getMatchScore(UUID userId, UUID jobId) {
        return dataSource.fetchAuthoritativeMatchScore(userId, jobId)
                .orElseGet(() -> {
                    RecommendationSnapshot snapshot = dataSource.loadSnapshot(userId);
                    RecommendationSnapshot.EligibleJob job = snapshot.eligibleJobs().stream()
                            .filter(eligibleJob -> eligibleJob.jobId().equals(jobId))
                            .findFirst()
                            .orElseThrow(() -> new ResponseStatusException(
                                    HttpStatus.NOT_FOUND, "Eligible job not found for user"));
                    return JobMatchScorer.score(snapshot.verifiedSkills(), job.requirements()).score();
                });
    }

    private List<ScoredJob> selectDiverseTopJobs(List<ScoredJob> sortedScored, int limit) {
        if (sortedScored.isEmpty() || limit <= 0) {
            return List.of();
        }
        List<ScoredJob> diverseFirst = new java.util.ArrayList<>(limit);
        java.util.Set<String> seenRoles = new java.util.HashSet<>();
        java.util.Set<UUID> selectedIds = new java.util.HashSet<>();

        for (ScoredJob item : sortedScored) {
            if (diverseFirst.size() >= limit) {
                break;
            }
            String roleKey = normalizeRoleKey(item.job().title());
            if (roleKey == null || seenRoles.add(roleKey)) {
                diverseFirst.add(item);
                selectedIds.add(item.job().jobId());
            }
        }
        if (diverseFirst.size() < limit) {
            for (ScoredJob item : sortedScored) {
                if (diverseFirst.size() >= limit) {
                    break;
                }
                if (selectedIds.add(item.job().jobId())) {
                    diverseFirst.add(item);
                }
            }
        }
        return diverseFirst;
    }

    static String normalizeRoleKey(String title) {
        if (title == null || title.isBlank()) {
            return null;
        }
        String cleaned = title.trim();
        String prev;
        do {
            prev = cleaned;
            cleaned = cleaned
                    .replaceAll("\\s*#\\d+\\s*$", "")
                    .replaceAll("(?i)\\s*\\(đợt\\s*\\d+\\)\\s*$", "")
                    .replaceAll("(?i)\\s*\\((intern|fresher|junior|mid|middle|senior|lead)\\)\\s*$", "")
                    .replaceAll("\\s+[-–]?\\s*\\d{4,}\\s*$", "")
                    .trim();
        } while (!cleaned.equals(prev));
        return cleaned.isEmpty() ? null : cleaned.toLowerCase(java.util.Locale.ROOT);
    }

    private record ScoredJob(RecommendationSnapshot.EligibleJob job, JobMatchScorer.MatchResult match) {
    }

    private JobRecommendation saveRecommendationSafely(JobRecommendation candidate, UUID userId, UUID jobId) {
        try {
            return repository.save(candidate);
        } catch (DataIntegrityViolationException race) {
            return repository.findByUserIdAndJobId(userId, jobId)
                    .map(existing -> {
                        existing.setScore(candidate.getScore());
                        existing.setExplanation(candidate.getExplanation());
                        existing.setCreatedAt(candidate.getCreatedAt());
                        existing.setInputHash(candidate.getInputHash());
                        return repository.save(existing);
                    })
                    .orElse(candidate);
        }
    }

    private record ExplanationOutcome(String text, boolean cacheable) {
    }

    private record PendingRecommendation(
            int index,
            RecommendationSnapshot.EligibleJob job,
            JobMatchScorer.MatchResult match,
            String inputHash,
            JobRecommendation cached,
            CompletableFuture<ExplanationOutcome> explanation,
            Instant createdAt) {
    }

    private JobRecommendationResponse toResponse(
            JobRecommendation recommendation,
            JobMatchScorer.MatchResult match,
            RecommendationSnapshot.EligibleJob job) {
        return new JobRecommendationResponse(
                recommendation.getJobId(),
                job != null ? job.title() : null,
                job != null ? job.companyName() : null,
                recommendation.getScore(),
                match.belowMinimum(),
                recommendation.getExplanation(),
                recommendation.getCreatedAt(),
                match.missingRequiredSkills(),
                match.skillGaps().stream()
                        .map(gap -> new SkillGapResponse(
                                gap.name(),
                                gap.verifiedIndex(),
                                gap.requiredIndex(),
                                gap.gap(),
                                gap.type() == RecommendationSnapshot.RequirementType.REQUIRED))
                        .toList());
    }

    private String inputHash(
            RecommendationSnapshot snapshot,
            RecommendationSnapshot.EligibleJob job) {
        String canonical = "dn06-v3|" + snapshot.profileRevision() + "|" + job.jobRevision() + "|"
                + snapshot.verifiedSkills().stream()
                        .sorted(java.util.Comparator.comparing(RecommendationSnapshot.VerifiedSkill::name))
                        .map(skill -> skill.name() + ":" + skill.index())
                        .reduce("", (first, second) -> first + "|" + second)
                + job.requirements().stream()
                        .sorted(java.util.Comparator.comparing(RecommendationSnapshot.SkillRequirement::name))
                        .map(skill -> "|" + skill.name() + ":" + skill.requiredIndex() + ":" + skill.type())
                        .reduce("", String::concat);
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
