package com.example.ai_career_service.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class GeminiProvider extends AbstractHttpAIProvider {

    public static final Pattern SAFE_MODEL_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]+$");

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
        return createRequest(systemPrompt, List.of(ChatTurn.user(userPrompt)), options);
    }

    @Override
    protected HttpRequest createRequest(
            String systemPrompt,
            List<ChatTurn> turns,
            AiExecutionOptions options) throws IOException {
        int maxTokens = options != null && options.maxTokens() > 0 ? options.maxTokens() : 2048;
        double temperature = options != null ? options.temperature() : 0.7;

        List<Map<String, Object>> contents = new ArrayList<>();
        if (turns != null) {
            for (ChatTurn turn : turns) {
                if (turn == null || turn.content() == null || turn.content().isBlank()) {
                    continue;
                }
                String geminiRole = "assistant".equals(turn.role()) ? "model" : "user";
                contents.add(Map.of(
                        "role", geminiRole,
                        "parts", List.of(Map.of("text", turn.content()))));
            }
        }
        if (contents.isEmpty()) {
            contents.add(Map.of("role", "user", "parts", List.of(Map.of("text", ""))));
        }

        Map<String, Object> body = new HashMap<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))));
        }
        body.put("contents", contents);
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
        String trimmed = model.trim();
        if (trimmed.contains("..") || !SAFE_MODEL_NAME_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException("Invalid Gemini model name: " + trimmed);
        }
        return endpoint().replaceAll("/models/[^:]+:", "/models/" + Matcher.quoteReplacement(trimmed) + ":");
    }

    @Override
    protected String extractText(JsonNode response) {
        String finishReason = response.at("/candidates/0/finishReason").asText("");
        if ("SAFETY".equalsIgnoreCase(finishReason)
                || "RECITATION".equalsIgnoreCase(finishReason)
                || "BLOCKLIST".equalsIgnoreCase(finishReason)
                || "PROHIBITED_CONTENT".equalsIgnoreCase(finishReason)
                || "SPII".equalsIgnoreCase(finishReason)) {
            throw new IllegalStateException("AI provider blocked response (" + finishReason + ")");
        }

        StringBuilder content = new StringBuilder();
        JsonNode parts = response.at("/candidates/0/content/parts");
        if (parts.isArray()) {
            for (JsonNode part : parts) {
                if (part.path("thought").asBoolean(false)) {
                    continue;
                }
                JsonNode textNode = part.get("text");
                if (textNode != null && textNode.isTextual() && !textNode.asText().isEmpty()) {
                    content.append(textNode.asText());
                }
            }
        }

        String extracted = content.toString();
        if (extracted.isBlank()) {
            String blockReason = response.at("/promptFeedback/blockReason").asText("");
            if (!blockReason.isBlank()) {
                throw new IllegalStateException("AI provider blocked prompt (" + blockReason + ")");
            }
            throw new IllegalStateException("AI provider returned an empty explanation");
        }

        return appendTruncationNoticeIfNeeded(
                extracted,
                "MAX_TOKENS".equalsIgnoreCase(finishReason),
                "Gemini",
                finishReason);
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
