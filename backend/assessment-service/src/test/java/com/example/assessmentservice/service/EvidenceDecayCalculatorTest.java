package com.example.assessmentservice.service;

import com.example.assessmentservice.common.domain.Score;
import com.example.assessmentservice.entity.SkillEvidence;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EvidenceDecayCalculatorTest {

    private final EvidenceDecayCalculator calculator = new EvidenceDecayCalculator();

    @Test
    void calculateDecayedAverage_weightedWithTimeDecay_matchesHs01Formula() {
        List<SkillEvidence> evidences = List.of(
                SkillEvidence.builder()
                        .score((short) 80)
                        .weight(new BigDecimal("0.70"))
                        .verified(true)
                        .recordedAt(OffsetDateTime.now().minusDays(10))
                        .build(),
                SkillEvidence.builder()
                        .score((short) 60)
                        .weight(new BigDecimal("0.30"))
                        .verified(true)
                        .recordedAt(OffsetDateTime.now().minusDays(400))
                        .build()
        );

        Score result = calculator.calculateDecayedAverage(evidences);
        assertThat(result.value()).isEqualTo((short) 76);
    }

    @Test
    void calculateDecayedAverage_ignoresUnverifiedEvidences() {
        List<SkillEvidence> evidences = List.of(
                SkillEvidence.builder()
                        .score((short) 70)
                        .weight(BigDecimal.ONE)
                        .verified(true)
                        .recordedAt(OffsetDateTime.now().minusDays(5))
                        .build(),
                SkillEvidence.builder()
                        .score((short) 100)
                        .weight(BigDecimal.ONE)
                        .verified(false)
                        .recordedAt(OffsetDateTime.now())
                        .build()
        );

        assertThat(calculator.calculateDecayedAverage(evidences).value()).isEqualTo((short) 70);
    }
}
