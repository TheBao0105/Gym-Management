package com.gymmanagement.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.payment.mb-bank")
public record MbBankProperties(
        String bankCode,
        String accountNumber,
        String accountName,
        String qrBaseUrl,
        String qrTemplate,
        int expiresMinutes
) {
    @Override
    public String toString() {
        return "MbBankProperties[bankCode=" + bankCode
                + ", accountNumber=" + (accountNumber != null && !accountNumber.isBlank() ? "***CONFIGURED***" : "UNSET")
                + ", qrBaseUrl=" + qrBaseUrl
                + ", qrTemplate=" + qrTemplate
                + ", expiresMinutes=" + expiresMinutes + "]";
    }
}
