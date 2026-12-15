package com.example.notificationservice.dto;

import lombok.Builder;

import java.util.Map;

@Builder
public record PreviewEmailTemplateRequest(
        Map<String, String> variables
) {}