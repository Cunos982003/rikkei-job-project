package com.example.assessmentservice.evaluation.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class EvaluationScoreId implements Serializable {
    private UUID evaluationId;
    private UUID criterionId;

    public EvaluationScoreId() {}
    public EvaluationScoreId(UUID evaluationId, UUID criterionId) {
        this.evaluationId = evaluationId;
        this.criterionId = criterionId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        EvaluationScoreId that = (EvaluationScoreId) o;
        return Objects.equals(evaluationId, that.evaluationId) && Objects.equals(criterionId, that.criterionId);
    }

    @Override
    public int hashCode() { return Objects.hash(evaluationId, criterionId); }
}