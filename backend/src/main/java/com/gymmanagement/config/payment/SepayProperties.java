package com.gymmanagement.config.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Locale;

@ConfigurationProperties("gym.sepay")
public record SepayProperties(
        Mode mode, boolean enabled, String bank, String account, String va,
        String testWebhookSecret, String liveWebhookSecret
) {
    public enum Mode { TEST, LIVE }

    public SepayProperties {
        if (mode == null) {
            throw new IllegalArgumentException("GYM_SEPAY_MODE phải là TEST hoặc LIVE.");
        }
        bank = switch (clean(bank).toUpperCase(Locale.ROOT)) {
            case "MB", "MB_BANK", "MBBANK", "970422" -> "MBBank";
            default -> clean(bank);
        };
        account = clean(account).replaceAll("\\s+", "");
        va = clean(va);
        if (enabled) {
            if (!"MBBank".equals(bank) || !account.matches("[A-Za-z0-9]{1,30}") || !va.matches("[A-Za-z0-9]{0,30}")) {
                throw new IllegalArgumentException("Kiểm tra GYM_SEPAY_BANK (MBBank), GYM_SEPAY_ACCOUNT và GYM_SEPAY_VA.");
            }
            String secret = mode == Mode.TEST ? testWebhookSecret : liveWebhookSecret;
            if (!validSecret(secret) || !secret.equals(secret.strip())) {
                throw new IllegalArgumentException("Thiếu hoặc sai GYM_SEPAY_" + mode + "_WEBHOOK_SECRET.");
            }
            if (secret.equals(mode == Mode.TEST ? liveWebhookSecret : testWebhookSecret)) {
                throw new IllegalArgumentException("Khóa webhook TEST và LIVE phải khác nhau.");
            }
        }
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }

    static boolean validSecret(String value) {
        String key = clean(value).toLowerCase(Locale.ROOT);
        return !key.isEmpty() && !key.startsWith("your-") && !key.startsWith("change-me");
    }

    public String webhookSecret() {
        return mode == Mode.TEST ? testWebhookSecret : liveWebhookSecret;
    }

    public String recipient() {
        return va.isEmpty() ? account : va;
    }

    @Override
    public String toString() {
        return "SepayProperties[mode=" + mode + ", enabled=" + enabled + "]";
    }
}
