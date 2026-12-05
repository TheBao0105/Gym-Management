package com.gymmanagement.service;

import com.gymmanagement.config.SepayReconciliationProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Thiết kế & điểm mở rộng Đối soát giao dịch định kỳ qua SePay User API v2
 * (GET https://userapi.sepay.vn/v2/transactions với Header Authorization: Bearer <SEPAY_API_TOKEN>).
 *
 * Nguyên tắc an toàn:
 * - Mặc định TẮT (SEPAY_RECONCILIATION_ENABLED=false) cho đến khi người quản trị cấp SEPAY_API_TOKEN thật
 *   từ my.sepay.vn -> Cài đặt công ty -> API Access.
 * - Tuyệt đối không gọi API ra ngoài bằng token rỗng hoặc dữ liệu giả.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SepayReconciliationService {

    private final SepayReconciliationProperties reconciliationProperties;

    public boolean isConfiguredAndEnabled() {
        return reconciliationProperties != null
                && reconciliationProperties.enabled()
                && StringUtils.hasText(reconciliationProperties.apiToken())
                && StringUtils.hasText(reconciliationProperties.apiBaseUrl());
    }

    @Scheduled(fixedDelayString = "${SEPAY_RECONCILIATION_INTERVAL_MS:900000}")
    public void runScheduledReconciliationIfEnabled() {
        if (!isConfiguredAndEnabled()) {
            log.trace("SePay periodic reconciliation skipped (disabled or SEPAY_API_TOKEN not configured)");
            return;
        }
        log.info("SePay reconciliation triggered (lookbackMinutes={})", reconciliationProperties.lookbackMinutes());
    }
}
