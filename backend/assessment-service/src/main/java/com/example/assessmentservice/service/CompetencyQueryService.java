package com.example.assessmentservice.service;

import com.example.assessmentservice.common.domain.Level;
import com.example.assessmentservice.dto.BadgeSummaryDto;
import com.example.assessmentservice.dto.CompetencyProfileResponse;
import com.example.assessmentservice.dto.SkillCompetencyDto;
import com.example.assessmentservice.entity.BadgeRule;
import com.example.assessmentservice.entity.CandidateCompositeScore;
import com.example.assessmentservice.entity.ProfileBadge;
import com.example.assessmentservice.entity.ScoreAdjustment;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.repository.BadgeRuleRepository;
import com.example.assessmentservice.repository.CandidateCompositeScoreRepository;
import com.example.assessmentservice.repository.ProfileBadgeRepository;
import com.example.assessmentservice.repository.ScoreAdjustmentRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CompetencyQueryService {

    private final BadgeRuleRepository badgeRuleRepo;
    private final ProfileBadgeRepository profileBadgeRepo;
    private final CandidateCompositeScoreRepository compositeScoreRepo;
    private final SkillScoreRepository skillScoreRepo;
    private final SkillRepository skillRepo;
    private final SkillEvidenceRepository evidenceRepo;
    private final ScoreAdjustmentRepository adjustmentRepo;
    private final CompositeScoreService compositeScoreService;

    @Transactional(readOnly = true)
    public List<BadgeSummaryDto> getBadges(UUID userId) {
        List<BadgeRule> rules = badgeRuleRepo.findAllByOrderByCodeAsc();
        if (rules.isEmpty()) {
            return List.of();
        }

        Map<UUID, Skill> skillsById = skillRepo.findAll().stream()
                .collect(Collectors.toMap(Skill::getId, s -> s, (a, b) -> a));

        List<ProfileBadge> userBadges = profileBadgeRepo.findByUserIdOrderByGrantedAtDesc(userId);
        Map<UUID, ProfileBadge> activeByRule = new HashMap<>();
        Map<UUID, ProfileBadge> latestRevokedByRule = new HashMap<>();

        for (ProfileBadge pb : userBadges) {
            if (pb.getRevokedAt() == null) {
                activeByRule.putIfAbsent(pb.getBadgeRuleId(), pb);
            } else {
                latestRevokedByRule.putIfAbsent(pb.getBadgeRuleId(), pb);
            }
        }

        List<BadgeSummaryDto> result = new ArrayList<>(rules.size());
        for (BadgeRule rule : rules) {
            ProfileBadge active = activeByRule.get(rule.getId());
            ProfileBadge revoked = latestRevokedByRule.get(rule.getId());
            boolean granted = active != null;
            Skill linkedSkill = rule.getSkillId() != null ? skillsById.get(rule.getSkillId()) : null;

            result.add(new BadgeSummaryDto(
                    rule.getId(),
                    rule.getCode(),
                    resolveRuleName(rule),
                    resolveRuleIcon(rule),
                    resolveRuleDescription(rule, linkedSkill),
                    rule.getRuleJson(),
                    granted,
                    granted ? active.getGrantedType() : null,
                    granted ? active.getGrantedAt() : null,
                    !granted && revoked != null ? revoked.getRevokedAt() : null,
                    granted ? active.getGrantReason() : null,
                    !granted && revoked != null ? revoked.getRevokeReason() : null
            ));
        }

        // Granted badges first, then locked badges by code
        result.sort(Comparator.comparing(BadgeSummaryDto::granted).reversed()
                .thenComparing(BadgeSummaryDto::code, Comparator.nullsLast(String::compareTo)));
        return result;
    }

    @Transactional(readOnly = true)
    public CompetencyProfileResponse getCompetency(UUID userId) {
        List<SkillScore> scores = skillScoreRepo.findByUserId(userId);
        Map<UUID, Skill> skillsById = skillRepo.findAll().stream()
                .collect(Collectors.toMap(Skill::getId, s -> s, (a, b) -> a));
        List<SkillEvidence> allEvidences = evidenceRepo.findByUserId(userId);
        Map<UUID, ScoreAdjustment> activeAdjustments = adjustmentRepo.findByUserIdAndRemovedAtIsNull(userId).stream()
                .collect(Collectors.toMap(ScoreAdjustment::getSkillId, a -> a, (a, b) -> a));

        Map<UUID, List<SkillEvidence>> verifiedBySkill = new HashMap<>();
        Set<UUID> allSkillIds = new LinkedHashSet<>();
        scores.forEach(s -> allSkillIds.add(s.getSkillId()));
        activeAdjustments.keySet().forEach(allSkillIds::add);

        for (SkillEvidence ev : allEvidences) {
            if (ev.getSkill() == null || ev.getSkill().getId() == null) {
                continue;
            }
            UUID sid = ev.getSkill().getId();
            allSkillIds.add(sid);
            if (ev.isVerified()) {
                verifiedBySkill.computeIfAbsent(sid, ignored -> new ArrayList<>()).add(ev);
            }
        }

        Map<String, BigDecimal> mappingWeights = compositeScoreService.loadMappingWeightMap(allSkillIds);
        Map<String, BigDecimal> sourceWeights = compositeScoreService.loadSourceWeightMap();

        List<SkillCompetencyDto> skillDtos = new ArrayList<>();
        for (SkillScore score : scores) {
            Skill skill = skillsById.get(score.getSkillId());
            if (skill == null) {
                continue;
            }
            List<SkillEvidence> verified = verifiedBySkill.getOrDefault(skill.getId(), List.of());
            for (SkillEvidence ev : verified) {
                String key = skill.getId() + "|"
                        + (ev.getSource() != null ? ev.getSource().trim().toUpperCase(Locale.ROOT) : "") + "|"
                        + (ev.getSourceRef() != null ? ev.getSourceRef().trim().toUpperCase(Locale.ROOT) : "");
                ev.setWeight(mappingWeights.getOrDefault(key, BigDecimal.ONE));
            }

            List<CompositeScoreService.SourceContribution> contributions =
                    compositeScoreService.computeSourceContributions(verified, sourceWeights);
            ScoreAdjustment activeAdj = activeAdjustments.get(skill.getId());

            skillDtos.add(new SkillCompetencyDto(
                    skill.getId(),
                    skill.getCode(),
                    skill.getName(),
                    skill.getGroup(),
                    score.getVerifiedScore(),
                    score.getSelfScore(),
                    score.getLevel() != null ? score.getLevel().label() : Level.CO_BAN.label(),
                    activeAdj != null,
                    activeAdj != null ? activeAdj.getReason() : null,
                    activeAdj != null ? activeAdj.getCreatedAt() : null,
                    contributions
            ));
        }

        skillDtos.sort(Comparator
                .comparing(SkillCompetencyDto::verifiedScore, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(SkillCompetencyDto::skillName, Comparator.nullsLast(String::compareTo)));

        CandidateCompositeScore storedSummary = compositeScoreRepo.findById(userId).orElse(null);
        short overallScore;
        String overallLevel;
        int verifiedCount;
        OffsetDateTime updatedAt;

        if (storedSummary != null) {
            overallScore = storedSummary.getOverallScore();
            overallLevel = storedSummary.getLevel();
            verifiedCount = storedSummary.getVerifiedSkillCount();
            updatedAt = storedSummary.getUpdatedAt();
        } else {
            List<Short> verifiedScores = scores.stream()
                    .map(SkillScore::getVerifiedScore)
                    .filter(Objects::nonNull)
                    .toList();
            verifiedCount = verifiedScores.size();
            if (verifiedScores.isEmpty()) {
                overallScore = 0;
            } else {
                BigDecimal sum = verifiedScores.stream()
                        .map(BigDecimal::valueOf)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                overallScore = sum.divide(BigDecimal.valueOf(verifiedScores.size()), 0, RoundingMode.HALF_UP)
                        .shortValueExact();
            }
            overallLevel = Level.fromScore(overallScore).label();
            updatedAt = scores.stream()
                    .map(SkillScore::getUpdatedAt)
                    .filter(Objects::nonNull)
                    .max(OffsetDateTime::compareTo)
                    .orElse(null);
        }

        return new CompetencyProfileResponse(
                userId,
                overallScore,
                overallLevel,
                verifiedCount,
                updatedAt,
                getBadges(userId),
                skillDtos
        );
    }

    private String resolveRuleName(BadgeRule rule) {
        if (rule.getName() != null && !rule.getName().isBlank()) {
            return rule.getName();
        }
        return rule.getCode();
    }

    private String resolveRuleIcon(BadgeRule rule) {
        if (rule.getIcon() != null && !rule.getIcon().isBlank()) {
            return rule.getIcon();
        }
        String code = rule.getCode() != null ? rule.getCode().toUpperCase(Locale.ROOT) : "";
        if (code.contains("IOC")) {
            return "🚀";
        }
        if (code.contains("JAVA")) {
            return "☕";
        }
        return "🏅";
    }

    private String resolveRuleDescription(BadgeRule rule, Skill linkedSkill) {
        if (rule.getDescription() != null && !rule.getDescription().isBlank()) {
            return rule.getDescription();
        }
        if (rule.getCode() != null && rule.getCode().toUpperCase(Locale.ROOT).contains("IOC")) {
            return "Hoàn thành kỳ thực tập IOC với điểm tổng kết >= 7.0";
        }
        String skillLabel = linkedSkill != null ? linkedSkill.getName() : "kỹ năng liên quan";
        String minScoreLabel = rule.getMinScore() != null ? rule.getMinScore().stripTrailingZeros().toPlainString() : "0";
        String taskSuffix = rule.isNeedInternshipTask() ? " và có ít nhất 1 task thực tập được nghiệm thu" : "";
        return String.format("Đạt điểm %s >= %s%s", skillLabel, minScoreLabel, taskSuffix);
    }
}
