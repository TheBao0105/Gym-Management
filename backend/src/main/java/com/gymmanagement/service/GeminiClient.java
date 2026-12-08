package com.gymmanagement.service;

import com.gymmanagement.config.GeminiProperties;
import com.gymmanagement.entity.ChatMessage;
import com.gymmanagement.enums.ChatSender;
import com.gymmanagement.exception.BadRequestException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
public class GeminiClient {

    private static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";
    private static final String DEFAULT_CHAT_MODEL = "gemini-3.6-flash";
    private static final String DEFAULT_EMBEDDING_MODEL = "gemini-embedding-001";
    private static final long QUERY_EMBED_TIMEOUT_MS = 500L;
    private static final int MAX_OUTPUT_TOKENS = 2048;
    private static final List<String> FALLBACK_MODELS = List.of(
            "gemini-flash-lite-latest",
            "gemini-3.5-flash-lite",
            "gemini-3.5-flash",
            "gemini-3.6-flash",
            "gemini-flash-latest");

    private static final ExecutorService EMBED_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private final GeminiProperties geminiProperties;
    private final RestClient chatRestClient;
    private final RestClient fastEmbedRestClient;

    public GeminiClient(GeminiProperties geminiProperties) {
        this.geminiProperties = geminiProperties;

        HttpClient chatHttp = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(3000))
                .build();
        JdkClientHttpRequestFactory chatFactory = new JdkClientHttpRequestFactory(chatHttp);
        chatFactory.setReadTimeout(Duration.ofMillis(22000));
        this.chatRestClient = RestClient.builder().requestFactory(chatFactory).build();

