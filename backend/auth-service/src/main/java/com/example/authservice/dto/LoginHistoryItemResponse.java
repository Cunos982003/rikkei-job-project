package com.example.authservice.dto;

import java.time.Instant;
import java.util.UUID;

public record LoginHistoryItemResponse(
        UUID id,
        String email,
        String ipAddress,
        String userAgent,
        String status,
        String failureReason,
        Instant createdAt) {
}
