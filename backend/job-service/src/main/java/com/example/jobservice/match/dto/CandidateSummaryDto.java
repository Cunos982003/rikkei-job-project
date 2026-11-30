package com.example.jobservice.match.dto;

import java.util.List;
import java.util.UUID;

public record CandidateSummaryDto(
    UUID userId,
    String fullName,
    String headline,
    String avatarUrl,
    String program,
    Integer overallScore,
    List<SkillItemDto> skills
) {
    public record SkillItemDto(
        String name,
        Integer score,
        String level,
        Boolean verified
    ) {}
}
