package com.example.assessmentservice.dto;

import com.example.assessmentservice.entity.EvaluationCriteria;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record EvaluationCriteriaDto(
        UUID id,
        UUID templateId,
        UUID skillId,
        String skillCode,
        String skillName,
        String category,
        String description,
        BigDecimal weight,
        Short minScore,
        Boolean required,
        OffsetDateTime createdAt
) {
    public EvaluationCriteriaDto(
            UUID id,
            UUID templateId,
            UUID skillId,
            String skillCode,
            String skillName,
            String description,
            BigDecimal weight,
            Short minScore,
            Boolean required,
            OffsetDateTime createdAt
    ) {
        this(id, templateId, skillId, skillCode, skillName, null, description, weight, minScore, required, createdAt);
    }

    public static EvaluationCriteriaDto from(EvaluationCriteria criteria) {
        return new EvaluationCriteriaDto(
                criteria.getId(),
                criteria.getTemplate() != null ? criteria.getTemplate().getId() : null,
                criteria.getSkill() != null ? criteria.getSkill().getId() : null,
                criteria.getSkill() != null ? criteria.getSkill().getCode() : null,
                criteria.getSkill() != null ? criteria.getSkill().getName() : null,
                criteria.getCategory(),
                criteria.getDescription(),
                criteria.getWeight(),
                criteria.getMinScore(),
                criteria.getRequired(),
                criteria.getCreatedAt()
        );
    }
}
