package com.example.ai_career_service.provider;

public record AiExecutionOptions(
        String model,
        double temperature,
        int maxTokens,
        Integer timeoutSeconds) {

    public AiExecutionOptions(String model, double temperature, int maxTokens) {
        this(model, temperature, maxTokens, null);
    }

    public static AiExecutionOptions defaults(String model, int maxTokens) {
        return new AiExecutionOptions(model, 0.7, maxTokens, null);
    }
}
