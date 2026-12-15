package com.example.notificationservice.dto;

import com.example.notificationservice.entity.EmailTemplate;
import lombok.Builder;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Builder
public record EmailTemplateDto(
        String code,
        String subject,
        String body,
        List<String> variables,
        String defaultSubject,
        String defaultBody,
        UUID updatedBy,
        OffsetDateTime updatedAt,
        boolean isCustomized
) {
    public static EmailTemplateDto from(EmailTemplate template) {
        return EmailTemplateDto.builder()
                .code(template.getCode())
                .subject(template.getSubject())
                .body(template.getBody())
                .variables(template.getVariables())
                .defaultSubject(template.getDefaultSubject())
                .defaultBody(template.getDefaultBody())
                .updatedBy(template.getUpdatedBy())
                .updatedAt(template.getUpdatedAt())
                .isCustomized(!template.getSubject().equals(template.getDefaultSubject())
                        || !template.getBody().equals(template.getDefaultBody()))
                .build();
    }
}