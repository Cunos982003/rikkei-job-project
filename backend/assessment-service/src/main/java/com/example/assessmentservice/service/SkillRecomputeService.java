package com.example.assessmentservice.service;

import com.example.assessmentservice.client.JobMatchStaleClient;
import com.example.assessmentservice.common.domain.UserId;
import com.example.assessmentservice.skill.application.dto.ExternalRecordDto;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillMapping;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.entity.SkillScoreId;
import com.example.assessmentservice.metrics.AssessmentMetrics;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Transactional
public class SkillRecomputeService {

    private final SkillMappingRepository mappingRepo;
    private final SkillEvidenceRepository evidenceRepo;
    private final SkillScoreRepository scoreRepo;
    private final SkillRepository skillRepo;
    private final EvidenceDecayCalculator decayCalculator;
    private JobMatchStaleClient jobMatchStaleClient;
    private CompositeScoreService compositeScoreService;
    private AssessmentMetrics assessmentMetrics;

    @Autowired(required = false)
    public void setJobMatchStaleClient(JobMatchStaleClient jobMatchStaleClient) {
        this.jobMatchStaleClient = jobMatchStaleClient;
    }

    @Autowired(required = false)
    public void setCompositeScoreService(CompositeScoreService compositeScoreService) {
        this.compositeScoreService = compositeScoreService;
    }

    @Autowired(required = false)
    public void setAssessmentMetrics(AssessmentMetrics assessmentMetrics) {
        this.assessmentMetrics = assessmentMetrics;
    }

    public SkillRecomputeService(
            SkillMappingRepository mappingRepo,
            SkillEvidenceRepository evidenceRepo,
            SkillScoreRepository scoreRepo,
            SkillRepository skillRepo,
            EvidenceDecayCalculator decayCalculator) {
        this.mappingRepo = mappingRepo;
        this.evidenceRepo = evidenceRepo;
        this.scoreRepo = scoreRepo;
        this.skillRepo = skillRepo;
        this.decayCalculator = decayCalculator;
    }

    public void recomputeSkills(UUID userId, List<ExternalRecordDto> externalRecords) {
        recomputeSkills(UserId.of(userId), externalRecords);
    }

    public void recomputeSkills(UserId userId, List<ExternalRecordDto> externalRecords) {
        if (assessmentMetrics != null) {
            assessmentMetrics.recordVoid(AssessmentMetrics.OperationType.SKILL_RECOMPUTE,
                    () -> doRecomputeSkills(userId, externalRecords));
        } else {
            doRecomputeSkills(userId, externalRecords);
        }
    }

    /**
     * M2-01: Ghi nhận SkillEvidence từ khóa học LMS trực tiếp cho (userId, skill)
     * mà KHÔNG chèn dòng mới vào bảng cấu hình toàn cục {@code skill_mappings}.
     */
    public void recordLmsEvidenceAndRecompute(UUID userId, Skill skill, ExternalRecordDto record) {
        if (userId == null || skill == null || skill.getId() == null || record == null) {
            return;
        }
        UserId domainUserId = UserId.of(userId);
        if (assessmentMetrics != null) {
            assessmentMetrics.recordVoid(AssessmentMetrics.OperationType.SKILL_RECOMPUTE,
                    () -> doRecordLmsEvidenceAndRecompute(domainUserId, skill, record));
        } else {
            doRecordLmsEvidenceAndRecompute(domainUserId, skill, record);
        }
    }

    private void doRecordLmsEvidenceAndRecompute(UserId userId, Skill skill, ExternalRecordDto record) {
        BigDecimal weight = mappingRepo.findBySourceAndSourceCode(record.source(), record.sourceCode()).stream()
                .filter(m -> m.getSkill() != null && skill.getId().equals(m.getSkill().getId()))
                .map(SkillMapping::getWeight)
                .filter(w -> w != null)
                .findFirst()
                .orElse(BigDecimal.ONE);
        saveOrReplaceEvidence(userId, skill, weight, record);
        recomputeUserSkillScores(userId);
    }

