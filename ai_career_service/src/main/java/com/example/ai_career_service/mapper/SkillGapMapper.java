package com.example.ai_career_service.mapper;

import com.example.ai_career_service.dto.recommendation.SkillGapResponse;
import com.example.ai_career_service.utils.JobMatchScorer;
import com.example.ai_career_service.integration.RecommendationSnapshot;
import org.springframework.stereotype.Component;

@Component
public class SkillGapMapper {

    public SkillGapResponse toResponse(JobMatchScorer.SkillGap skillGap) {
        return new SkillGapResponse(
                skillGap.name(),
                skillGap.verifiedIndex(),
                skillGap.requiredIndex(),
                skillGap.gap(),
                skillGap.type() == RecommendationSnapshot.RequirementType.REQUIRED);
    }
}
