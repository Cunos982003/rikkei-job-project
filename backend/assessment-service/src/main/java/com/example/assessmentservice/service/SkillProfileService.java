package com.example.assessmentservice.service;

import com.example.assessmentservice.common.domain.Level;
import com.example.assessmentservice.common.domain.Score;
import com.example.assessmentservice.common.domain.UserId;
import com.example.assessmentservice.dto.SelfSkillDto;
import com.example.assessmentservice.entity.Skill;
import com.example.assessmentservice.entity.SkillEvidence;
import com.example.assessmentservice.entity.SkillMapping;
import com.example.assessmentservice.entity.SkillScore;
import com.example.assessmentservice.metrics.AssessmentMetrics;
import com.example.assessmentservice.repository.SkillEvidenceRepository;
import com.example.assessmentservice.repository.SkillMappingRepository;
import com.example.assessmentservice.repository.SkillRepository;
import com.example.assessmentservice.repository.SkillScoreRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Application service for self-skills management.
 * Extracted from ProfileService as part of service decomposition (Task 4.2).
 */
@Service
@RequiredArgsConstructor
public class SkillProfileService {

    private final SkillEvidenceRepository evidenceRepo;
    private final SkillScoreRepository scoreRepo;
    private final SkillRepository skillRepo;
    private final ObjectMapper objectMapper;
    private SkillMappingRepository mappingRepo;
    private AssessmentMetrics assessmentMetrics;

    @Autowired(required = false)
    public void setMappingRepo(SkillMappingRepository mappingRepo) {
        this.mappingRepo = mappingRepo;
    }

    @Autowired(required = false)
    public void setAssessmentMetrics(AssessmentMetrics assessmentMetrics) {
        this.assessmentMetrics = assessmentMetrics;
    }

    @Transactional
    public void upsertSelfSkills(UUID userId, List<SelfSkillDto> skills) {
        upsertSelfSkills(UserId.of(userId), skills);
    }

    @Transactional
    public void upsertSelfSkills(UserId userId, List<SelfSkillDto> skills) {
        if (assessmentMetrics != null) {
            assessmentMetrics.recordVoid(AssessmentMetrics.OperationType.SELF_ASSESSMENT,
                    () -> doUpsertSelfSkills(userId, skills));
        } else {
            doUpsertSelfSkills(userId, skills);
        }
    }

    private void doUpsertSelfSkills(UserId userId, List<SelfSkillDto> skills) {
        if (skills == null || skills.isEmpty()) {
            return;
        }

        for (SelfSkillDto dto : skills) {
            if (dto.getSkillId() == null) {
                throw new IllegalArgumentException("skillId must not be null");
            }

            if (dto.getSelfScore() == null || dto.getSelfScore() < 0 || dto.getSelfScore() > 100) {
                throw new IllegalArgumentException("Điểm kỹ năng phải nằm trong khoảng từ 0 đến 100");
            }

            Skill skill = skillRepo.findById(dto.getSkillId())
                    .orElseThrow(() -> new IllegalArgumentException("Skill not found: " + dto.getSkillId()));

            SkillEvidence evidence = evidenceRepo.findByUserIdAndSkillIdAndSourceAndSourceRef(
                    userId.value(), skill.getId(), "SELF", "SELF_" + skill.getCode())
                    .orElseGet(() -> SkillEvidence.builder()
                            .userId(userId.value())
                            .skill(skill)
                            .source("SELF")
                            .sourceRef("SELF_" + skill.getCode())
                            .title("Self-reported " + skill.getName())
                            .verified(false)
                            .build());

            evidence.updateScore(Score.of(dto.getSelfScore().shortValue()));
            evidenceRepo.save(evidence);

            SkillScore score = scoreRepo.findByUserIdAndSkillId(userId.value(), skill.getId())
                    .orElseGet(() -> SkillScore.builder()
                            .userId(userId.value())
                            .skillId(skill.getId())
                            .build());

            if (score.getVerifiedScore() == null) {
                List<SkillEvidence> allEvidences = evidenceRepo.findByUserIdAndSkillId(userId.value(), skill.getId());
                boolean hasVerifiedEvidence = allEvidences.stream().anyMatch(SkillEvidence::isVerified);
                if (hasVerifiedEvidence) {
                    if (mappingRepo != null) {
                        Map<String, BigDecimal> weightMap = mappingRepo.findBySkillId(skill.getId()).stream()
                                .filter(m -> m.getSource() != null && m.getSourceCode() != null && m.getWeight() != null)
                                .collect(Collectors.toMap(
                                        m -> m.getSource().trim().toUpperCase(Locale.ROOT) + "|"
                                                + m.getSourceCode().trim().toUpperCase(Locale.ROOT),
                                        SkillMapping::getWeight,
                                        (a, b) -> a));
                        for (SkillEvidence ev : allEvidences) {
                            if (ev.isVerified() && ev.getSource() != null && ev.getSourceRef() != null) {
                                String key = ev.getSource().trim().toUpperCase(Locale.ROOT) + "|"
                                        + ev.getSourceRef().trim().toUpperCase(Locale.ROOT);
                                ev.setWeight(weightMap.getOrDefault(key, BigDecimal.ONE));
                            }
                        }
                    }
                    score.recalculate(allEvidences);
                }
            }
            // Always update self_score without overwriting existing weighted verified_score or Admin adjustments
            score.setSelfScore(dto.getSelfScore().shortValue());
            score.setLevel(Level.fromScore(score.getVerifiedScore()).label());
            score.setUpdatedAt(OffsetDateTime.now());
            scoreRepo.save(score);
        }
    }

    /**
     * Upsert self-skills from JSON string (for staff edit self_skills).
     * JSON format: [{"skillId": "uuid", "selfScore": 80}, ...]
     */
    @Transactional
    public void upsertSelfSkillsFromJson(UUID userId, String json) {
        upsertSelfSkillsFromJson(UserId.of(userId), json);
    }

    @Transactional
    public void upsertSelfSkillsFromJson(UserId userId, String json) {
        try {
            List<SelfSkillDto> skills = objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, SelfSkillDto.class));
            upsertSelfSkills(userId, skills);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid self_skills JSON: " + e.getMessage(), e);
        }
    }
}