package com.example.notificationservice.dto;

import lombok.Builder;

@Builder
public record PreviewEmailTemplateResponse(
        String subject,
        String body,
        String error
) {}