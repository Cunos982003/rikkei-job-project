package com.example.ai_career_service.dto.recommendation;

public record SkillGapResponse(
        String skillName,
        Integer verifiedIndex,
        int requiredIndex,
        int gap,
        boolean required) {
}
