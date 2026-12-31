package com.gymmanagement.service;

import org.springframework.util.StringUtils;

import java.text.Normalizer;
import java.util.List;
import java.util.stream.Collectors;

public final class TextNormalizer {
    private TextNormalizer() {}

    public static String searchTerm(String value) {
        if (value == null) return null;
        String term = Normalizer.normalize(value, Normalizer.Form.NFC)
                .replaceAll("[\\s\\p{Z}\\u200B\\uFEFF]+", " ").trim();
        return term.isEmpty() ? null : term;
    }

    public static String trimOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    public static String joinLines(List<String> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        String joined = items.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .collect(Collectors.joining("\n"));
        return joined.isEmpty() ? null : joined;
    }
}
