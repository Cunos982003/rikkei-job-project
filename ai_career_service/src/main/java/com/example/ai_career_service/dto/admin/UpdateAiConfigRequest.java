package com.example.ai_career_service.dto.admin;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateAiConfigRequest(
        @NotBlank(message = "Provider không được để trống")
        @Pattern(regexp = "(?i)mock|openai|gemini|claude", message = "Provider chỉ hỗ trợ: mock, openai, gemini, claude")
        String provider,
        @NotBlank(message = "Model không được để trống")
        @Size(max = 120, message = "Model tối đa 120 ký tự")
        @Pattern(regexp = "^[a-zA-Z0-9._:/-]+$", message = "Tên model chứa ký tự không hợp lệ")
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
        Boolean enabled,
        @Min(value = 60, message = "Thời gian trả lời câu hỏi phỏng vấn tối thiểu là 60 giây")
        @Max(value = 900, message = "Thời gian trả lời câu hỏi phỏng vấn tối đa là 900 giây")
        Integer practiceQuestionSeconds,
        @Min(value = 1, message = "Hạn mức luyện phỏng vấn tối thiểu là 1 phiên/ngày")
        @Max(value = 50, message = "Hạn mức luyện phỏng vấn tối đa là 50 phiên/ngày")
        Integer practiceDailyLimit,
        @Min(value = 1, message = "Hạn mức viết nháp CV tối thiểu là 1 lượt/ngày")
        @Max(value = 200, message = "Hạn mức viết nháp CV tối đa là 200 lượt/ngày")
        Integer draftDailyLimit,
        @Min(value = 1, message = "Số bản nháp tối đa trên mỗi CV tối thiểu là 1")
        @Max(value = 20, message = "Số bản nháp tối đa trên mỗi CV tối đa là 20")
        Integer draftMaxPerCv,
        @Min(value = 7, message = "Thời gian lưu nhật ký AI tối thiểu là 7 ngày")
        @Max(value = 365, message = "Thời gian lưu nhật ký AI tối đa là 365 ngày")
        Integer logRetentionDays) {

    public UpdateAiConfigRequest(
            String provider,
            String model,
            double temperature,
            int maxTokens,
            int dailyLimitPerUser,
            Boolean enabled) {
        this(provider, model, temperature, maxTokens, dailyLimitPerUser, enabled, null, null, null, null, null);
    }
}
