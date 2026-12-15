package com.example.assessmentservice.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "evaluation_scores")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EvaluationScore {

    @EmbeddedId
    private EvaluationScoreId id;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("evaluationId")
    @JoinColumn(name = "evaluation_id", nullable = false)
    private Evaluation evaluation;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("criterionId")
    @JoinColumn(name = "criterion_id", nullable = false)
    private EvaluationCriteria criterion;

    @Column(nullable = false)
    private Short score;

    @Column(columnDefinition = "text")
    private String comment;
}
