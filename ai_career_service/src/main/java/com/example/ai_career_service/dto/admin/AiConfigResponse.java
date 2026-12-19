package com.example.ai_career_service.dto.admin;

import com.example.ai_career_service.model.AiConfig;
import java.time.Instant;
import java.util.UUID;

public record AiConfigResponse(
        UUID id,
        String provider,
        String model,
        double temperature,
        int maxTokens,
        int dailyLimitPerUser,
        boolean enabled,
        int practiceQuestionSeconds,
        int practiceDailyLimit,
        int draftDailyLimit,
        int draftMaxPerCv,
        int logRetentionDays,
        UUID updatedBy,
        Instant updatedAt) {

    public static AiConfigResponse from(AiConfig config) {
        return new AiConfigResponse(
                config.getId(),
                config.getProvider(),
                config.getModel(),
                config.getTemperature(),
                config.getMaxTokens(),
                config.getDailyLimitPerUser(),
                config.isEnabled(),
                config.getPracticeQuestionSeconds(),
                config.getPracticeDailyLimit(),
                config.getDraftDailyLimit(),
                config.getDraftMaxPerCv(),
                config.getLogRetentionDays(),
                config.getUpdatedBy(),
                config.getUpdatedAt());
    }
}
