package com.example.profileservice.dto;

import com.example.profileservice.entity.EvaluationCriteria;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record EvaluationCriteriaDto(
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
    public static EvaluationCriteriaDto from(EvaluationCriteria criteria) {
        return new EvaluationCriteriaDto(
                criteria.getId(),
                criteria.getTemplate() != null ? criteria.getTemplate().getId() : null,
                criteria.getSkill() != null ? criteria.getSkill().getId() : null,
                criteria.getSkill() != null ? criteria.getSkill().getCode() : null,
                criteria.getSkill() != null ? criteria.getSkill().getName() : null,
                criteria.getDescription(),
                criteria.getWeight(),
                criteria.getMinScore(),
                criteria.getRequired(),
                criteria.getCreatedAt()
        );
    }
}
