package com.example.assessmentservice.entity;

import com.example.assessmentservice.common.domain.Score;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "skill_evidences", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "skill_id", "source", "source_ref"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SkillEvidence {

    public static final int DECAY_THRESHOLD_DAYS = 365;
    public static final BigDecimal DECAY_FACTOR = BigDecimal.valueOf(0.5);

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(name = "user_id", nullable = false, columnDefinition = "uuid")
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "skill_id", nullable = false)
    private Skill skill;

    @Column(nullable = false, length = 20)
    private String source; // LMS, EXAM, INTERNSHIP, MENTOR, SELF

    @Column(name = "source_ref", nullable = false, length = 100)
    private String sourceRef;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false)
    private Short score; // 0-100

    @Column(name = "recorded_at", nullable = false)
    private OffsetDateTime recordedAt;

    @Column(nullable = false)
    private boolean verified;

    @Transient
    @Builder.Default
    private BigDecimal weight = BigDecimal.ONE;

    public void updateScore(Score newScore) {
        this.score = newScore.value();
        this.recordedAt = OffsetDateTime.now();
    }

    public BigDecimal getTimeDecayFactor() {
        if (recordedAt == null) {
            return BigDecimal.ONE;
        }
        long daysDiff = java.time.temporal.ChronoUnit.DAYS.between(recordedAt.toLocalDate(), OffsetDateTime.now().toLocalDate());
        return daysDiff <= DECAY_THRESHOLD_DAYS ? BigDecimal.ONE : DECAY_FACTOR;
    }

    public BigDecimal getEffectiveWeight() {
        if (weight == null || weight.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ONE;
        }
        return weight;
    }

    public BigDecimal getCombinedWeight() {
        return getEffectiveWeight().multiply(getTimeDecayFactor());
    }

    public BigDecimal getDecayedScore() {
        if (score == null) return BigDecimal.ZERO;
        return BigDecimal.valueOf(score).multiply(getTimeDecayFactor());
    }

    public boolean isRecent() {
        if (recordedAt == null) {
            return true;
        }
        long daysDiff = java.time.temporal.ChronoUnit.DAYS.between(recordedAt.toLocalDate(), OffsetDateTime.now().toLocalDate());
        return daysDiff <= DECAY_THRESHOLD_DAYS;
    }
}