package com.example.ai_career_service.provider;

import com.example.ai_career_service.dto.prompt.RecommendationPrompt;
import java.util.List;

public interface AIProvider {
    String generateExplanation(RecommendationPrompt prompt);

    String generateDraft(String prompt);

    default String chat(String systemPrompt, String userPrompt) {
        throw new UnsupportedOperationException("chat() not implemented for " + getClass().getSimpleName());
    }

    default AiCallResult execute(String systemPrompt, String userPrompt, AiExecutionOptions options) {
        String reply = chat(systemPrompt, userPrompt);
        return new AiCallResult(reply, 0, 0);
    }

    default AiCallResult executeMessages(String systemPrompt, List<ChatTurn> messages, AiExecutionOptions options) {
        String flattened = flattenTurns(messages);
        return execute(systemPrompt, flattened, options);
    }

    static String flattenTurns(List<ChatTurn> messages) {
        if (messages == null || messages.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (ChatTurn turn : messages) {
            if (turn == null || turn.content() == null || turn.content().isBlank()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append("\n\n");
            }
            sb.append("[").append(turn.role().toUpperCase(java.util.Locale.ROOT)).append("]\n")
                    .append(turn.content());
        }
        return sb.toString();
    }

    default String providerName() {
        return getClass().getSimpleName().replace("Provider", "").toLowerCase(java.util.Locale.ROOT);
    }
}
