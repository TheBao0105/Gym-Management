package com.gymmanagement.service.payment;

import com.gymmanagement.config.payment.SepayProperties;
import com.gymmanagement.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;

@Service
@RequiredArgsConstructor
public class VietQrService {

    private final SepayProperties sepay;

    public String getConfiguredBankCode() {
        return sepay.bank();
    }

    public String getConfiguredAccountNo() {
        if (!sepay.enabled()) {
            throw new BadRequestException("Thanh toán SePay đang tắt.");
        }
        return sepay.recipient();
    }

    public boolean canDisplayQr() {
        return sepay.enabled() && sepay.mode() == SepayProperties.Mode.LIVE;
    }

    public String buildQrImageUrl(Long amount, String transferContent) {
        if (amount == null || amount <= 0 || !StringUtils.hasText(transferContent)) {
            throw new BadRequestException("Số tiền hoặc nội dung chuyển khoản không hợp lệ.");
        }
        String recipient = getConfiguredAccountNo();
        // QR của tài khoản sao chép trong SePay Test vẫn có thể chuyển tiền thật.
        if (!canDisplayQr()) {
            return null;
        }
        return UriComponentsBuilder.fromUriString("https://vietqr.app/img")
                .queryParam("acc", recipient)
                .queryParam("bank", sepay.bank())
                .queryParam("amount", amount)
                .queryParam("des", transferContent.trim())
                .queryParam("template", "compact")
                .build().encode().toUriString();
    }
}
