package com.example.assessmentservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "evaluation_jd_skill_scores",
        uniqueConstraints = @UniqueConstraint(name = "uq_eval_jd_skill", columnNames = {"evaluation_id", "job_skill_ref"})
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EvaluationJdSkillScore {

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "evaluation_id", nullable = false)
    private Evaluation evaluation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "skill_id")
    private Skill skill;

    @Column(name = "job_skill_ref", nullable = false, length = 64)
    private String jobSkillRef;

    @Column(name = "skill_code", length = 64)
    private String skillCode;

    @Column(name = "skill_name", nullable = false, length = 150)
    private String skillName;

    @Builder.Default
    @Column(nullable = false)
    private Boolean required = true;

    @Builder.Default
    @Column(name = "min_score", nullable = false)
    private Short minScore = 0;

    @Builder.Default
    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal weight = BigDecimal.ONE;

    @Column(nullable = false)
    private Short score;

    @Column(columnDefinition = "text")
    private String comment;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) this.createdAt = OffsetDateTime.now();
        if (this.required == null) this.required = true;
        if (this.minScore == null) this.minScore = 0;
        if (this.weight == null) this.weight = BigDecimal.ONE;
    }
}
