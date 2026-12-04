package com.example.ai_career_service.dto.admin;

import com.example.ai_career_service.enums.AiFeature;
import com.example.ai_career_service.enums.AiLogStatus;
import com.example.ai_career_service.model.AiLog;
import java.time.Instant;
import java.util.UUID;

public record AiLogResponse(
        UUID id,
        UUID userId,
        AiFeature feature,
        String provider,
        String model,
        String promptMasked,
        String response,
        int tokensIn,
        int tokensOut,
        long latencyMs,
        AiLogStatus status,
        Instant createdAt) {

    public static AiLogResponse from(AiLog log) {
        return new AiLogResponse(
                log.getId(),
                log.getUserId(),
                log.getFeature(),
                log.getProvider(),
                log.getModel(),
                log.getPromptMasked(),
                log.getResponse(),
                log.getTokensIn(),
                log.getTokensOut(),
                log.getLatencyMs(),
                log.getStatus(),
                log.getCreatedAt());
    }
}
