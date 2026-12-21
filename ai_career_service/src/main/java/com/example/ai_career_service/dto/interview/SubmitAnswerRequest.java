package com.example.ai_career_service.dto.interview;

import jakarta.validation.constraints.Size;

public record SubmitAnswerRequest(
        @Size(max = 10000, message = "Câu trả lời tối đa 10.000 ký tự")
        String answer,
        Boolean autoSubmitted
) {
    public SubmitAnswerRequest(String answer) {
        this(answer, Boolean.FALSE);
    }
}
