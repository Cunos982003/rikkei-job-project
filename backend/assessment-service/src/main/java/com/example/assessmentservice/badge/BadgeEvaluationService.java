package com.example.assessmentservice.badge;

import com.example.assessmentservice.client.AssessmentNotificationClient;
import com.example.assessmentservice.client.ProfileServiceClient;
import com.example.assessmentservice.common.domain.SourceType;
import com.example.assessmentservice.entity.BadgeRule;
import com.example.assessmentservice.entity.ProfileBadge;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.repository.BadgeRuleRepository;
import com.example.assessmentservice.repository.ProfileBadgeRepository;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import com.example.assessmentservice.service.CompositeScoreService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * Evaluates DG-03 verified badge rules after skill and composite score recomputation.
 * Automatically grants AUTO badges when rules are met and revokes AUTO badges when
 * candidates fall below thresholds, preserving full grant/revoke history and never
 * revoking MANUAL admin badges automatically.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class BadgeEvaluationService implements CompositeScoreService.BadgeEvaluationHook {

    private static final String TYPE_SKILL_THRESHOLD = "SKILL_THRESHOLD";
    private static final String TYPE_IOC_COMPLETION = "IOC_COMPLETION";
    private static final String GRANTED_AUTO = "AUTO";

    private final BadgeRuleRepository badgeRuleRepo;
    private final ProfileBadgeRepository profileBadgeRepo;
    private final SkillScoreRepository skillScoreRepo;
    private final SkillEvidenceRepository skillEvidenceRepo;
    private final SkillRepository skillRepo;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private ProfileServiceClient profileServiceClient;

    @Autowired(required = false)
    private AssessmentNotificationClient notificationClient;

    @Override
    @Transactional
    public void evaluateForUser(UUID userId) {
        if (userId == null) {
            return;
        }

        List<BadgeRule> rules = badgeRuleRepo.findAllByOrderByCodeAsc();
        if (rules.isEmpty()) {
            return;
        }

        Map<UUID, Short> verifiedScoresBySkill = new HashMap<>();
        for (SkillScore score : skillScoreRepo.findByUserId(userId)) {
            if (score.getVerifiedScore() != null) {
                verifiedScoresBySkill.put(score.getSkillId(), score.getVerifiedScore());
            }
        }

        Map<UUID, Set<String>> verifiedSourcesBySkill = new HashMap<>();
        for (SkillEvidence evidence : skillEvidenceRepo.findByUserId(userId)) {
            if (!evidence.isVerified() || evidence.getSkill() == null || evidence.getSkill().getId() == null) {
                continue;
            }
            String normalizedSource = SourceType.normalizeWeightSource(evidence.getSource());
            if (normalizedSource == null || SourceType.SELF.name().equals(normalizedSource)) {
                continue;
            }
            verifiedSourcesBySkill
                    .computeIfAbsent(evidence.getSkill().getId(), ignored -> new HashSet<>())
                    .add(normalizedSource);
        }

        Map<String, UUID> skillIdsByCode = new HashMap<>();
        for (Skill skill : skillRepo.findAll()) {
            if (skill.getCode() != null && skill.getId() != null) {
                skillIdsByCode.put(skill.getCode().trim().toUpperCase(Locale.ROOT), skill.getId());
            }
        }

        List<Double> normalizedInternshipScores;
        boolean hasInternshipTask;
        if (profileServiceClient != null) {
            ProfileServiceClient.InternshipSummary summary = profileServiceClient.getInternshipSummary(userId);
            normalizedInternshipScores = summary != null && summary.normalizedFinalScores() != null
                    ? summary.normalizedFinalScores()
                    : List.of();
            hasInternshipTask = summary != null && summary.hasAnyInternshipTask();
        } else {
            normalizedInternshipScores = loadNormalizedInternshipScores(userId);
            hasInternshipTask = hasAnyInternshipTask(userId);
        }

        Map<UUID, ProfileBadge> activeByRuleId = new HashMap<>();
        Set<UUID> manuallyRevokedRuleIds = new HashSet<>();
        for (ProfileBadge badge : profileBadgeRepo.findByUserId(userId)) {
            if (badge.getRevokedAt() == null) {
                activeByRuleId.putIfAbsent(badge.getBadgeRuleId(), badge);
            } else if (badge.getRevokeAdminId() != null) {
                manuallyRevokedRuleIds.add(badge.getBadgeRuleId());
            }
        }

        OffsetDateTime now = OffsetDateTime.now();
        for (BadgeRule rule : rules) {
            boolean eligible = evaluateRule(
                    rule,
                    verifiedScoresBySkill,
                    verifiedSourcesBySkill,
                    skillIdsByCode,
                    normalizedInternshipScores,
                    hasInternshipTask
            );

            ProfileBadge activeBadge = activeByRuleId.get(rule.getId());
            if (eligible) {
                if (activeBadge == null && !manuallyRevokedRuleIds.contains(rule.getId())) {
                    ProfileBadge granted = ProfileBadge.builder()
                            .userId(userId)
                            .badgeRuleId(rule.getId())
                            .grantedType(GRANTED_AUTO)
                            .grantedAt(now)
                            .grantReason("Đạt điều kiện tự động: " + ruleDisplayName(rule))
                            .build();
                    ProfileBadge saved = profileBadgeRepo.saveAndFlush(granted);
                    notifyAutoBadgeChanged(userId, ruleDisplayName(rule), saved.getId(), true);
                }
            } else if (activeBadge != null && GRANTED_AUTO.equalsIgnoreCase(activeBadge.getGrantedType())) {
                activeBadge.setRevokedAt(now);
                activeBadge.setRevokeReason("Không còn đáp ứng điều kiện tự động: " + ruleDisplayName(rule));
                ProfileBadge saved = profileBadgeRepo.saveAndFlush(activeBadge);
                notifyAutoBadgeChanged(userId, ruleDisplayName(rule), saved.getId(), false);
            }
        }
    }

    private void notifyAutoBadgeChanged(UUID userId, String badgeName, UUID profileBadgeId, boolean earned) {
        if (notificationClient == null || userId == null) return;
        Runnable send = () -> notificationClient.sendNotification(
                userId,
                "CANDIDATE",
                "BADGE_UPDATED",
                earned ? "Chúc mừng! Bạn vừa đạt huy hiệu mới" : "Cập nhật trạng thái huy hiệu tự động",
                earned
                        ? "Bạn vừa đạt đủ điều kiện và nhận được huy hiệu \"" + badgeName + "\" trên hồ sơ năng lực."
                        : "Huy hiệu tự động \"" + badgeName + "\" tạm thu hồi do điểm kỹ năng hiện tại chưa đáp ứng ngưỡng quy định.",
                "/candidate/profile",
                Map.of("kind", earned ? "BADGE_AUTO_GRANTED" : "BADGE_AUTO_REVOKED", "badgeName", badgeName),
                (earned ? "badge-auto-grant:" : "badge-auto-revoke:") + profileBadgeId);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            send.run();
                        }
                    });
        } else {
            send.run();
        }
    }

    private boolean evaluateRule(
            BadgeRule rule,
            Map<UUID, Short> verifiedScoresBySkill,
            Map<UUID, Set<String>> verifiedSourcesBySkill,
            Map<String, UUID> skillIdsByCode,
            List<Double> normalizedInternshipScores,
            boolean hasInternshipTask
    ) {
        String ruleJson = rule.getRuleJson();
        if (ruleJson != null && !ruleJson.isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(ruleJson);
                String type = root.path("type").asText("");
                if (TYPE_SKILL_THRESHOLD.equalsIgnoreCase(type)) {
                    return evaluateSkillThresholdRule(
                            rule, root, verifiedScoresBySkill, verifiedSourcesBySkill, skillIdsByCode, hasInternshipTask);
                }
                if (TYPE_IOC_COMPLETION.equalsIgnoreCase(type)) {
                    double minFinalScore = root.hasNonNull("minFinalScore")
                            ? root.get("minFinalScore").asDouble(7.0)
                            : 7.0;
                    return normalizedInternshipScores.stream().anyMatch(score -> score >= minFinalScore);
                }
                log.warn("Unsupported ruleJson type '{}' on badge rule {}", type, rule.getCode());
            } catch (Exception ex) {
                log.warn("Failed to parse ruleJson for badge rule {}: {}", rule.getCode(), ex.getMessage());
            }
        }

        return evaluateLegacyRule(rule, verifiedScoresBySkill, hasInternshipTask);
    }

    private boolean evaluateSkillThresholdRule(
            BadgeRule rule,
            JsonNode root,
            Map<UUID, Short> verifiedScoresBySkill,
            Map<UUID, Set<String>> verifiedSourcesBySkill,
            Map<String, UUID> skillIdsByCode,
            boolean hasInternshipTask
    ) {
        boolean needInternshipTask = root.hasNonNull("needInternshipTask")
                ? root.get("needInternshipTask").asBoolean(rule.isNeedInternshipTask())
                : rule.isNeedInternshipTask();
        if (needInternshipTask && !hasInternshipTask) {
            return false;
        }

        double minScore = root.hasNonNull("minScore")
                ? root.get("minScore").asDouble()
                : (rule.getMinScore() != null ? rule.getMinScore().doubleValue() : 0.0);
        int minSources = root.hasNonNull("minSources") ? Math.max(1, root.get("minSources").asInt(1)) : 1;

        List<UUID> targetSkillIds = resolveTargetSkillIds(rule, root, skillIdsByCode);
        for (UUID skillId : targetSkillIds) {
            Short score = verifiedScoresBySkill.get(skillId);
            if (score == null || score < minScore) {
                continue;
            }
            int distinctSources = verifiedSourcesBySkill.getOrDefault(skillId, Set.of()).size();
            if (distinctSources >= minSources) {
                return true;
            }
        }
        return false;
    }

    private boolean evaluateLegacyRule(
            BadgeRule rule,
            Map<UUID, Short> verifiedScoresBySkill,
            boolean hasInternshipTask
    ) {
        if (rule.isNeedInternshipTask() && !hasInternshipTask) {
            return false;
        }
        if (rule.getSkillId() == null) {
            return false;
        }
        Short score = verifiedScoresBySkill.get(rule.getSkillId());
        if (score == null) {
            return false;
        }
        double minScore = rule.getMinScore() != null ? rule.getMinScore().doubleValue() : 0.0;
        return score >= minScore;
    }

    private List<UUID> resolveTargetSkillIds(BadgeRule rule, JsonNode root, Map<String, UUID> skillIdsByCode) {
        List<UUID> ids = new ArrayList<>();
        JsonNode codesNode = root.get("skillCodes");
        if (codesNode != null && codesNode.isArray()) {
            for (JsonNode codeNode : codesNode) {
                if (!codeNode.isTextual()) {
                    continue;
                }
                UUID id = skillIdsByCode.get(codeNode.asText().trim().toUpperCase(Locale.ROOT));
                if (id != null && !ids.contains(id)) {
                    ids.add(id);
                }
            }
        }
        if (ids.isEmpty() && rule.getSkillId() != null) {
            ids.add(rule.getSkillId());
        }
        return ids;
    }

    private List<Double> loadNormalizedInternshipScores(UUID userId) {
        if (profileServiceClient != null) {
            return profileServiceClient.getInternshipSummary(userId).normalizedFinalScores();
        }
        try {
            List<BigDecimal> rawScores = jdbcTemplate.queryForList(
                    "SELECT final_score FROM internships WHERE user_id = ? AND final_score IS NOT NULL",
                    BigDecimal.class,
                    userId
            );
            List<Double> normalized = new ArrayList<>(rawScores.size());
            for (BigDecimal raw : rawScores) {
                if (raw == null) {
                    continue;
                }
                double val = raw.doubleValue();
                normalized.add(val > 10.0 ? val / 10.0 : val);
            }
            return normalized;
        } catch (DataAccessException ex) {
            log.debug("Could not query internships table for user {}: {}", userId, ex.getMessage());
            return List.of();
        }
    }

    private boolean hasAnyInternshipTask(UUID userId) {
        if (profileServiceClient != null) {
            return profileServiceClient.getInternshipSummary(userId).hasAnyInternshipTask();
        }
        try {
            Integer count = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM internship_tasks t
                    JOIN internships i ON i.id = t.internship_id
                    WHERE i.user_id = ?
                    """,
                    Integer.class,
                    userId
            );
            return count != null && count > 0;
        } catch (DataAccessException ex) {
            log.debug("Could not query internship_tasks table for user {}: {}", userId, ex.getMessage());
            return false;
        }
    }

    private String ruleDisplayName(BadgeRule rule) {
        if (rule.getName() != null && !rule.getName().isBlank()) {
            return rule.getName();
        }
        return rule.getCode();
    }
}
