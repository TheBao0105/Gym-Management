package com.gymmanagement.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.sepay.reconciliation")
public record SepayReconciliationProperties(
        boolean enabled,
        String apiBaseUrl,
        String apiToken,
        String bankAccountId,
        int lookbackMinutes
) {
    @Override
    public String toString() {
        return "SepayReconciliationProperties[enabled=" + enabled
                + ", apiBaseUrl=" + apiBaseUrl
                + ", apiToken=" + (apiToken != null && !apiToken.isBlank() ? "***REDACTED***" : "UNSET")
                + ", bankAccountId=" + (bankAccountId != null && !bankAccountId.isBlank() ? "***CONFIGURED***" : "UNSET")
                + ", lookbackMinutes=" + lookbackMinutes + "]";
    }
}
