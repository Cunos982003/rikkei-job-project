package com.example.profileservice.repository;

import com.example.profileservice.entity.EvaluationScore;
import com.example.profileservice.entity.EvaluationScoreId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface EvaluationScoreRepository extends JpaRepository<EvaluationScore, EvaluationScoreId> {
    List<EvaluationScore> findByEvaluationId(UUID evaluationId);
    boolean existsByCriterionId(UUID criterionId);
}
