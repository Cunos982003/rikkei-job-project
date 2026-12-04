package com.example.ai_career_service.dto.interview;

public record SubmitAnswerRequest(
        String answer,
        Boolean autoSubmitted
) {
    public SubmitAnswerRequest(String answer) {
        this(answer, Boolean.FALSE);
    }
}
