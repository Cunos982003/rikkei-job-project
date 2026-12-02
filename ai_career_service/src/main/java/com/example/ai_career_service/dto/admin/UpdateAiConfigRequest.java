package com.example.ai_career_service.dto.admin;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record UpdateAiConfigRequest(
        @NotBlank(message = "Provider không được để trống")
        @Pattern(regexp = "(?i)mock|openai|gemini|claude", message = "Provider chỉ hỗ trợ: mock, openai, gemini, claude")
        String provider,
        @NotBlank(message = "Model không được để trống")
        String model,
        @DecimalMin(value = "0.0", message = "Temperature tối thiểu là 0.0")
        @DecimalMax(value = "2.0", message = "Temperature tối đa là 2.0")
        double temperature,
        @Min(value = 64, message = "maxTokens tối thiểu là 64")
        @Max(value = 32768, message = "maxTokens tối đa là 32768")
        int maxTokens,
        @Min(value = 1, message = "dailyLimitPerUser tối thiểu là 1")
        @Max(value = 10000, message = "dailyLimitPerUser tối đa là 10000")
        int dailyLimitPerUser,
        @NotNull(message = "Trạng thái enabled không được để trống")
        Boolean enabled) {
}
