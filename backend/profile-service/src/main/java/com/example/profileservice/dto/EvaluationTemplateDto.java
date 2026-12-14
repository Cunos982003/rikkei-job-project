package com.example.profileservice.dto;

import com.example.profileservice.entity.EvaluationTemplate;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record EvaluationTemplateDto(
        UUID id,
        String name,
        String description,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        UUID createdBy,
        List<EvaluationCriteriaDto> criteria
) {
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
                template.getCreatedAt(),
                template.getUpdatedAt(),
                template.getCreatedBy(),
                criteriaDtos
        );
    }
}
