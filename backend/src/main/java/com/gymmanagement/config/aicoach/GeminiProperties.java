package com.gymmanagement.config.aicoach;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "app.gemini")
public record GeminiProperties(
        String apiKey,
        String model,
        String embeddingModel,
        String baseUrl
) {
    @ConstructorBinding
    public GeminiProperties {
        if (embeddingModel == null || embeddingModel.isBlank()) {
            embeddingModel = "gemini-embedding-001";
        }
    }

    public GeminiProperties(String apiKey, String model, String baseUrl) {
        this(apiKey, model, null, baseUrl);
    }
}