        HttpClient fastEmbedHttp = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(400))
                .build();
        JdkClientHttpRequestFactory fastEmbedFactory = new JdkClientHttpRequestFactory(fastEmbedHttp);
        fastEmbedFactory.setReadTimeout(Duration.ofMillis(QUERY_EMBED_TIMEOUT_MS));
        this.fastEmbedRestClient = RestClient.builder().requestFactory(fastEmbedFactory).build();
    }

    public String generateReply(String systemInstruction, List<ChatMessage> history, String latestPrompt) {
        String apiKey = resolveValidApiKeyOrThrow();
        String baseUrl = resolveBaseUrl();
        String configuredModel = normalizeModelName(
                StringUtils.hasText(geminiProperties.model()) ? geminiProperties.model() : DEFAULT_CHAT_MODEL);

        List<Map<String, Object>> contents = buildSanitizedContents(history, latestPrompt);

        Map<String, Object> sysPart = Map.of("parts", List.of(Map.of("text", systemInstruction)));
        Map<String, Object> bodyStandard = Map.of(
                "systemInstruction", sysPart,
                "contents", contents,
                "generationConfig", Map.of(
                        "temperature", 0.3,
                        "maxOutputTokens", MAX_OUTPUT_TOKENS));
        Map<String, Object> bodyWithFastThinking = Map.of(
                "systemInstruction", sysPart,
                "contents", contents,
                "generationConfig", Map.of(
                        "temperature", 0.3,
                        "maxOutputTokens", MAX_OUTPUT_TOKENS,
                        "thinkingConfig", Map.of("thinkingBudget", 0)));

        boolean isDefaultGoogleBase = baseUrl.contains("generativelanguage.googleapis.com");
        Set<String> modelsToTry = new LinkedHashSet<>();
        modelsToTry.add(configuredModel);
        if (isDefaultGoogleBase) {
            modelsToTry.addAll(FALLBACK_MODELS);
        }

        RestClientException lastException = null;
        int lastStatusCode = 0;
        String lastErrorDetail = null;

        for (String model : modelsToTry) {
            String url = baseUrl + "/models/" + model + ":generateContent";
            boolean useFastThinkingFirst = supportsZeroThinkingBudget(model);
            Map<String, Object> primaryBody = useFastThinkingFirst ? bodyWithFastThinking : bodyStandard;

            try {
                JsonNode response = postGenerateContent(url, apiKey, primaryBody);
                String text = extractText(response);
                if (!StringUtils.hasText(text)) {
                    throw new IllegalStateException("Gemini trả về phản hồi rỗng");
                }
                return text.trim();
            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                String detail = ex.getResponseBodyAsString();

                if (isInvalidApiKeyError(status, detail)) {
                    throw new BadRequestException(
                            "GEMINI_API_KEY không hợp lệ hoặc không có quyền truy cập Gemini API. Vui lòng kiểm tra lại cấu hình trong file .env.");
                }

                // Nếu model từ chối thinkingConfig với HTTP 400 INVALID_ARGUMENT, thử lại ngay bằng cấu hình chuẩn không có thinkingConfig
                if (status == 400 && useFastThinkingFirst) {
                    try {
                        JsonNode retryRes = postGenerateContent(url, apiKey, bodyStandard);
                        String text = extractText(retryRes);
                        if (StringUtils.hasText(text)) {
                            return text.trim();
                        }
                    } catch (RestClientResponseException retryEx) {
                        ex = retryEx;
                        status = retryEx.getStatusCode().value();
                        detail = retryEx.getResponseBodyAsString();
                    } catch (RestClientException retryConnEx) {
                        lastException = retryConnEx;
                        log.warn("Gemini API retry connection error on model {}: {}", model, retryConnEx.getMessage());
                        continue;
                    }
                }

                lastException = ex;
                lastStatusCode = status;
                lastErrorDetail = detail;
                log.warn("Gemini API HTTP {} on model {}: {}", lastStatusCode, model, detail);
            } catch (RestClientException ex) {
                lastException = ex;
                log.warn("Gemini API connection error on model {}: {}", model, ex.getMessage());
            }
        }

        log.error("All Gemini models failed. status={}, lastError={}",
                lastStatusCode, lastException != null ? lastException.getMessage() : "unknown");

        if (lastStatusCode == 404) {
            throw new BadRequestException(
                    "Model Gemini cấu hình (" + configuredModel
                            + ") không hợp lệ hoặc không khả dụng cho API key hiện tại.");
        }
        if (lastStatusCode == 429) {
            throw new BadRequestException(
                    "Gemini API tạm thời vượt giới hạn tần suất (Quota 429). Vui lòng thử lại sau ít giây.");
        }
        if (lastStatusCode == 400) {
            throw new BadRequestException(
                    "Yêu cầu gửi tới Gemini API không hợp lệ (HTTP 400). Vui lòng kiểm tra GEMINI_API_KEY và GEMINI_API_MODEL trong .env.");
        }
        throw new BadRequestException("Không thể kết nối tới dịch vụ AI Coach lúc này. Vui lòng thử lại sau.");
    }

    /**
     * Đảm bảo chuỗi hội thoại gửi lên Gemini luôn bắt đầu bằng role "user", không có phần tử rỗng
     * và luôn luân phiên user <-> model để không bao giờ gây lỗi HTTP 400 INVALID_ARGUMENT.
     */
    private static List<Map<String, Object>> buildSanitizedContents(List<ChatMessage> history, String latestPrompt) {
        List<TurnEntry> turns = new ArrayList<>();
        if (history != null) {
            for (ChatMessage msg : history) {
                if (msg == null || !StringUtils.hasText(msg.getContent())) {
                    continue;
                }
                String role = msg.getSender() == ChatSender.USER ? "user" : "model";
                String text = msg.getContent().trim();
                if (turns.isEmpty() && "model".equals(role)) {
                    continue;
                }
                if (!turns.isEmpty() && turns.getLast().role.equals(role)) {
                    TurnEntry prev = turns.getLast();
                    turns.set(turns.size() - 1, new TurnEntry(role, prev.text + "\n" + text));
                } else {
                    turns.add(new TurnEntry(role, text));
                }
            }
        }

        String promptText = latestPrompt != null ? latestPrompt.trim() : "";
        if (!turns.isEmpty() && "user".equals(turns.getLast().role)) {
            TurnEntry prev = turns.getLast();
            turns.set(turns.size() - 1, new TurnEntry("user", prev.text + "\n" + promptText));
        } else {
            turns.add(new TurnEntry("user", promptText));
        }

        List<Map<String, Object>> contents = new ArrayList<>(turns.size());
        for (TurnEntry turn : turns) {
            contents.add(Map.of(
                    "role", turn.role,
                    "parts", List.of(Map.of("text", turn.text))
            ));
        }
        return contents;
    }

    private static boolean supportsZeroThinkingBudget(String model) {
        if (!StringUtils.hasText(model)) {
            return false;
        }
        String lower = model.toLowerCase(Locale.ROOT);
        // Các dòng *-lite không chấp nhận thinkingBudget=0 (trả HTTP 400 INVALID_ARGUMENT)
        return !lower.contains("lite");
    }

    /**
     * Nhúng câu hỏi với timeout cứng tối đa 500ms để không bao giờ chặn luồng chat.
     */
    public float[] embedQueryFast(String text) {
        if (!StringUtils.hasText(text) || !isValidApiKeyConfigured()) {
            return new float[0];
        }
        CompletableFuture<float[]> future = CompletableFuture.supplyAsync(
                () -> executeEmbedRequest(text, fastEmbedRestClient),
                EMBED_EXECUTOR
        );
        try {
            return future.get(QUERY_EMBED_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (Exception ex) {
            future.cancel(true);
            log.debug("Gemini fast query embed timeout/fallback (<= {}ms): {}", QUERY_EMBED_TIMEOUT_MS, ex.getMessage());
            return new float[0];
        }
    }

    public float[] embedDocumentForCache(String text) {
        return executeEmbedRequest(text, chatRestClient);
    }

    public float[] embedText(String text) {
        return embedQueryFast(text);
    }

    private float[] executeEmbedRequest(String text, RestClient client) {
        if (!StringUtils.hasText(text) || !isValidApiKeyConfigured()) {
            return new float[0];
        }
        String apiKey = geminiProperties.apiKey().trim();
        String baseUrl = resolveBaseUrl();
        String embeddingModel = normalizeModelName(
                StringUtils.hasText(geminiProperties.embeddingModel())
                        ? geminiProperties.embeddingModel()
                        : DEFAULT_EMBEDDING_MODEL
        );

        String url = baseUrl + "/models/" + embeddingModel + ":embedContent";
        Map<String, Object> body = Map.of(
                "model", "models/" + embeddingModel,
                "content", Map.of("parts", List.of(Map.of("text", text.trim())))
        );

        try {
            JsonNode response = client.post()
                    .uri(url)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null) {
                return new float[0];
            }
            JsonNode values = response.path("embedding").path("values");
            if (!values.isArray() || values.isEmpty()) {
                return new float[0];
            }
            float[] vector = new float[values.size()];
            double normSq = 0.0;
            for (int i = 0; i < values.size(); i++) {
                float v = (float) values.get(i).asDouble(0.0);
                vector[i] = v;
                normSq += (double) v * v;
            }
            if (normSq > 0.0) {
                float invNorm = (float) (1.0 / Math.sqrt(normSq));
                for (int i = 0; i < vector.length; i++) {
                    vector[i] *= invNorm;
                }
            }
            return vector;
        } catch (Exception ex) {
            log.debug("Gemini embedding fallback triggered ({}): {}", embeddingModel, ex.getMessage());
            return new float[0];
        }
    }

    private JsonNode postGenerateContent(String url, String apiKey, Map<String, Object> body) {
        return chatRestClient.post()
                .uri(url)
                .header("x-goog-api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);
    }

    private String resolveValidApiKeyOrThrow() {
        if (!isValidApiKeyConfigured()) {
            throw new BadRequestException("AI Coach chưa được cấu hình GEMINI_API_KEY hợp lệ trên máy chủ (.env)");
        }
        return geminiProperties.apiKey().trim();
    }

    private boolean isValidApiKeyConfigured() {
        if (geminiProperties == null || !StringUtils.hasText(geminiProperties.apiKey())) {
            return false;
        }
        String lower = geminiProperties.apiKey().trim().toLowerCase();
        return !lower.startsWith("change-me") && !lower.startsWith("your-");
    }

    private String resolveBaseUrl() {
        return StringUtils.hasText(geminiProperties.baseUrl())
                ? geminiProperties.baseUrl().trim().replaceAll("/+$", "")
                : DEFAULT_BASE_URL;
    }

    private static String normalizeModelName(String raw) {
        String trimmed = raw.trim();
        return trimmed.startsWith("models/") ? trimmed.substring("models/".length()) : trimmed;
    }

    private static boolean isInvalidApiKeyError(int statusCode, String body) {
        if (statusCode == 401 || statusCode == 403) {
            return true;
        }
        if (statusCode == 400 && body != null) {
            String upper = body.toUpperCase();
            return upper.contains("API_KEY_INVALID") || upper.contains("API KEY NOT VALID");
        }
        return false;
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

    private record TurnEntry(String role, String text) {
    }
}
