package com.example.ai_career_service.provider;

public record AiCallResult(
        String content,
        int tokensIn,
        int tokensOut) {
}
