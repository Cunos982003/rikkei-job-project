package com.example.assessmentservice.service;

import com.example.assessmentservice.common.domain.Score;
import com.example.assessmentservice.entity.SkillEvidence;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Domain service for calculating weighted evidence averages with time decay.
 */
@Service
public class EvidenceDecayCalculator {

    /**
     * Calculate weighted average score from verified evidences:
     * sum(score * weight * timeDecay) / sum(weight * timeDecay).
     */
    public Score calculateDecayedAverage(List<SkillEvidence> verifiedEvidences) {
        if (verifiedEvidences == null || verifiedEvidences.isEmpty()) {
            return Score.ZERO;
        }

        BigDecimal weightedSum = BigDecimal.ZERO;
        BigDecimal totalWeight = BigDecimal.ZERO;
        for (SkillEvidence evidence : verifiedEvidences) {
            if (evidence == null || !evidence.isVerified() || evidence.getScore() == null) {
                continue;
            }
            BigDecimal combinedWeight = evidence.getCombinedWeight();
            weightedSum = weightedSum.add(BigDecimal.valueOf(evidence.getScore()).multiply(combinedWeight));
            totalWeight = totalWeight.add(combinedWeight);
        }

        if (totalWeight.compareTo(BigDecimal.ZERO) <= 0) {
            return Score.ZERO;
        }

        BigDecimal avg = weightedSum.divide(totalWeight, 0, RoundingMode.HALF_UP);
        return Score.of(avg.shortValueExact());
    }
}