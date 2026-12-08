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
 * Endpoint chính thức:
 * https://vietqr.app/img?acc={acc}&bank={bank}&amount={amount}&des={des}
 */
@Service
public class VietQrService {

    public static final String MB_BANK_BIN = "970422";
    private static final String DEFAULT_VIETQR_IO_BASE = "https://img.vietqr.io/image";
    private static final String DEFAULT_MB_BANK_CODE = "MBBank";
    private static final String DEFAULT_QR_TEMPLATE = "compact";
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

    public String getConfiguredBankBin() {
        if (vietQrProperties != null && isConfiguredValue(vietQrProperties.bankBin())) {
            String bin = vietQrProperties.bankBin().trim();
            if (bin.matches("^\\d{6}$")) {
                return bin;
            }
        }
        if (mbBankProperties != null && isConfiguredValue(mbBankProperties.bankCode())) {
            String code = mbBankProperties.bankCode().trim();
            if (code.matches("^\\d{6}$")) {
                return code;
            }
        }
        return MB_BANK_BIN;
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

    public String getConfiguredTemplate() {
        if (mbBankProperties != null && isConfiguredValue(mbBankProperties.qrTemplate())) {
            return mbBankProperties.qrTemplate().trim();
        }
        if (vietQrProperties != null && isConfiguredValue(vietQrProperties.template())) {
            return vietQrProperties.template().trim();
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
        String accountName = getConfiguredAccountName();
        String baseUrl = (mbBankProperties != null && StringUtils.hasText(mbBankProperties.qrBaseUrl()))
                ? mbBankProperties.qrBaseUrl().trim().replaceAll("/+$", "")
                : DEFAULT_VIETQR_IO_BASE;
        String template = getConfiguredTemplate();
        String cleanTransferContent = transferContent.trim();

        // Chuẩn VietQR Napas chính thức: https://img.vietqr.io/image/{BIN}-{ACCOUNT_NO}-{TEMPLATE}.png?amount=...&addInfo=...&accountName=...
        if (baseUrl.contains("img.vietqr.io")) {
            String bankBin = getConfiguredBankBin();
            String effectiveTemplate = StringUtils.hasText(template) ? template : DEFAULT_QR_TEMPLATE;
            String encodedAddInfo = UriUtils.encodeQueryParam(cleanTransferContent, StandardCharsets.UTF_8);

            String imageBase = baseUrl.endsWith("/image") ? baseUrl : baseUrl + "/image";
            StringBuilder url = new StringBuilder(imageBase)
                    .append('/')
                    .append(UriUtils.encodePathSegment(bankBin + "-" + accountNo + "-" + effectiveTemplate + ".png", StandardCharsets.UTF_8))
                    .append("?amount=").append(amount)
                    .append("&addInfo=").append(encodedAddInfo);

            if (StringUtils.hasText(accountName)) {
                url.append("&accountName=").append(UriUtils.encodeQueryParam(accountName, StandardCharsets.UTF_8));
            }
            return url.toString();
        }

        // Hỗ trợ chuẩn SePay QR (https://qr.sepay.vn/img hoặc https://vietqr.app/img)
        String bankCode = getConfiguredBankCode();
        String encodedAcc = UriUtils.encodeQueryParam(accountNo, StandardCharsets.UTF_8);
        String encodedBank = UriUtils.encodeQueryParam(bankCode, StandardCharsets.UTF_8);
        String encodedDes = UriUtils.encodeQueryParam(cleanTransferContent, StandardCharsets.UTF_8);

        StringBuilder url = new StringBuilder(baseUrl)
                .append("?acc=").append(encodedAcc)
                .append("&bank=").append(encodedBank)
                .append("&amount=").append(amount)
                .append("&des=").append(encodedDes);

        if (StringUtils.hasText(template)) {
            url.append("&template=").append(UriUtils.encodeQueryParam(template, StandardCharsets.UTF_8));
        }
        if (baseUrl.contains("qr.sepay.vn") && StringUtils.hasText(accountName)) {
            url.append("&accountName=").append(UriUtils.encodeQueryParam(accountName, StandardCharsets.UTF_8));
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
