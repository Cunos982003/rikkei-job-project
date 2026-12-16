package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.EvaluationTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EvaluationTemplateRepository extends JpaRepository<EvaluationTemplate, UUID> {
    List<EvaluationTemplate> findAllByOrderByNameAsc();

    @Query("SELECT DISTINCT t FROM EvaluationTemplate t LEFT JOIN FETCH t.criteria c LEFT JOIN FETCH c.skill ORDER BY t.name ASC")
    List<EvaluationTemplate> findAllWithCriteriaOrderByNameAsc();

    @Query("SELECT t FROM EvaluationTemplate t LEFT JOIN FETCH t.criteria c LEFT JOIN FETCH c.skill WHERE t.id = :id")
    Optional<EvaluationTemplate> findWithCriteriaById(@Param("id") UUID id);

    @Query("SELECT DISTINCT t FROM EvaluationTemplate t LEFT JOIN FETCH t.criteria c LEFT JOIN FETCH c.skill WHERE t.active = true ORDER BY t.name ASC")
    List<EvaluationTemplate> findAllActiveWithCriteriaOrderByNameAsc();
}