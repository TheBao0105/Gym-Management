package com.gymmanagement.service;

import com.gymmanagement.config.GeminiProperties;
import com.gymmanagement.entity.ChatMessage;
import com.gymmanagement.enums.ChatSender;
import com.gymmanagement.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@Slf4j
public class GeminiClient {

    private static final List<String> FALLBACK_MODELS = List.of(
            "gemini-3.6-flash",
            "gemini-3.5-flash",
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash");

    private final GeminiProperties geminiProperties;
    private final RestClient restClient;

    public GeminiClient(GeminiProperties geminiProperties) {
        this.geminiProperties = geminiProperties;
        this.restClient = RestClient.builder().build();
    }

    public String generateReply(String systemInstruction, List<ChatMessage> history, String latestPrompt) {
        if (!StringUtils.hasText(geminiProperties.apiKey())) {
            throw new BadRequestException("AI Coach chưa được cấu hình GEMINI_API_KEY trên máy chủ");
        }

        String baseUrl = StringUtils.hasText(geminiProperties.baseUrl())
                ? geminiProperties.baseUrl().trim().replaceAll("/+$", "")
                : "https://generativelanguage.googleapis.com/v1beta";
        String configuredModel = StringUtils.hasText(geminiProperties.model())
                ? geminiProperties.model().trim()
                : "gemini-3.6-flash";

        List<Map<String, Object>> contents = new ArrayList<>();
        for (ChatMessage msg : history) {
            contents.add(Map.of(
                    "role", msg.getSender() == ChatSender.USER ? "user" : "model",
                    "parts", List.of(Map.of("text", msg.getContent()))));
        }
        contents.add(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", latestPrompt))));

        Map<String, Object> body = Map.of(
                "system_instruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
                "contents", contents,
                "generationConfig", Map.of(
                        "temperature", 0.7,
                        "maxOutputTokens", 1024));

        // If a custom MockServer or non-Google baseUrl is used in tests, only call the
        // configured model once
        boolean isDefaultGoogleBase = baseUrl.contains("generativelanguage.googleapis.com");
        Set<String> modelsToTry = new LinkedHashSet<>();
        modelsToTry.add(configuredModel);
        if (isDefaultGoogleBase) {
            modelsToTry.addAll(FALLBACK_MODELS);
        }

        RestClientException lastException = null;
        for (String model : modelsToTry) {
            String url = baseUrl + "/models/" + model + ":generateContent";
            try {
                JsonNode response = restClient.post()
                        .uri(url)
                        .header("x-goog-api-key", geminiProperties.apiKey().trim())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(JsonNode.class);

                String text = extractText(response);
                if (!StringUtils.hasText(text)) {
                    throw new IllegalStateException("Gemini trả về phản hồi rỗng");
                }
                return text.trim();
            } catch (RestClientException ex) {
                lastException = ex;
                log.warn("Gemini API error on model {}: {}", model, ex.getMessage());
            }
        }

        log.error("All Gemini models failed. Last error: {}",
                lastException != null ? lastException.getMessage() : "unknown");
        throw new BadRequestException("Không thể kết nối tới dịch vụ AI Coach lúc này. Vui lòng thử lại sau.");
    }

    private String extractText(JsonNode root) {
        if (root == null) {
            return null;
        }
        JsonNode candidates = root.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            return null;
        }
        JsonNode parts = candidates.get(0).path("content").path("parts");
        if (!parts.isArray() || parts.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (JsonNode part : parts) {
            if (part.path("thought").asBoolean(false)) {
                continue;
            }
            String piece = part.path("text").asString(null);
            if (StringUtils.hasText(piece)) {
                if (!sb.isEmpty()) {
                    sb.append("\n");
                }
                sb.append(piece);
            }
        }
        if (!sb.isEmpty()) {
            return sb.toString();
        }
        return parts.get(0).path("text").asString(null);
    }
}
