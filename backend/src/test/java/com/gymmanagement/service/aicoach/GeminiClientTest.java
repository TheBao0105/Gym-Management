package com.gymmanagement.service.aicoach;

import com.gymmanagement.config.aicoach.GeminiProperties;
import com.gymmanagement.exception.BadRequestException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GeminiClientTest {
    private HttpServer server;
    private GeminiClient client;
    private final List<String> requests = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startLocalProvider() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        client = new GeminiClient(new GeminiProperties("test-only", "local-model", "local-embedding",
                "http://127.0.0.1:" + server.getAddress().getPort()));
    }

    @AfterEach
    void stopLocalProvider() {
        server.stop(0);
    }

    @Test
    void flashUsesLowLatencyLevelWithoutTheLegacyThinkingBudget() {
        client = new GeminiClient(new GeminiProperties("test-only", "models/gemini-3.6-flash",
                "http://127.0.0.1:" + server.getAddress().getPort()));
        server.createContext("/models/gemini-3.6-flash:generateContent", exchange -> {
            readBody(exchange);
            respond(exchange, 200, """
                    {"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"Đáp án."}]}}]}
                    """);
        });
        assertThat(ask()).isEqualTo("Đáp án.");
        assertThat(requests).singleElement().asString().contains("thinkingLevel", "MINIMAL")
                .doesNotContain("thinkingBudget");
    }

    @Test
    void retriesUnsupportedThinkingOptionOnceAndRemembersItForLaterRequests() {
        server.createContext("/", exchange -> {
            String body = readBody(exchange);
            if (body.contains("thinkingConfig")) {
                respond(exchange, 400, """
                        {"error":{"message":"Unsupported thinkingConfig"}}
                        """);
            } else {
                respond(exchange, 200, """
                        {"candidates":[{"finishReason":"STOP","content":{"parts":[
                        {"thought":true,"text":"private"},{"text":"Đáp án."}]}}]}
                        """);
            }
        });
        assertThat(ask()).isEqualTo("Đáp án.");
        assertThat(ask()).isEqualTo("Đáp án.");
        assertThat(requests).hasSize(3);
        assertThat(requests.getFirst()).contains("thinkingConfig");
        assertThat(requests.getLast()).doesNotContain("thinkingConfig");
    }

    @Test
    void rejectsEmptyInternalAndTruncatedRepliesSoChatCanUseItsSources() {
        var replies = List.of("""
                {"candidates":[]}
                """, """
                {"candidates":[{"content":{"parts":[{"thought":true,"text":"private"}]}}]}
                """, """
                {"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"text":"unfinished"}]}}]}
                """);
        server.createContext("/", exchange -> {
            readBody(exchange);
            respond(exchange, 200, replies.get(requests.size() - 1));
        });
        for (int i = 0; i < replies.size(); i++) {
            assertThatThrownBy(this::ask).isInstanceOf(BadRequestException.class)
                    .hasMessageNotContaining("private").hasMessageNotContaining("unfinished");
        }
        assertThat(requests).hasSize(3);
    }

    @Test
    void normalizesEmbeddingsAndRejectsEmptyVectorsBeforeCaching() {
        server.createContext("/models/local-embedding:embedContent", exchange -> {
            String request = readBody(exchange);
            respond(exchange, 200, request.contains("missing") ? """
                    {"embedding":{"values":[0,0]}}
                    """ : """
                    {"embedding":{"values":[3,4]}}
                    """);
        });
        assertThat(client.embedDocumentForCache("document")).containsExactly(0.6f, 0.8f);
        assertThat(client.embedQueryFast("question")).containsExactly(0.6f, 0.8f);
        assertThat(client.embedDocumentForCache("missing")).isEmpty();
    }

    @Test
    void aStalledQueryEmbeddingFallsBackWithoutWaitingForTheChatTimeout() {
        CountDownLatch release = new CountDownLatch(1);
        server.createContext("/", exchange -> {
            try (exchange) {
                readBody(exchange);
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            long start = System.nanoTime();
            assertThat(client.embedQueryFast("question")).isEmpty();
            assertThat(System.nanoTime() - start).isLessThan(TimeUnit.SECONDS.toNanos(3));
            assertThat(requests).hasSize(1);
        } finally {
            release.countDown();
        }
    }

    @Test
    void doesNotRepeatRateLimitedRequestsOrExposeProviderBody() {
        server.createContext("/", exchange -> {
            readBody(exchange);
            respond(exchange, 429, """
                    {"error":{"message":"sensitive information"}}
                    """);
        });
        assertThatThrownBy(this::ask).isInstanceOf(BadRequestException.class)
                .hasMessageNotContaining("sensitive information");
        assertThat(requests).hasSize(1);
    }

    private String ask() {
        return client.generateReply("Answer from the provided context", List.of(), "Question");
    }

    private String readBody(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(body);
        return body;
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        try (exchange) {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
