package com.example.ai_career_service.dto.admin;

import com.example.ai_career_service.enums.AiFeature;
import java.time.LocalDate;
import java.util.List;

public record AiUsageSummaryResponse(
        long totalRequests,
        long okCount,
        long errorCount,
        long blockedCount,
        long totalTokensIn,
        long totalTokensOut,
        List<DailyUsageItem> byDate,
        List<FeatureUsageItem> byFeature) {

    public record DailyUsageItem(
            LocalDate date,
            long count,
            long tokensIn,
            long tokensOut) {
    }

    public record FeatureUsageItem(
            AiFeature feature,
            long count,
            long tokensIn,
            long tokensOut) {
    }
}
