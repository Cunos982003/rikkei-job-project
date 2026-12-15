package com.example.assessmentservice.dto;

import com.example.assessmentservice.service.CompositeScoreService;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record SkillCompetencyDto(
        UUID skillId,
        String skillCode,
        String skillName,
        String group,
        Short verifiedScore,
        Short selfScore,
        String level,
        boolean manuallyAdjusted,
        String adjustmentReason,
        OffsetDateTime adjustedAt,
        List<CompositeScoreService.SourceContribution> contributions
) {}
