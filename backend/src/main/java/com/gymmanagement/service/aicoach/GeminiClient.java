package com.gymmanagement.service.aicoach;

import com.gymmanagement.config.aicoach.GeminiProperties;
import com.gymmanagement.entity.aicoach.ChatMessage;
import com.gymmanagement.enums.aicoach.ChatSender;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
@Slf4j
public class GeminiClient {

    private static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta";
    private static final String DEFAULT_CHAT_MODEL = "gemini-3.5-flash-lite";
    private static final String DEFAULT_EMBEDDING_MODEL = "gemini-embedding-001";
    private static final long QUERY_EMBED_TIMEOUT_MS = 500L;
    private static final int MAX_OUTPUT_TOKENS = 1024;
    private static final Duration CHAT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration RETRY_WINDOW = Duration.ofSeconds(2);

    private static final ExecutorService EMBED_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private final GeminiProperties geminiProperties;
    private volatile boolean thinkingOptionRejected;
    private final RestClient chatRestClient;
    private final RestClient fastEmbedRestClient;

    public GeminiClient(GeminiProperties geminiProperties) {
        this.geminiProperties = geminiProperties;

        // Share the connection pool for embedding and generation, with separate request timeouts.
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        this.chatRestClient = buildClient(http, CHAT_TIMEOUT);
        this.fastEmbedRestClient = buildClient(http, Duration.ofMillis(QUERY_EMBED_TIMEOUT_MS));
    }

    private static RestClient buildClient(HttpClient http, Duration timeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        return RestClient.builder().requestFactory(factory).build();
    }

