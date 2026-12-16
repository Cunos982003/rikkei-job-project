package com.example.assessmentservice.service;

import com.example.assessmentservice.common.domain.Level;
import com.example.assessmentservice.common.domain.SourceType;
import com.example.assessmentservice.entity.CandidateCompositeScore;
import com.example.assessmentservice.entity.ScoreAdjustment;
import com.example.assessmentservice.entity.ScoreWeight;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillMapping;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.entity.SkillScoreId;
import com.example.assessmentservice.repository.CandidateCompositeScoreRepository;
import com.example.assessmentservice.repository.ScoreAdjustmentRepository;
import com.example.assessmentservice.repository.ScoreWeightRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * DG-03: Tính toán chỉ số kỹ năng theo công thức 2 tầng kết hợp trọng số nguồn (score_weights),
 * bảo toàn điểm chỉnh tay của Admin (score_adjustments) và tính chỉ số năng lực tổng hợp.
 */
@Service
@RequiredArgsConstructor
public class CompositeScoreService {

    public static final BigDecimal DEFAULT_SOURCE_WEIGHT = new BigDecimal("25.00");
    private static final int INTERMEDIATE_SCALE = 6;

    private final SkillEvidenceRepository evidenceRepo;
    private final SkillScoreRepository scoreRepo;
    private final SkillMappingRepository mappingRepo;
    private final ScoreWeightRepository scoreWeightRepo;
    private final ScoreAdjustmentRepository adjustmentRepo;
    private final CandidateCompositeScoreRepository compositeScoreRepo;

    private BadgeEvaluationHook badgeEvaluationHook;

    @FunctionalInterface
    public interface BadgeEvaluationHook {
        void evaluateForUser(UUID userId);
    }

    @Autowired(required = false)
    public void setBadgeEvaluationHook(BadgeEvaluationHook badgeEvaluationHook) {
        this.badgeEvaluationHook = badgeEvaluationHook;
    }

    public record SourceContribution(
            String source,
            BigDecimal score,
            BigDecimal sourceWeight,
            BigDecimal effectiveSharePercent,
            int evidenceCount
    ) {}

    public record SkillCalculationResult(
            Short verifiedScore,
            Short selfScore,
            String level,
            boolean manuallyAdjusted,
            List<SourceContribution> contributions
    ) {}

    @Transactional
    public CandidateCompositeScore recomputeComposite(UUID userId) {
        List<SkillEvidence> allEvidences = evidenceRepo.findByUserId(userId);
        List<SkillScore> existingScores = scoreRepo.findByUserId(userId);
        Map<UUID, ScoreAdjustment> activeAdjustments = adjustmentRepo.findByUserIdAndRemovedAtIsNull(userId).stream()
                .collect(Collectors.toMap(ScoreAdjustment::getSkillId, a -> a, (a, b) -> a));

        Map<UUID, List<SkillEvidence>> evidencesBySkill = allEvidences.stream()
                .filter(e -> e.getSkill() != null && e.getSkill().getId() != null)
                .collect(Collectors.groupingBy(e -> e.getSkill().getId()));

        Set<UUID> allSkillIds = new LinkedHashSet<>(evidencesBySkill.keySet());
        existingScores.forEach(s -> allSkillIds.add(s.getSkillId()));
        allSkillIds.addAll(activeAdjustments.keySet());

        Map<UUID, SkillScore> existingScoreBySkill = existingScores.stream()
                .collect(Collectors.toMap(SkillScore::getSkillId, s -> s, (a, b) -> a));

        Map<String, BigDecimal> mappingWeights = loadMappingWeightMap(allSkillIds);
        Map<String, BigDecimal> sourceWeights = loadSourceWeightMap();

        OffsetDateTime now = OffsetDateTime.now();
        List<SkillScore> updatedScores = new ArrayList<>();

        for (UUID skillId : allSkillIds) {
            List<SkillEvidence> skillEvidences = evidencesBySkill.getOrDefault(skillId, List.of());
            ScoreAdjustment activeAdjustment = activeAdjustments.get(skillId);

            SkillCalculationResult calc = calculateSkillScore(
                    skillId, skillEvidences, activeAdjustment, mappingWeights, sourceWeights);

            SkillScore score = existingScoreBySkill.getOrDefault(skillId, SkillScore.builder()
                    .userId(userId)
                    .skillId(skillId)
                    .build());

            score.setVerifiedScore(calc.verifiedScore());
            score.setSelfScore(calc.selfScore());
            score.setLevel(calc.level());
            score.setUpdatedAt(now);
            updatedScores.add(scoreRepo.save(score));
        }

        CandidateCompositeScore composite = saveCompositeSummary(userId, updatedScores, now);

        if (badgeEvaluationHook != null) {
            badgeEvaluationHook.evaluateForUser(userId);
        }

        return composite;
    }

