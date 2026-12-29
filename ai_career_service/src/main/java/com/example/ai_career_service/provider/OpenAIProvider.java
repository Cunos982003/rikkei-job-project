package com.example.ai_career_service.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class OpenAIProvider extends AbstractHttpAIProvider {

    private final String defaultModel;

    public OpenAIProvider(ObjectMapper objectMapper, String apiKey, String endpoint, String model) {
        super(objectMapper, apiKey, endpoint);
        this.defaultModel = model;
    }

    @Override
    protected HttpRequest createRequest(
            String systemPrompt,
            String userPrompt,
            int maxOutputTokens) throws IOException {
        return createRequest(systemPrompt, userPrompt, new AiExecutionOptions(defaultModel, 0.7, maxOutputTokens));
    }

    @Override
    protected HttpRequest createRequest(
            String systemPrompt,
            String userPrompt,
            AiExecutionOptions options) throws IOException {
        return createRequest(systemPrompt, List.of(ChatTurn.user(userPrompt)), options);
    }

    @Override
    protected HttpRequest createRequest(
            String systemPrompt,
            List<ChatTurn> turns,
            AiExecutionOptions options) throws IOException {
        String resolvedModel = (options != null && options.model() != null && !options.model().isBlank())
                ? options.model()
                : defaultModel;
        int maxTokens = options != null && options.maxTokens() > 0 ? options.maxTokens() : 2048;
        double temperature = options != null ? options.temperature() : 0.7;

        List<Map<String, String>> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        if (turns != null) {
            for (ChatTurn turn : turns) {
                if (turn != null && turn.content() != null && !turn.content().isBlank()) {
                    messages.add(Map.of("role", turn.role(), "content", turn.content()));
                }
            }
        }
        if (messages.isEmpty() || messages.stream().noneMatch(m -> !"system".equals(m.get("role")))) {
            messages.add(Map.of("role", "user", "content", ""));
        }

        Map<String, Object> body = new HashMap<>();
        body.put("model", resolvedModel);
        body.put("messages", messages);
        body.put("max_tokens", maxTokens);
        body.put("temperature", temperature);

        return chatRequestBuilder(endpoint(), options)
                .header("Authorization", "Bearer " + apiKey())
                .POST(HttpRequest.BodyPublishers.ofByteArray(json(body)))
                .build();
    }

    @Override
    protected String extractText(JsonNode response) {
        String finishReason = response.at("/choices/0/finish_reason").asText("");
        if ("content_filter".equalsIgnoreCase(finishReason)) {
            throw new IllegalStateException("AI provider blocked response (content_filter)");
        }
        String text = requiredText(response, "/choices/0/message/content");
        return appendTruncationNoticeIfNeeded(
                text,
                "length".equalsIgnoreCase(finishReason),
                "OpenAI",
                finishReason);
    }

    @Override
    protected int extractTokensIn(JsonNode response) {
        return readInt(response, "/usage/prompt_tokens");
    }

    @Override
    protected int extractTokensOut(JsonNode response) {
        return readInt(response, "/usage/completion_tokens");
    }
}
