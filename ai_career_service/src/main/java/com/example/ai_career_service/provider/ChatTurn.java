package com.example.ai_career_service.provider;

/**
 * Structured conversation turn separating untrusted user messages from prior assistant replies
 * instead of flattening multi-turn history into one raw prompt string.
 */
public record ChatTurn(String role, String content) {

    public ChatTurn {
        String normalized = role == null ? "user" : role.trim().toLowerCase(java.util.Locale.ROOT);
        role = ("assistant".equals(normalized) || "model".equals(normalized)) ? "assistant" : "user";
        content = content == null ? "" : content;
    }

    public static ChatTurn user(String content) {
        return new ChatTurn("user", content);
    }

    public static ChatTurn assistant(String content) {
        return new ChatTurn("assistant", content);
    }
}
