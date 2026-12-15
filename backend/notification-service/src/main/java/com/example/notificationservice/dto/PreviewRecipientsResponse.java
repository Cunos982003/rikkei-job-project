package com.example.notificationservice.dto;

import lombok.Builder;

import java.util.Map;

@Builder
public record PreviewRecipientsResponse(
        long totalRecipients,
        Map<String, Long> byRole
) {}