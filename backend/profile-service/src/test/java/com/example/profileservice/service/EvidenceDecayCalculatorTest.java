package com.example.profileservice.service;

import com.example.profileservice.common.domain.Score;
import com.example.profileservice.entity.SkillEvidence;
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

        // (80 * 0.70 * 1.0 + 60 * 0.30 * 0.5) / (0.70 * 1.0 + 0.30 * 0.5) = 65 / 0.85 = 76.47 -> 76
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
