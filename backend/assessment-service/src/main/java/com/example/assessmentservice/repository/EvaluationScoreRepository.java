package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.EvaluationScore;
import com.example.assessmentservice.entity.EvaluationScoreId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EvaluationScoreRepository extends JpaRepository<EvaluationScore, EvaluationScoreId> {
    List<EvaluationScore> findByEvaluationId(UUID evaluationId);
    boolean existsByCriterionId(UUID criterionId);
}
