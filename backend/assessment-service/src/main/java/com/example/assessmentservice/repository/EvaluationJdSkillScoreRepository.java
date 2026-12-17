package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.EvaluationJdSkillScore;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface EvaluationJdSkillScoreRepository extends JpaRepository<EvaluationJdSkillScore, UUID> {

    @Query("""
            SELECT s FROM EvaluationJdSkillScore s
            LEFT JOIN FETCH s.skill
            WHERE s.evaluation.id = :evaluationId
            ORDER BY s.required DESC, s.createdAt ASC, s.skillName ASC
            """)
    List<EvaluationJdSkillScore> findDetailedByEvaluationId(@Param("evaluationId") UUID evaluationId);

    @Query("""
            SELECT s FROM EvaluationJdSkillScore s
            LEFT JOIN FETCH s.skill
            WHERE s.evaluation.id IN :evaluationIds
            ORDER BY s.required DESC, s.createdAt ASC, s.skillName ASC
            """)
    List<EvaluationJdSkillScore> findDetailedByEvaluationIdIn(@Param("evaluationIds") Collection<UUID> evaluationIds);

    void deleteByEvaluationId(UUID evaluationId);
}
