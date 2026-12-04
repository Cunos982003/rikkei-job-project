package com.example.ai_career_service.provider;

import java.util.Locale;
import java.util.Map;

public class AIProviderRegistry {

    private final Map<String, AIProvider> providers;

    public AIProviderRegistry(Map<String, AIProvider> providers) {
        this.providers = Map.copyOf(providers);
    }

    public AIProvider get(String providerName) {
        String key = providerName == null ? "mock" : providerName.trim().toLowerCase(Locale.ROOT);
        AIProvider provider = providers.get(key);
        if (provider == null) {
            throw new IllegalArgumentException("Unsupported AI_PROVIDER: " + providerName);
        }
        return provider;
    }
}
