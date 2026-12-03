package com.example.ai_career_service.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ClaudeProvider extends AbstractHttpAIProvider {

    private final String defaultModel;

    public ClaudeProvider(ObjectMapper objectMapper, String apiKey, String endpoint, String model) {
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
        String resolvedModel = (options != null && options.model() != null && !options.model().isBlank())
                ? options.model()
                : defaultModel;
        int maxTokens = options != null && options.maxTokens() > 0 ? options.maxTokens() : 1024;
        double temperature = options != null ? options.temperature() : 0.7;

        Map<String, Object> body = new HashMap<>();
        body.put("model", resolvedModel);
        body.put("max_tokens", maxTokens);
        body.put("temperature", temperature);
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            body.put("system", systemPrompt);
        }
        body.put("messages", List.of(Map.of("role", "user", "content", userPrompt)));

        return chatRequestBuilder(endpoint(), options)
                .header("x-api-key", apiKey())
                .header("anthropic-version", "2023-06-01")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json(body)))
                .build();
    }

    @Override
    protected String extractText(JsonNode response) {
        return requiredText(response, "/content/0/text");
    }

    @Override
    protected int extractTokensIn(JsonNode response) {
        return readInt(response, "/usage/input_tokens");
    }

    @Override
    protected int extractTokensOut(JsonNode response) {
        return readInt(response, "/usage/output_tokens");
    }
}
