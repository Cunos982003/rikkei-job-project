package com.example.assessmentservice.repository;

import com.example.assessmentservice.entity.EvaluationCriteria;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EvaluationCriteriaRepository extends JpaRepository<EvaluationCriteria, UUID> {
    List<EvaluationCriteria> findByTemplateIdOrderByCreatedAtAsc(UUID templateId);
    Optional<EvaluationCriteria> findByTemplateIdAndSkillId(UUID templateId, UUID skillId);
    boolean existsByTemplateIdAndSkillId(UUID templateId, UUID skillId);
    long countBySkillId(UUID skillId);
    long countByTemplateId(UUID templateId);
}