    public SkillCalculationResult calculateSkillScore(
            UUID skillId,
            List<SkillEvidence> evidences,
            ScoreAdjustment activeAdjustment,
            Map<String, BigDecimal> mappingWeights,
            Map<String, BigDecimal> sourceWeights) {

        List<SkillEvidence> verified = new ArrayList<>();
        List<SkillEvidence> self = new ArrayList<>();
        for (SkillEvidence ev : evidences) {
            if (ev.isVerified()) {
                BigDecimal mw = mappingWeights.getOrDefault(
                        mappingKey(skillId, ev.getSource(), ev.getSourceRef()),
                        BigDecimal.ONE);
                ev.setWeight(mw);
                verified.add(ev);
            } else {
                self.add(ev);
            }
        }

        Short selfScore = computeSelfScore(self);
        List<RawSourceResult> rawSourceResults = computeRawSourceResults(verified, sourceWeights);
        List<SourceContribution> contributions = toSourceContributions(rawSourceResults);

        Short verifiedScore;
        boolean manuallyAdjusted = activeAdjustment != null;
        if (manuallyAdjusted) {
            verifiedScore = clampScore(activeAdjustment.getNewScore());
        } else {
            verifiedScore = computeTwoTierVerifiedScore(rawSourceResults);
        }

        String level = Level.fromScore(verifiedScore).label();
        return new SkillCalculationResult(verifiedScore, selfScore, level, manuallyAdjusted, contributions);
    }

    private record RawSourceResult(String source, BigDecimal score, BigDecimal weight, int count) {}

    public List<SourceContribution> computeSourceContributions(
            List<SkillEvidence> verifiedEvidences,
            Map<String, BigDecimal> sourceWeights) {
        return toSourceContributions(computeRawSourceResults(verifiedEvidences, sourceWeights));
    }

