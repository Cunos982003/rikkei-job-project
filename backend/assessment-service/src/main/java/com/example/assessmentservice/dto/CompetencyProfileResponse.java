package com.example.assessmentservice.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record CompetencyProfileResponse(
        UUID userId,
        short overallScore,
        String level,
        int verifiedSkillCount,
        OffsetDateTime updatedAt,
        List<BadgeSummaryDto> badges,
        List<SkillCompetencyDto> skills
) {}
