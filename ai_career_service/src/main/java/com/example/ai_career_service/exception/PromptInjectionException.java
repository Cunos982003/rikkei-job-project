package com.example.ai_career_service.exception;

public class PromptInjectionException extends RuntimeException {

    public static final String DEFAULT_MESSAGE =
            "Nội dung chứa chỉ thị không hợp lệ và đã bị từ chối vì lý do an toàn.";

    public PromptInjectionException() {
        super(DEFAULT_MESSAGE);
    }

    public PromptInjectionException(String message) {
        super(message);
    }
}
