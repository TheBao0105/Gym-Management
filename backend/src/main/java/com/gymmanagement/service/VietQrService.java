package com.gymmanagement.service;

import com.gymmanagement.config.MbBankProperties;
import com.gymmanagement.config.VietQrProperties;
import com.gymmanagement.exception.BadRequestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;

/**
 * Dịch vụ tạo Dynamic QR chuẩn SePay VietQR cho tài khoản MB Bank.
 * Endpoint chính thức: https://vietqr.app/img?acc={acc}&bank={bank}&amount={amount}&des={des}
 */
@Service
public class VietQrService {

    public static final String MB_BANK_BIN = "970422";
    private static final String DEFAULT_SEPAY_QR_BASE = "https://vietqr.app/img";
    private static final String DEFAULT_MB_BANK_CODE = "MBBank";
    private static final int DEFAULT_EXPIRES_MINUTES = 15;

    private final MbBankProperties mbBankProperties;
    private final VietQrProperties vietQrProperties;

    @Autowired
    public VietQrService(MbBankProperties mbBankProperties, VietQrProperties vietQrProperties) {
        this.mbBankProperties = mbBankProperties;
        this.vietQrProperties = vietQrProperties;
    }

    public VietQrService(MbBankProperties mbBankProperties) {
        this(mbBankProperties, null);
    }

    public String getConfiguredBankCode() {
        if (mbBankProperties != null && isConfiguredValue(mbBankProperties.bankCode())) {
            String raw = mbBankProperties.bankCode().trim();
            if ("MB_BANK".equalsIgnoreCase(raw)
                    || "MBBANK".equalsIgnoreCase(raw)
                    || "MB".equalsIgnoreCase(raw)
                    || MB_BANK_BIN.equals(raw)) {
                return DEFAULT_MB_BANK_CODE;
            }
            return raw;
        }
        return DEFAULT_MB_BANK_CODE;
    }

    public String getConfiguredAccountNo() {
        if (mbBankProperties != null && isConfiguredValue(mbBankProperties.accountNumber())) {
            return normalizeAccountNumber(mbBankProperties.accountNumber());
        }
        if (vietQrProperties != null && isConfiguredValue(vietQrProperties.accountNo())) {
            return normalizeAccountNumber(vietQrProperties.accountNo());
        }
        throw new BadRequestException("Chưa cấu hình số tài khoản MB Bank nhận thanh toán (MB_ACCOUNT_NUMBER)");
    }

    public String getConfiguredAccountName() {
        if (mbBankProperties != null && isConfiguredValue(mbBankProperties.accountName())) {
            return mbBankProperties.accountName().trim();
        }
        if (vietQrProperties != null && isConfiguredValue(vietQrProperties.accountName())) {
            return vietQrProperties.accountName().trim();
        }
        return null;
    }

    public int getExpiresMinutes() {
        if (mbBankProperties != null && mbBankProperties.expiresMinutes() > 0) {
            return mbBankProperties.expiresMinutes();
        }
        if (vietQrProperties != null && vietQrProperties.expiresMinutes() > 0) {
            return vietQrProperties.expiresMinutes();
        }
        return DEFAULT_EXPIRES_MINUTES;
    }

    public String buildQrImageUrl(Long amount, String transferContent) {
        if (amount == null || amount <= 0) {
            throw new BadRequestException("Số tiền tạo mã QR phải lớn hơn 0 VND");
        }
        if (!StringUtils.hasText(transferContent)) {
            throw new BadRequestException("Nội dung chuyển khoản (mã giao dịch) không được để trống");
        }

        String accountNo = getConfiguredAccountNo();
        String bankCode = getConfiguredBankCode();
        String baseUrl = (mbBankProperties != null && StringUtils.hasText(mbBankProperties.qrBaseUrl()))
                ? mbBankProperties.qrBaseUrl().trim()
                : DEFAULT_SEPAY_QR_BASE;
        String template = (mbBankProperties != null && StringUtils.hasText(mbBankProperties.qrTemplate()))
                ? mbBankProperties.qrTemplate().trim()
                : null;

        String encodedAcc = UriUtils.encodeQueryParam(accountNo, StandardCharsets.UTF_8);
        String encodedBank = UriUtils.encodeQueryParam(bankCode, StandardCharsets.UTF_8);
        String encodedDes = UriUtils.encodeQueryParam(transferContent.trim(), StandardCharsets.UTF_8);

        StringBuilder url = new StringBuilder(baseUrl)
                .append("?acc=").append(encodedAcc)
                .append("&bank=").append(encodedBank)
                .append("&amount=").append(amount)
                .append("&des=").append(encodedDes);

        if (StringUtils.hasText(template)) {
            url.append("&template=").append(UriUtils.encodeQueryParam(template, StandardCharsets.UTF_8));
        }

        return url.toString();
    }

    private static boolean isConfiguredValue(String raw) {
        if (!StringUtils.hasText(raw)) {
            return false;
        }
        String lower = raw.trim().toLowerCase();
        return !lower.startsWith("your-")
                && !lower.startsWith("your ")
                && !lower.startsWith("change-me");
    }

    private static String normalizeAccountNumber(String raw) {
        String normalized = raw.trim().replaceAll("[\\s-]+", "");
        if (!normalized.matches("^[A-Za-z0-9]{6,30}$")) {
            throw new BadRequestException("Định dạng số tài khoản MB Bank không hợp lệ (MB_ACCOUNT_NUMBER)");
        }
        return normalized;
    }
}
