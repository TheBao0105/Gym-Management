package com.gymmanagement.config;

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
    public GeminiProperties(String apiKey, String model, String embeddingModel, String baseUrl) {
        this.apiKey = apiKey;
        this.model = model;
        this.embeddingModel = (embeddingModel != null && !embeddingModel.isBlank())
                ? embeddingModel
                : "gemini-embedding-001";
        this.baseUrl = baseUrl;
    }

    public GeminiProperties(String apiKey, String model, String baseUrl) {
        this(apiKey, model, "gemini-embedding-001", baseUrl);
    }
}
