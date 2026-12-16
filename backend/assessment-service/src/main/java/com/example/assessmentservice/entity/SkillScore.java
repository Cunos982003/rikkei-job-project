package com.example.assessmentservice.entity;

import com.example.assessmentservice.common.domain.Level;
import com.example.assessmentservice.common.domain.Score;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "skill_scores")
@IdClass(SkillScoreId.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SkillScore {

    @Id
    @Column(name = "user_id", columnDefinition = "uuid")
    private UUID userId;

    @Id
    @Column(name = "skill_id", columnDefinition = "uuid")
    private UUID skillId;

    @Column(name = "verified_score")
    private Short verifiedScore;

    @Column(name = "self_score")
    private Short selfScore;

    @Column(nullable = false, length = 20)
    private String level; // Cơ bản, Khá, Vững, Nâng cao

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public void recalculate(List<SkillEvidence> evidences) {
        List<SkillEvidence> verified = evidences.stream()
            .filter(SkillEvidence::isVerified)
            .collect(Collectors.toList());
        List<SkillEvidence> self = evidences.stream()
            .filter(e -> !e.isVerified())
            .collect(Collectors.toList());

        // Calculate verified_score: weighted average with time decay factor in both numerator and denominator
        if (!verified.isEmpty()) {
            BigDecimal weightedScoreSum = BigDecimal.ZERO;
            BigDecimal totalCombinedWeight = BigDecimal.ZERO;
            for (SkillEvidence evidence : verified) {
                if (evidence.getScore() == null) {
                    continue;
                }
                BigDecimal combinedWeight = evidence.getCombinedWeight();
                weightedScoreSum = weightedScoreSum.add(
                        BigDecimal.valueOf(evidence.getScore()).multiply(combinedWeight));
                totalCombinedWeight = totalCombinedWeight.add(combinedWeight);
            }
            if (totalCombinedWeight.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal avg = weightedScoreSum.divide(totalCombinedWeight, 0, RoundingMode.HALF_UP);
                this.verifiedScore = avg.shortValueExact();
            } else {
                this.verifiedScore = null;
            }
        } else {
            this.verifiedScore = null;
        }

        // Calculate self_score: simple average
        if (!self.isEmpty()) {
            double avg = self.stream()
                    .filter(e -> e.getScore() != null)
                    .mapToInt(SkillEvidence::getScore)
                    .average()
                    .orElse(0);
            this.selfScore = (short) Math.round(avg);
        } else {
            this.selfScore = null;
        }

        // Determine level strictly from verifiedScore (HS-01)
        Level level = Level.fromScore(this.verifiedScore);
        this.level = level.label();
        this.updatedAt = OffsetDateTime.now();
    }

    public Score getEffectiveScore() {
        Short effective = this.verifiedScore != null ? this.verifiedScore : this.selfScore;
        return effective != null ? Score.of(effective) : Score.ZERO;
    }

    public Level getLevel() {
        return Level.fromScore(this.verifiedScore);
    }
}