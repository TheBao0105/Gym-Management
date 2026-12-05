package com.gymmanagement.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.vietqr")
public record VietQrProperties(
        String bankBin,
        String accountNo,
        String accountName,
        String template,
        int expiresMinutes
) {
}
