package com.example.ai_career_service.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class HttpAIProviderExtractionTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final GeminiProvider geminiProvider = new GeminiProvider(objectMapper, "k", "https://example.test/v1beta/models/gemini-2.5-flash:generateContent");
    private final OpenAIProvider openAIProvider = new OpenAIProvider(objectMapper, "k", "https://example.test/v1/chat/completions", "gpt-4o-mini");
    private final ClaudeProvider claudeProvider = new ClaudeProvider(objectMapper, "k", "https://example.test/v1/messages", "claude-3-5-haiku-latest");

    @Test
    void geminiSkipsThoughtPartsAndConcatenatesMultipleTextParts() throws Exception {
        JsonNode response = objectMapper.readTree("""
                {
                  "candidates": [{
                    "finishReason": "STOP",
                    "content": {
                      "parts": [
                        { "thought": true, "text": "internal reasoning" },
                        { "text": "Phần 1. " },
                        { "text": "Phần 2." }
                      ]
                    }
                  }]
                }
                """);

        assertThat(geminiProvider.extractText(response)).isEqualTo("Phần 1. Phần 2.");
    }

    @Test
    void geminiAppendsNoticeOnMaxTokensAndThrowsOnSafetyBlock() throws Exception {
        JsonNode truncated = objectMapper.readTree("""
                {
                  "candidates": [{
                    "finishReason": "MAX_TOKENS",
                    "content": { "parts": [{ "text": "Nội dung bị cắt" }] }
                  }]
                }
                """);
        assertThat(geminiProvider.extractText(truncated))
                .startsWith("Nội dung bị cắt")
                .contains("giới hạn độ dài tối đa");

        JsonNode blocked = objectMapper.readTree("""
                {
                  "candidates": [{
                    "finishReason": "SAFETY",
                    "content": { "parts": [{ "text": "partial" }] }
                  }]
                }
                """);
        assertThatThrownBy(() -> geminiProvider.extractText(blocked))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SAFETY");
    }

    @Test
    void openAiHandlesLengthAndContentFilterFinishReasons() throws Exception {
        JsonNode truncated = objectMapper.readTree("""
                {
                  "choices": [{
                    "finish_reason": "length",
                    "message": { "content": "Đoạn trả lời dài" }
                  }]
                }
                """);
        assertThat(openAIProvider.extractText(truncated))
                .startsWith("Đoạn trả lời dài")
                .contains("giới hạn độ dài tối đa");

        JsonNode filtered = objectMapper.readTree("""
                {
                  "choices": [{
                    "finish_reason": "content_filter",
                    "message": { "content": "partial" }
                  }]
                }
                """);
        assertThatThrownBy(() -> openAIProvider.extractText(filtered))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("content_filter");
    }

    @Test
    void claudeConcatenatesTextBlocksAndHandlesMaxTokensAndRefusal() throws Exception {
        JsonNode multiBlock = objectMapper.readTree("""
                {
                  "stop_reason": "max_tokens",
                  "content": [
                    { "type": "thinking", "thinking": "..." },
                    { "type": "text", "text": "A " },
                    { "type": "text", "text": "B" }
                  ]
                }
                """);
        assertThat(claudeProvider.extractText(multiBlock))
                .startsWith("A B")
                .contains("giới hạn độ dài tối đa");

        JsonNode refused = objectMapper.readTree("""
                {
                  "stop_reason": "refusal",
                  "content": [{ "type": "text", "text": "no" }]
                }
                """);
        assertThatThrownBy(() -> claudeProvider.extractText(refused))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("refused");
    }
}
