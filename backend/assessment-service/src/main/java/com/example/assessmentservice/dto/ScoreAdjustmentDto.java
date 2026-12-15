package com.example.assessmentservice.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ScoreAdjustmentDto(
        UUID id,
        UUID userId,
        UUID skillId,
        String skillCode,
        String skillName,
        Short oldScore,
        Short newScore,
        String reason,
        UUID adminId,
        OffsetDateTime createdAt,
        OffsetDateTime removedAt,
        boolean active,
        Short currentOverallScore,
        String currentOverallLevel
) {}