    private void doRecomputeSkills(UserId userId, List<ExternalRecordDto> externalRecords) {
        if (externalRecords != null) {
            for (ExternalRecordDto record : externalRecords) {
                List<SkillMapping> mappings = mappingRepo.findBySourceAndSourceCode(record.source(), record.sourceCode());
                for (SkillMapping mapping : mappings) {
                    createOrUpdateEvidence(userId, mapping, record);
                }
            }
        }
        recomputeUserSkillScores(userId);
    }

    private void recomputeUserSkillScores(UserId userId) {
        if (compositeScoreService != null) {
            recomputeComposite(userId.value());
            return;
        }

        List<SkillEvidence> allEvidences = evidenceRepo.findByUserId(userId.value());
        Map<UUID, List<SkillEvidence>> evidencesBySkill = allEvidences.stream()
                .collect(Collectors.groupingBy(e -> e.getSkill().getId()));

        Map<String, BigDecimal> weightByKey = loadWeightMap(evidencesBySkill.keySet());

        for (Map.Entry<UUID, List<SkillEvidence>> entry : evidencesBySkill.entrySet()) {
            UUID skillId = entry.getKey();
            List<SkillEvidence> evidences = entry.getValue();
            recalculateScore(userId, skillId, evidences, weightByKey);
        }

        if (jobMatchStaleClient != null && !evidencesBySkill.isEmpty()) {
            markStaleAfterCommit(userId.value());
        }
    }

    public void recomputeComposite(UUID userId) {
        if (compositeScoreService == null) {
            return;
        }
        var composite = compositeScoreService.recomputeComposite(userId);
        if (jobMatchStaleClient != null && composite != null) {
            markStaleAfterCommit(userId);
        }
    }

    private void markStaleAfterCommit(UUID userId) {
        Runnable action = () -> jobMatchStaleClient.markStaleForUser(userId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private Map<String, BigDecimal> loadWeightMap(java.util.Collection<UUID> skillIds) {
        if (skillIds == null || skillIds.isEmpty()) {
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

    private static String mappingKey(UUID skillId, String source, String sourceCode) {
        return skillId + "|"
                + (source != null ? source.trim().toUpperCase(Locale.ROOT) : "") + "|"
                + (sourceCode != null ? sourceCode.trim().toUpperCase(Locale.ROOT) : "");
    }

    private void createOrUpdateEvidence(UserId userId, SkillMapping mapping, ExternalRecordDto record) {
        BigDecimal weight = mapping.getWeight() != null ? mapping.getWeight() : BigDecimal.ONE;
        saveOrReplaceEvidence(userId, mapping.getSkill(), weight, record);
    }

    private void saveOrReplaceEvidence(UserId userId, Skill skill, BigDecimal weight, ExternalRecordDto record) {
        short evidenceScore = record.score();

        evidenceRepo.deleteByUserSkillSourceRef(userId.value(), skill.getId(), record.source(), record.sourceCode());

        SkillEvidence evidence = SkillEvidence.builder()
                .userId(userId.value())
                .skill(skill)
                .source(record.source())
                .sourceRef(record.sourceCode())
                .title(record.title())
                .score(evidenceScore)
                .recordedAt(record.recordedAt())
                .verified(true)
                .weight(weight != null ? weight : BigDecimal.ONE)
                .build();
        evidenceRepo.save(evidence);
    }

    private void recalculateScore(
            UserId userId,
            UUID skillId,
            List<SkillEvidence> evidences,
            Map<String, BigDecimal> weightByKey) {
        for (SkillEvidence evidence : evidences) {
            if (evidence.isVerified()) {
                BigDecimal weight = weightByKey.getOrDefault(
                        mappingKey(skillId, evidence.getSource(), evidence.getSourceRef()),
                        BigDecimal.ONE);
                evidence.setWeight(weight);
            }
        }

        SkillScoreId scoreId = new SkillScoreId(userId.value(), skillId);
        SkillScore score = scoreRepo.findById(scoreId).orElse(SkillScore.builder()
                .userId(userId.value())
                .skillId(skillId)
                .build());

        score.recalculate(evidences);
        scoreRepo.save(score);
    }
}