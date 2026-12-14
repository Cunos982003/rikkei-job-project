package com.example.profileservice.repository;

import com.example.profileservice.entity.EvaluationTemplate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EvaluationTemplateRepository extends JpaRepository<EvaluationTemplate, UUID> {
    List<EvaluationTemplate> findAllByOrderByNameAsc();

    @Query("SELECT t FROM EvaluationTemplate t LEFT JOIN FETCH t.criteria WHERE t.id = :id")
    Optional<EvaluationTemplate> findWithCriteriaById(@Param("id") UUID id);
}