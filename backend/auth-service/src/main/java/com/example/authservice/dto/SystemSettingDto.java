package com.example.authservice.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record SystemSettingDto(
        String key,
        Map<String, Object> value,
        String category,
        String description,
        UUID updatedBy,
        Instant updatedAt) {
}
