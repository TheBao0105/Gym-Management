package com.gymmanagement.service;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Pipeline RAG In-Memory tốc độ cao:
 * - Đọc & chia chunk các file trong classpath:knowledge/ khi khởi động.
 * - Pre-compute và cache sẵn vector embedding cho toàn bộ chunk 1 lần duy nhất
 * bất đồng bộ (async) sau startup;
 * TUYỆT ĐỐI KHÔNG nhúng lại tài liệu khi người dùng đang chat.
 * - Khi người dùng hỏi: gọi embedContent với timeout cứng 1500ms; nếu quá hạn
 * hoặc lỗi thì fallback ngay sang
 * BM25/keyword cục bộ (xử lý cả tiếng Việt có dấu và không dấu) để lấy Top 3
 * đoạn liên quan nhất.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiKnowledgeRagService {

    private static final int MAX_CHUNK_CHARS = 750;
    private static final double BM25_K1 = 1.5;
    private static final double BM25_B = 0.75;
    private static final String[] KNOWLEDGE_PATTERNS = {
            "classpath*:knowledge/*.md",
            "classpath*:knowledge/*.txt"
    };

    private final GeminiClient geminiClient;

    private final List<KnowledgeChunk> chunks = new CopyOnWriteArrayList<>();
    private final Map<String, float[]> embeddingCache = new ConcurrentHashMap<>();
    private final Map<String, Double> unaccentedIdf = new ConcurrentHashMap<>();
    private final Map<String, Double> accentedIdf = new ConcurrentHashMap<>();
    private volatile double avgDocLength = 1.0;

    public record KnowledgeChunk(
            String id,
            String source,
            String title,
            String content,
            String normalizedSearchText,
            String normalizedAccentedText,
            String normalizedUnaccentedTitle,
            String normalizedAccentedTitle,
            Map<String, Integer> unaccentedTermFreq,
            Map<String, Integer> accentedTermFreq,
            int tokenLength) {
    }

    private record ScoredChunk(KnowledgeChunk chunk, double score) {
    }

    @PostConstruct
    public void ingestKnowledgeFiles() {
        List<KnowledgeChunk> loaded = new ArrayList<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();

        for (String pattern : KNOWLEDGE_PATTERNS) {
            try {
                Resource[] resources = resolver.getResources(pattern);
                Arrays.sort(resources, Comparator.comparing(r -> r.getFilename() != null ? r.getFilename() : ""));
                for (Resource resource : resources) {
                    if (!resource.isReadable()) {
                        continue;
                    }
                    String fileName = resource.getFilename() != null ? resource.getFilename() : "knowledge.md";
                    try (InputStream in = resource.getInputStream()) {
                        String rawText = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                        loaded.addAll(chunkDocument(fileName, rawText));
                    }
                }
            } catch (Exception ex) {
                log.warn("Could not read knowledge pattern {}: {}", pattern, ex.getMessage());
            }
        }

        chunks.clear();
        chunks.addAll(loaded);
        embeddingCache.clear();
        rebuildBm25Statistics(loaded);
        log.info("AI Coach RAG ingested {} knowledge chunks into memory", chunks.size());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void triggerAsyncEmbeddingPrecomputeOnStartup() {
        // Dùng trực tiếp chỉ mục BM25 tiếng Việt (có dấu + không dấu) trong bộ nhớ (<
        // 1ms),
        // tránh tốn quota Gemini API khi khởi động và không gây trễ trước bước
        // generateContent.
    }

    public List<KnowledgeChunk> retrieveTopK(String query, int topK) {
        if (chunks.isEmpty() || !StringUtils.hasText(query) || topK <= 0) {
            return List.of();
        }
        int limit = Math.min(topK, chunks.size());

        // Nếu cache vector đã có sẵn thì chỉ cho phép tối đa 500ms; mặc định truy xuất
        // trực tiếp bằng BM25 tiếng Việt không độ trễ mạng
        if (!embeddingCache.isEmpty() && geminiClient != null) {
            float[] queryVector = geminiClient.embedQueryFast(query);
            if (queryVector != null && queryVector.length > 0) {
                List<ScoredChunk> vectorRanked = new ArrayList<>(chunks.size());
                for (KnowledgeChunk chunk : chunks) {
                    float[] chunkVec = embeddingCache.get(chunk.id());
                    if (chunkVec != null && chunkVec.length == queryVector.length) {
                        double sim = cosineSimilarity(queryVector, chunkVec);
                        vectorRanked.add(new ScoredChunk(chunk, sim));
                    }
                }
                if (vectorRanked.size() >= limit) {
                    return vectorRanked.stream()
                            .sorted(Comparator.comparingDouble(ScoredChunk::score).reversed())
                            .limit(limit)
                            .map(ScoredChunk::chunk)
                            .toList();
                }
            }
        }

        return bm25FallbackRetrieve(query, limit);
    }

    private List<KnowledgeChunk> bm25FallbackRetrieve(String query, int limit) {
        String unaccentedQuery = normalizeUnaccented(query);
        String accentedQuery = normalizeAccented(query);

        Set<String> unaccentedTokens = tokenize(unaccentedQuery);
        Set<String> accentedTokens = tokenize(accentedQuery);

        if (unaccentedTokens.isEmpty() && accentedTokens.isEmpty()) {
            return chunks.subList(0, limit);
        }

        List<String> unaccentedList = new ArrayList<>(unaccentedTokens);
        List<String> queryBigrams = new ArrayList<>();
        for (int i = 0; i + 1 < unaccentedList.size(); i++) {
            queryBigrams.add(unaccentedList.get(i) + " " + unaccentedList.get(i + 1));
        }

        double avgLen = Math.max(1.0, this.avgDocLength);
        List<ScoredChunk> scored = new ArrayList<>(chunks.size());

        for (KnowledgeChunk chunk : chunks) {
            double score = 0.0;
            double lengthNorm = 1.0 - BM25_B + BM25_B * (chunk.tokenLength() / avgLen);

            // 1. Điểm BM25 trên tiếng Việt không dấu (bắt được cả truy vấn gõ không dấu)
            for (String token : unaccentedTokens) {
                int tf = chunk.unaccentedTermFreq().getOrDefault(token, 0);
                if (tf > 0) {
                    double idf = unaccentedIdf.getOrDefault(token, 0.5);
                    score += idf * ((tf * (BM25_K1 + 1.0)) / (tf + BM25_K1 * lengthNorm));
                }
                if (chunk.normalizedUnaccentedTitle().contains(token)) {
                    score += 1.4;
                }
            }

            // 2. Điểm thưởng chính xác ngữ nghĩa tiếng Việt có dấu (phân biệt "cơ"/"cổ",
            // "mỡ"/"mở", v.v.)
            for (String token : accentedTokens) {
                int tf = chunk.accentedTermFreq().getOrDefault(token, 0);
                if (tf > 0) {
                    double idf = accentedIdf.getOrDefault(token, 0.6);
                    score += 1.35 * idf * ((tf * (BM25_K1 + 1.0)) / (tf + BM25_K1 * lengthNorm));
                }
                if (chunk.normalizedAccentedTitle().contains(token)) {
                    score += 1.8;
                }
            }

            // 3. Điểm thưởng cụm từ ghép (bigram) tiếng Việt
            for (String bigram : queryBigrams) {
                if (chunk.normalizedUnaccentedTitle().contains(bigram)) {
                    score += 2.5;
                }
                if (chunk.normalizedSearchText().contains(bigram)) {
                    score += 1.2;
                }
            }

            scored.add(new ScoredChunk(chunk, score));
        }

        return scored.stream()
                .sorted(Comparator.comparingDouble(ScoredChunk::score).reversed())
                .limit(limit)
                .map(ScoredChunk::chunk)
                .toList();
    }

    private void rebuildBm25Statistics(List<KnowledgeChunk> loaded) {
        unaccentedIdf.clear();
        accentedIdf.clear();
        if (loaded.isEmpty()) {
            avgDocLength = 1.0;
            return;
        }

        int n = loaded.size();
        long totalTokens = 0L;
        Map<String, Integer> unaccentedDf = new HashMap<>();
        Map<String, Integer> accentedDf = new HashMap<>();

        for (KnowledgeChunk chunk : loaded) {
            totalTokens += chunk.tokenLength();
            for (String term : chunk.unaccentedTermFreq().keySet()) {
                unaccentedDf.merge(term, 1, Integer::sum);
            }
            for (String term : chunk.accentedTermFreq().keySet()) {
                accentedDf.merge(term, 1, Integer::sum);
            }
        }

        avgDocLength = Math.max(1.0, (double) totalTokens / n);
        for (Map.Entry<String, Integer> e : unaccentedDf.entrySet()) {
            int df = e.getValue();
            unaccentedIdf.put(e.getKey(), Math.log(1.0 + (n - df + 0.5) / (df + 0.5)));
        }
        for (Map.Entry<String, Integer> e : accentedDf.entrySet()) {
            int df = e.getValue();
            accentedIdf.put(e.getKey(), Math.log(1.0 + (n - df + 0.5) / (df + 0.5)));
        }
    }

    static List<KnowledgeChunk> chunkDocument(String source, String rawText) {
        if (!StringUtils.hasText(rawText)) {
            return List.of();
        }
        String cleaned = rawText.replace("\r\n", "\n").trim();
        if (cleaned.startsWith("\uFEFF")) {
            cleaned = cleaned.substring(1);
        }

        List<KnowledgeChunk> result = new ArrayList<>();
        String docTitle = source;
        String currentSection = source;
        StringBuilder buffer = new StringBuilder();
        int index = 0;

        for (String line : cleaned.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("# ") && docTitle.equals(source)) {
                docTitle = trimmed.substring(2).trim();
                currentSection = docTitle;
                continue;
            }
            if (trimmed.startsWith("## ") || trimmed.startsWith("### ")) {
                if (!buffer.isEmpty()) {
                    index = appendBufferChunks(result, source, currentSection, buffer.toString().trim(), index);
                    buffer.setLength(0);
                }
                currentSection = trimmed.replaceFirst("^#+\\s*", "").trim();
                continue;
            }
            if (!trimmed.isEmpty()) {
                if (!buffer.isEmpty()) {
                    buffer.append('\n');
                }
                buffer.append(trimmed);
            } else if (buffer.length() >= MAX_CHUNK_CHARS) {
                index = appendBufferChunks(result, source, currentSection, buffer.toString().trim(), index);
                buffer.setLength(0);
            }
        }

        if (!buffer.isEmpty()) {
            appendBufferChunks(result, source, currentSection, buffer.toString().trim(), index);
        }
        return result;
    }

    private static int appendBufferChunks(
            List<KnowledgeChunk> target,
            String source,
            String title,
            String sectionText,
            int startIdx) {
        if (!StringUtils.hasText(sectionText)) {
            return startIdx;
        }
        int idx = startIdx;
        if (sectionText.length() <= MAX_CHUNK_CHARS) {
            idx++;
            target.add(buildChunk(source, idx, title, sectionText));
            return idx;
        }

        StringBuilder part = new StringBuilder();
        for (String sentenceOrLine : sectionText.split("\n")) {
            if (!part.isEmpty() && part.length() + sentenceOrLine.length() + 1 > MAX_CHUNK_CHARS) {
                idx++;
                target.add(buildChunk(source, idx, title, part.toString().trim()));
                part.setLength(0);
            }
            if (!part.isEmpty()) {
                part.append('\n');
            }
            part.append(sentenceOrLine);
        }
        if (!part.isEmpty()) {
            idx++;
            target.add(buildChunk(source, idx, title, part.toString().trim()));
        }
        return idx;
    }

    private static KnowledgeChunk buildChunk(String source, int idx, String title, String content) {
        String id = source + "#chunk-" + idx;
        String combined = title + " " + content;
        String unaccentedText = normalizeUnaccented(combined);
        String accentedText = normalizeAccented(combined);
        String unaccentedTitle = normalizeUnaccented(title);
        String accentedTitle = normalizeAccented(title);

        Map<String, Integer> unaccentedFreq = countTermFreq(unaccentedText);
        Map<String, Integer> accentedFreq = countTermFreq(accentedText);
        int tokenLen = Math.max(1, unaccentedFreq.values().stream().mapToInt(Integer::intValue).sum());

        return new KnowledgeChunk(
                id,
                source,
                title,
                content,
                unaccentedText,
                accentedText,
                unaccentedTitle,
                accentedTitle,
                Map.copyOf(unaccentedFreq),
                Map.copyOf(accentedFreq),
                tokenLen);
    }

    private static Map<String, Integer> countTermFreq(String normalizedText) {
        Map<String, Integer> freq = new HashMap<>();
        if (!StringUtils.hasText(normalizedText)) {
            return freq;
        }
        for (String token : normalizedText.split("\\s+")) {
            if (token.length() >= 2) {
                freq.merge(token, 1, Integer::sum);
            }
        }
        return freq;
    }

    private static Set<String> tokenize(String normalizedText) {
        if (!StringUtils.hasText(normalizedText)) {
            return Set.of();
        }
        return Arrays.stream(normalizedText.split("\\s+"))
                .filter(t -> t.length() >= 2)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static double cosineSimilarity(float[] a, float[] b) {
        int len = Math.min(a.length, b.length);
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < len; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    static String normalizeUnaccented(String input) {
        if (!StringUtils.hasText(input)) {
            return "";
        }
        String decomposed = Normalizer.normalize(
                input.toLowerCase(Locale.ROOT).replace('đ', 'd'),
                Normalizer.Form.NFD);
        return decomposed
                .replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String normalizeAccented(String input) {
        if (!StringUtils.hasText(input)) {
            return "";
        }
        String nfc = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        return nfc
                .replaceAll("[^\\p{L}\\p{N}\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
