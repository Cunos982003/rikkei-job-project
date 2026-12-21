package com.example.ai_career_service.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;

public class GeminiProvider extends AbstractHttpAIProvider {

    public GeminiProvider(ObjectMapper objectMapper, String apiKey, String endpoint) {
        super(objectMapper, apiKey, endpoint);
    }

    @Override
    protected HttpRequest createRequest(
            String systemPrompt,
            String userPrompt,
            int maxOutputTokens) throws IOException {
        return createRequest(systemPrompt, userPrompt, new AiExecutionOptions(null, 0.7, maxOutputTokens));
    }

    @Override
    protected HttpRequest createRequest(
            String systemPrompt,
            String userPrompt,
            AiExecutionOptions options) throws IOException {
        int maxTokens = options != null && options.maxTokens() > 0 ? options.maxTokens() : 1024;
        double temperature = options != null ? options.temperature() : 0.7;

        Map<String, Object> body = new HashMap<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
        }
        body.put("contents", List.of(Map.of("parts", List.of(Map.of("text", userPrompt)))));
        body.put("generationConfig", Map.of(
                "maxOutputTokens", maxTokens,
                "temperature", temperature));

        String targetEndpoint = resolveEndpoint(options != null ? options.model() : null);
        return chatRequestBuilder(targetEndpoint, options)
                .header("x-goog-api-key", apiKey())
                .POST(HttpRequest.BodyPublishers.ofByteArray(json(body)))
                .build();
    }

    private String resolveEndpoint(String model) {
        if (model == null || model.isBlank() || !endpoint().contains("/models/")) {
            return endpoint();
        }
        return endpoint().replaceAll("/models/[^:]+:", "/models/" + Matcher.quoteReplacement(model.trim()) + ":");
    }

    @Override
    protected String extractText(JsonNode response) {
        return requiredText(response, "/candidates/0/content/parts/0/text");
    }

    @Override
    protected int extractTokensIn(JsonNode response) {
        return readInt(response, "/usageMetadata/promptTokenCount");
    }

    @Override
    protected int extractTokensOut(JsonNode response) {
        return readInt(response, "/usageMetadata/candidatesTokenCount");
    }
}
