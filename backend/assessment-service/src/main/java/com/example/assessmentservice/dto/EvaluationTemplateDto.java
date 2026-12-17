package com.example.assessmentservice.dto;

import com.example.assessmentservice.entity.EvaluationTemplate;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record EvaluationTemplateDto(
        UUID id,
        String name,
        String description,
        String position,
        String context,
        String batchId,
        String batchName,
        Boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        UUID createdBy,
        List<EvaluationCriteriaDto> criteria
) {
    public EvaluationTemplateDto(
            UUID id,
            String name,
            String description,
            String position,
            String context,
            Boolean active,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            UUID createdBy,
            List<EvaluationCriteriaDto> criteria
    ) {
        this(id, name, description, position, context, null, null, active, createdAt, updatedAt, createdBy, criteria);
    }

    public static EvaluationTemplateDto from(EvaluationTemplate template) {
        List<EvaluationCriteriaDto> criteriaDtos = template.getCriteria() == null
                ? List.of()
                : template.getCriteria().stream()
                .sorted(Comparator.comparing(
                        c -> c.getCreatedAt(),
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(EvaluationCriteriaDto::from)
                .toList();

        return new EvaluationTemplateDto(
                template.getId(),
                template.getName(),
                template.getDescription(),
                template.getPosition(),
                template.getContext(),
                template.getBatchId(),
                template.getBatchName(),
                template.getActive(),
                template.getCreatedAt(),
                template.getUpdatedAt(),
                template.getCreatedBy(),
                criteriaDtos
        );
    }
}
