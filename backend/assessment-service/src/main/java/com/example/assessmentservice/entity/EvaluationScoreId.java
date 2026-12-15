package com.example.assessmentservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;
import java.util.UUID;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class EvaluationScoreId implements Serializable {

    @Column(name = "evaluation_id", columnDefinition = "uuid")
    private UUID evaluationId;

    @Column(name = "criterion_id", columnDefinition = "uuid")
    private UUID criterionId;
}