    private List<RawSourceResult> computeRawSourceResults(
            List<SkillEvidence> verifiedEvidences,
            Map<String, BigDecimal> sourceWeights) {
        if (verifiedEvidences == null || verifiedEvidences.isEmpty()) {
            return List.of();
        }

        // Tầng 1: gom theo nguồn chuẩn hóa (PM -> INTERNSHIP) và tính điểm đại diện trong từng nguồn
        Map<String, List<SkillEvidence>> bySource = new LinkedHashMap<>();
        for (SkillEvidence ev : verifiedEvidences) {
            if (ev.getScore() == null) {
                continue;
            }
            String normSource = SourceType.normalizeWeightSource(ev.getSource());
            if (normSource.isEmpty()) {
                continue;
            }
            bySource.computeIfAbsent(normSource, k -> new ArrayList<>()).add(ev);
        }

        if (bySource.isEmpty()) {
            return List.of();
        }

        List<RawSourceResult> rawResults = new ArrayList<>();
        for (Map.Entry<String, List<SkillEvidence>> entry : bySource.entrySet()) {
            String source = entry.getKey();
            List<SkillEvidence> sourceEvidences = entry.getValue();

            BigDecimal numerator = BigDecimal.ZERO;
            BigDecimal denominator = BigDecimal.ZERO;
            for (SkillEvidence ev : sourceEvidences) {
                BigDecimal combinedWeight = ev.getCombinedWeight();
                numerator = numerator.add(BigDecimal.valueOf(ev.getScore()).multiply(combinedWeight));
                denominator = denominator.add(combinedWeight);
            }
            if (denominator.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            BigDecimal sourceScore = numerator.divide(denominator, INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
            BigDecimal weight = sourceWeights.getOrDefault(source, DEFAULT_SOURCE_WEIGHT);
            if (weight.compareTo(BigDecimal.ZERO) < 0) {
                weight = BigDecimal.ZERO;
            }
            rawResults.add(new RawSourceResult(source, sourceScore, weight, sourceEvidences.size()));
        }

        return rawResults;
    }

    private List<SourceContribution> toSourceContributions(List<RawSourceResult> rawResults) {
        if (rawResults.isEmpty()) {
            return List.of();
        }

        BigDecimal totalWeightPresent = rawResults.stream()
                .map(RawSourceResult::weight)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<SourceContribution> contributions = new ArrayList<>(rawResults.size());
        BigDecimal equalShare = BigDecimal.valueOf(100)
                .divide(BigDecimal.valueOf(rawResults.size()), 2, RoundingMode.HALF_UP);

        for (RawSourceResult r : rawResults) {
            BigDecimal share = totalWeightPresent.compareTo(BigDecimal.ZERO) > 0
                    ? r.weight().multiply(BigDecimal.valueOf(100))
                            .divide(totalWeightPresent, 2, RoundingMode.HALF_UP)
                    : equalShare;
            contributions.add(new SourceContribution(
                    r.source(),
                    r.score().setScale(2, RoundingMode.HALF_UP),
                    r.weight().setScale(2, RoundingMode.HALF_UP),
                    share,
                    r.count()
            ));
        }

        return contributions;
    }

    public Map<String, BigDecimal> loadSourceWeightMap() {
        Map<String, BigDecimal> map = new LinkedHashMap<>();
        map.put("LMS", DEFAULT_SOURCE_WEIGHT);
        map.put("EXAM", DEFAULT_SOURCE_WEIGHT);
        map.put("INTERNSHIP", DEFAULT_SOURCE_WEIGHT);
        map.put("MENTOR", DEFAULT_SOURCE_WEIGHT);

        if (scoreWeightRepo == null) {
            return map;
        }
        List<ScoreWeight> configured = scoreWeightRepo.findAllByOrderBySourceAsc();
        if (configured != null && !configured.isEmpty()) {
            for (ScoreWeight sw : configured) {
                if (sw.getSource() != null && sw.getWeight() != null) {
                    map.put(SourceType.normalizeWeightSource(sw.getSource()), sw.getWeight());
                }
            }
        }
        return map;
    }

    public Map<String, BigDecimal> loadMappingWeightMap(Collection<UUID> skillIds) {
        if (skillIds == null || skillIds.isEmpty() || mappingRepo == null) {
            return Collections.emptyMap();
        }
        List<SkillMapping> mappings = mappingRepo.findBySkillIdIn(skillIds);
        if (mappings == null || mappings.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, BigDecimal> map = new HashMap<>();
        for (SkillMapping mapping : mappings) {
            if (mapping.getSkill() == null || mapping.getSkill().getId() == null
                    || mapping.getSource() == null || mapping.getSourceCode() == null
                    || mapping.getWeight() == null) {
                continue;
            }
            map.put(mappingKey(mapping.getSkill().getId(), mapping.getSource(), mapping.getSourceCode()),
                    mapping.getWeight());
        }
        return map;
    }

    private Short computeTwoTierVerifiedScore(List<RawSourceResult> rawResults) {
        if (rawResults == null || rawResults.isEmpty()) {
            return null;
        }
        BigDecimal weightedSum = BigDecimal.ZERO;
        BigDecimal weightTotal = BigDecimal.ZERO;
        BigDecimal simpleSum = BigDecimal.ZERO;

        for (RawSourceResult r : rawResults) {
            weightedSum = weightedSum.add(r.score().multiply(r.weight()));
            weightTotal = weightTotal.add(r.weight());
            simpleSum = simpleSum.add(r.score());
        }

        BigDecimal result;
        if (weightTotal.compareTo(BigDecimal.ZERO) > 0) {
            result = weightedSum.divide(weightTotal, 0, RoundingMode.HALF_UP);
        } else {
            result = simpleSum.divide(BigDecimal.valueOf(rawResults.size()), 0, RoundingMode.HALF_UP);
        }
        return clampScore(result.shortValueExact());
    }

    private Short computeSelfScore(List<SkillEvidence> selfEvidences) {
        List<SkillEvidence> valid = selfEvidences.stream()
                .filter(e -> e.getScore() != null)
                .toList();
        if (valid.isEmpty()) {
            return null;
        }
        double avg = valid.stream()
                .mapToInt(SkillEvidence::getScore)
                .average()
                .orElse(0);
        return clampScore((short) Math.round(avg));
    }

    private CandidateCompositeScore saveCompositeSummary(UUID userId, List<SkillScore> scores, OffsetDateTime now) {
        List<Short> verifiedScores = scores.stream()
                .map(SkillScore::getVerifiedScore)
                .filter(Objects::nonNull)
                .toList();

        short overallScore = 0;
        if (!verifiedScores.isEmpty()) {
            BigDecimal sum = verifiedScores.stream()
                    .map(BigDecimal::valueOf)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            overallScore = clampScore(sum.divide(BigDecimal.valueOf(verifiedScores.size()), 0, RoundingMode.HALF_UP)
                    .shortValueExact());
        }
        String overallLevel = Level.fromScore(overallScore).label();

        CandidateCompositeScore entity = compositeScoreRepo.findById(userId)
                .orElseGet(() -> CandidateCompositeScore.builder().userId(userId).build());
        entity.setOverallScore(overallScore);
        entity.setLevel(overallLevel);
        entity.setVerifiedSkillCount(verifiedScores.size());
        entity.setUpdatedAt(now);
        return compositeScoreRepo.save(entity);
    }

    private static short clampScore(short score) {
        if (score < 0) return 0;
        if (score > 100) return 100;
        return score;
    }

    private static String mappingKey(UUID skillId, String source, String sourceCode) {
        return skillId + "|"
                + (source != null ? source.trim().toUpperCase(Locale.ROOT) : "") + "|"
                + (sourceCode != null ? sourceCode.trim().toUpperCase(Locale.ROOT) : "");
    }
}