    public String generateReply(String systemInstruction, List<ChatMessage> history, String latestPrompt) {
        String apiKey = resolveValidApiKeyOrThrow();
        String baseUrl = resolveBaseUrl();
        String configuredModel = normalizeModelName(
                StringUtils.hasText(geminiProperties.model()) ? geminiProperties.model() : DEFAULT_CHAT_MODEL);

        List<Map<String, Object>> contents = buildSanitizedContents(history, latestPrompt);

        String model = configuredModel;
        boolean useThinkingOption = !thinkingOptionRejected && !configuredModel.toLowerCase(Locale.ROOT).contains("lite");
        long started = System.nanoTime();
        for (int attempt = 0; attempt < 2; attempt++) {
            String url = baseUrl + "/models/" + model + ":generateContent";
            Map<String, Object> config = useThinkingOption
                    ? Map.of("temperature", 0.3, "maxOutputTokens", MAX_OUTPUT_TOKENS,
                            "thinkingConfig", fastThinkingConfig(model))
                    : Map.of("temperature", 0.3, "maxOutputTokens", MAX_OUTPUT_TOKENS);
            Map<String, Object> body = Map.of(
                    "systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
                    "contents", contents,
                    "generationConfig", config);
            try {
                String text = extractText(postJson(chatRestClient, url, apiKey, body));
                if (!StringUtils.hasText(text)) {
                    throw new BadRequestException("AI Coach chưa nhận được câu trả lời đầy đủ.");
                }
                return text.trim();
            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                String detail = ex.getResponseBodyAsString();
                if (isInvalidApiKeyError(status, detail)) {
                    throw new BadRequestException("Không thể xác thực dịch vụ AI Coach.");
                }
                // Only retry fast configuration errors. Never cycle through models on outages or quota limits.
                boolean canRetry = attempt == 0 && System.nanoTime() - started < RETRY_WINDOW.toNanos();
                if (canRetry && status == 400 && useThinkingOption
                        && detail.toLowerCase(Locale.ROOT).contains("thinking")) {
                    thinkingOptionRejected = true;
                    useThinkingOption = false;
                    continue;
                }
                if (canRetry && status == 404 && baseUrl.equals(DEFAULT_BASE_URL)) {
                    model = configuredModel.equals("gemini-flash-lite-latest")
                            ? "gemini-flash-latest" : "gemini-flash-lite-latest";
                    useThinkingOption = false;
                    continue;
                }
                log.warn("AI Coach provider returned HTTP {} for model {}", status, model);
                break;
            } catch (RestClientException ex) {
                log.warn("AI Coach provider unavailable for model {} ({})", model, ex.getClass().getSimpleName());
                break;
            }
        }
        throw new BadRequestException("Dịch vụ AI Coach tạm thời không khả dụng.");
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
                appendTurn(turns, role, msg.getContent().trim());
            }
        }

        appendTurn(turns, "user", latestPrompt != null ? latestPrompt.trim() : "");

        List<Map<String, Object>> contents = new ArrayList<>(turns.size());
        for (TurnEntry turn : turns) {
            contents.add(Map.of(
                    "role", turn.role,
                    "parts", List.of(Map.of("text", turn.text))
            ));
        }
        return contents;
    }

    private static void appendTurn(List<TurnEntry> turns, String role, String text) {
        if (turns.isEmpty() && "model".equals(role)) return;
        if (!turns.isEmpty() && turns.getLast().role.equals(role)) {
            turns.set(turns.size() - 1, new TurnEntry(role, turns.getLast().text + "\n" + text));
        } else {
            turns.add(new TurnEntry(role, text));
        }
    }

    private static Map<String, Object> fastThinkingConfig(String model) {
        // Gemini 3 Flash uses a thinking level instead of the 2.5 token budget.
        if (model.startsWith("gemini-3.6-flash") || model.startsWith("gemini-3-flash")) {
            return Map.of("thinkingLevel", "MINIMAL");
        }
        return Map.of("thinkingBudget", 0);
    }

    public float[] embedQueryFast(String text) {
        if (!StringUtils.hasText(text) || !isValidApiKeyConfigured()) {
            return new float[0];
        }
        Future<float[]> future = EMBED_EXECUTOR.submit(() -> executeEmbedRequest(text, fastEmbedRestClient));
        try {
            return future.get(QUERY_EMBED_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            return new float[0];
        } catch (ExecutionException | TimeoutException ex) {
            future.cancel(true);
            log.debug("Query embedding unavailable ({})", ex.getClass().getSimpleName());
            return new float[0];
        }
    }

    String embeddingModel() {
        return normalizeModelName(StringUtils.hasText(geminiProperties.embeddingModel())
                ? geminiProperties.embeddingModel() : DEFAULT_EMBEDDING_MODEL);
    }

    public float[] embedDocumentForCache(String text) {
        return executeEmbedRequest(text, chatRestClient);
    }

    private float[] executeEmbedRequest(String text, RestClient client) {
        if (!StringUtils.hasText(text) || !isValidApiKeyConfigured()) {
            return new float[0];
        }
        String apiKey = geminiProperties.apiKey().trim();
        String baseUrl = resolveBaseUrl();
        String embeddingModel = embeddingModel();
        String url = baseUrl + "/models/" + embeddingModel + ":embedContent";
        Map<String, Object> body = Map.of(
                "model", "models/" + embeddingModel,
                "content", Map.of("parts", List.of(Map.of("text", text.trim())))
        );

        try {
            JsonNode response = postJson(client, url, apiKey, body);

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
            if (normSq == 0.0 || !Double.isFinite(normSq)) return new float[0];
            float invNorm = (float) (1.0 / Math.sqrt(normSq));
            for (int i = 0; i < vector.length; i++) {
                vector[i] *= invNorm;
            }
            return vector;
        } catch (Exception ex) {
            log.debug("Embedding unavailable for model {} ({})", embeddingModel, ex.getClass().getSimpleName());
            return new float[0];
        }
    }

    private static JsonNode postJson(RestClient client, String url, String apiKey, Map<String, Object> body) {
        return client.post()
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

    public boolean isValidApiKeyConfigured() {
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
        JsonNode candidate = candidates.get(0);
        if (!"STOP".equals(candidate.path("finishReason").asString("STOP"))) return null;
        JsonNode parts = candidate.path("content").path("parts");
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
        return sb.isEmpty() ? null : sb.toString();
    }

    private record TurnEntry(String role, String text) {
    }
}
