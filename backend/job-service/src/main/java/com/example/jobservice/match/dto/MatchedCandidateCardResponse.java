package com.example.jobservice.match.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record MatchedCandidateCardResponse(
    UUID userId,
    String fullName,
    String headline,
    String avatarUrl,
    String program,
    Integer overallScore,
    BigDecimal matchScore,
    boolean belowMinimum,
    List<MatchSkillItem> metSkills,
    List<MatchSkillItem> missingSkills,
    List<CandidateSummaryDto.SkillItemDto> candidateSkills
) {}
