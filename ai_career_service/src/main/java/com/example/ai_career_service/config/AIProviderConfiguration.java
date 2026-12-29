package com.example.ai_career_service.config;

import com.example.ai_career_service.provider.AIProvider;
import com.example.ai_career_service.provider.AIProviderRegistry;
import com.example.ai_career_service.provider.ClaudeProvider;
import com.example.ai_career_service.provider.GeminiProvider;
import com.example.ai_career_service.provider.MockProvider;
import com.example.ai_career_service.provider.OpenAIProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AIProviderConfiguration {

    @Bean
    ObjectMapper aiObjectMapper() {
        return new ObjectMapper();
    }

    @Bean(name = "aiChatExecutor", destroyMethod = "shutdown")
    ExecutorService aiChatExecutor() {
        return new ThreadPoolExecutor(
                8,
                16,
                60L,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(64),
                namedThreadFactory("ai-chat-"),
                new ThreadPoolExecutor.AbortPolicy());
    }

    @Bean(name = "aiRecommendationExecutor", destroyMethod = "shutdown")
    ExecutorService aiRecommendationExecutor() {
        return new ThreadPoolExecutor(
                4,
                8,
                60L,
                TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(64),
                namedThreadFactory("ai-recommend-"),
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    private static ThreadFactory namedThreadFactory(String prefix) {
        AtomicInteger seq = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + seq.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }

    @Bean
    AIProviderRegistry aiProviderRegistry(
            ObjectMapper objectMapper,
            @Value("${app.ai.openai.api-key:}") String openAiKey,
            @Value("${app.ai.openai.endpoint:https://api.openai.com/v1/chat/completions}") String openAiEndpoint,
            @Value("${app.ai.openai.model:gpt-4o-mini}") String openAiModel,
            @Value("${app.ai.gemini.api-key:}") String geminiKey,
            @Value("${app.ai.gemini.endpoint:https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent}") String geminiEndpoint,
            @Value("${app.ai.gemini.model:gemini-2.0-flash}") String geminiModel,
            @Value("${app.ai.claude.api-key:}") String claudeKey,
            @Value("${app.ai.claude.endpoint:https://api.anthropic.com/v1/messages}") String claudeEndpoint,
            @Value("${app.ai.claude.model:claude-3-5-haiku-latest}") String claudeModel) {
        String sanitizedGeminiModel = geminiModel != null ? geminiModel.trim() : "";
        if (!sanitizedGeminiModel.isEmpty()
                && (sanitizedGeminiModel.contains("..")
                || !GeminiProvider.SAFE_MODEL_NAME_PATTERN.matcher(sanitizedGeminiModel).matches())) {
            throw new IllegalArgumentException("Invalid default Gemini model name: " + sanitizedGeminiModel);
        }
        String resolvedGeminiEndpoint = (!sanitizedGeminiModel.isEmpty()
                && geminiEndpoint != null
                && geminiEndpoint.contains("/models/"))
                ? geminiEndpoint.replaceAll("/models/[^:]+:", "/models/" + Matcher.quoteReplacement(sanitizedGeminiModel) + ":")
                : geminiEndpoint;
        return new AIProviderRegistry(Map.of(
                "mock", new MockProvider(),
                "openai", new OpenAIProvider(objectMapper, openAiKey, openAiEndpoint, openAiModel),
                "gemini", new GeminiProvider(objectMapper, geminiKey, resolvedGeminiEndpoint),
                "claude", new ClaudeProvider(objectMapper, claudeKey, claudeEndpoint, claudeModel)));
    }

    @Bean
    AIProvider aiProvider(
            AIProviderRegistry registry,
            @Value("${app.ai.provider:mock}") String provider) {
        return registry.get(provider);
    }
}
