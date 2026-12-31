package com.gymmanagement.config.payment;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public record SepayReconciliationProperties(
        boolean enabled, String apiBaseUrl, String apiToken, String bankAccountId, int lookbackMinutes
) {
    @Autowired
    public SepayReconciliationProperties(SepayProperties sepay, Environment env) {
        this(sepay.enabled() && env.getProperty("GYM_SEPAY_RECONCILIATION_ENABLED", Boolean.class, false),
                sepay.mode() == SepayProperties.Mode.TEST
                        ? "https://userapi-sandbox.sepay.vn/v2" : "https://userapi.sepay.vn/v2",
                env.getProperty("GYM_SEPAY_" + sepay.mode() + "_API_TOKEN", ""),
                env.getProperty("GYM_SEPAY_BANK_ACCOUNT_ID", ""), 120);
    }

    public SepayReconciliationProperties {
        apiToken = apiToken == null ? "" : apiToken.strip().replaceFirst("(?i)^Bearer\\s+", "");
        enabled = enabled && SepayProperties.validSecret(apiToken);
    }

    @Override
    public String toString() {
        return "SepayReconciliationProperties[enabled=" + enabled + "]";
    }
}
