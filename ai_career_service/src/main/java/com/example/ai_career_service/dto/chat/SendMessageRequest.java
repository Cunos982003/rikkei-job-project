package com.example.ai_career_service.dto.chat;

import jakarta.validation.constraints.Size;

public record SendMessageRequest(
        @Size(max = 4000, message = "Tin nhắn không được vượt quá 4000 ký tự")
        String content,
        Boolean autoSubmitted
) {
    public SendMessageRequest(String content) {
        this(content, Boolean.FALSE);
    }
}
