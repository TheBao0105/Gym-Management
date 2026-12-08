package com.gymmanagement.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties(prefix = "app.sepay")
public record SepayProperties(
        String webhookSecret,
        long timestampToleranceSeconds,
        long maxRetryWindowSeconds,
        long futureSkewSeconds,
        String webhookApiKey,
        String apiToken
) {
    @ConstructorBinding
    public SepayProperties(
            String webhookSecret,
            Long timestampToleranceSeconds,
            Long maxRetryWindowSeconds,
            Long futureSkewSeconds,
            String webhookApiKey,
            String apiToken
    ) {
        this(
                webhookSecret,
                timestampToleranceSeconds != null && timestampToleranceSeconds > 0 ? timestampToleranceSeconds : 300L,
                maxRetryWindowSeconds != null && maxRetryWindowSeconds > 0 ? maxRetryWindowSeconds : 2400L,
                futureSkewSeconds != null && futureSkewSeconds > 0 ? futureSkewSeconds : 60L,
                webhookApiKey,
                apiToken
        );
    }

    public SepayProperties(
            String webhookSecret,
            Long timestampToleranceSeconds,
            Long maxRetryWindowSeconds,
            Long futureSkewSeconds,
            String webhookApiKey
    ) {
        this(webhookSecret, timestampToleranceSeconds, maxRetryWindowSeconds, futureSkewSeconds, webhookApiKey, null);
    }

    public SepayProperties(String webhookSecret, long timestampToleranceSeconds, String webhookApiKey) {
        this(webhookSecret, timestampToleranceSeconds, 2400L, 60L, webhookApiKey, null);
    }

    public SepayProperties(String webhookApiKey) {
        this(null, 300L, 2400L, 60L, webhookApiKey, null);
    }

    @Override
    public String toString() {
        return "SepayProperties[webhookSecret=" + (webhookSecret != null && !webhookSecret.isBlank() ? "***REDACTED***" : "UNSET")
                + ", timestampToleranceSeconds=" + timestampToleranceSeconds
                + ", maxRetryWindowSeconds=" + maxRetryWindowSeconds
                + ", futureSkewSeconds=" + futureSkewSeconds
                + ", webhookApiKey=" + (webhookApiKey != null && !webhookApiKey.isBlank() ? "***REDACTED***" : "UNSET")
                + ", apiToken=" + (apiToken != null && !apiToken.isBlank() ? "***REDACTED***" : "UNSET") + "]";
    }
}
