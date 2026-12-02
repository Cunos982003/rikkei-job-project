package com.example.ai_career_service.exception;

public class AiDisabledException extends RuntimeException {

    public static final String DEFAULT_MESSAGE = "AI đang tạm tắt";

    public AiDisabledException() {
        super(DEFAULT_MESSAGE);
    }

    public AiDisabledException(String message) {
        super(message);
    }
}
