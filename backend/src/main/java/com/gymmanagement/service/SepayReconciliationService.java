package com.gymmanagement.service;

import com.gymmanagement.config.SepayProperties;
import com.gymmanagement.config.SepayReconciliationProperties;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.enums.PaymentStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class SepayReconciliationService {

    private static final String DEFAULT_API_BASE_URL = "https://userapi.sepay.vn/v2";

    private final SepayReconciliationProperties reconciliationProperties;
    private final SepayProperties sepayProperties;
    private final PaymentWebhookService paymentWebhookService;
    private final RestClient restClient;
    private final ConcurrentHashMap<Long, Object> inFlightPaymentLocks = new ConcurrentHashMap<>();

    @Autowired
    public SepayReconciliationService(
            SepayReconciliationProperties reconciliationProperties,
            SepayProperties sepayProperties,
            PaymentWebhookService paymentWebhookService) {
        this(reconciliationProperties, sepayProperties, paymentWebhookService, buildDefaultRestClient());
    }

    public SepayReconciliationService(
            SepayReconciliationProperties reconciliationProperties,
            SepayProperties sepayProperties,
            PaymentWebhookService paymentWebhookService,
            RestClient restClient) {
        this.reconciliationProperties = reconciliationProperties;
        this.sepayProperties = sepayProperties;
        this.paymentWebhookService = paymentWebhookService;
        this.restClient = restClient != null ? restClient : buildDefaultRestClient();
    }

    public SepayReconciliationService(SepayReconciliationProperties reconciliationProperties) {
        this(reconciliationProperties, null, null, buildDefaultRestClient());
    }

    private static RestClient buildDefaultRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(2500))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(4500));
        return RestClient.builder().requestFactory(factory).build();
    }

    public boolean isConfiguredAndEnabled() {
        return reconciliationProperties != null
                && reconciliationProperties.enabled()
                && hasValidApiToken()
                && StringUtils.hasText(resolveApiBaseUrl());
    }

    public boolean hasValidApiToken() {
        return StringUtils.hasText(resolveApiToken());
    }

    /**
     * Chủ động kiểm tra giao dịch tiền vào qua SePay API v2 cho đơn Payment đang
     * PENDING
     * (giúp localhost tự động chuyển trạng thái ngay khi nhận tiền thật mà không
     * cần ngrok).
     */
    public boolean checkAndConfirmPendingPayment(Payment payment) {
        if (payment == null
                || payment.getId() == null
                || payment.getStatus() != PaymentStatus.PENDING
                || !StringUtils.hasText(payment.getPaymentCode())
                || paymentWebhookService == null) {
            return false;
        }

        String apiToken = resolveApiToken();
        if (!StringUtils.hasText(apiToken)) {
            return false;
        }

        Long paymentId = payment.getId();
        Object mutex = inFlightPaymentLocks.computeIfAbsent(paymentId, k -> new Object());
        try {
            synchronized (mutex) {
                String baseUrl = resolveApiBaseUrl();
                String paymentCode = payment.getPaymentCode().trim();
                String expectedAccount = paymentWebhookService.resolveExpectedAccountForPayment(payment);
                long requiredAmount = payment.getAmount() != null ? payment.getAmount() : 0L;

                // Lần 1: tìm theo từ khóa paymentCode
                URI searchUri = UriComponentsBuilder.fromUriString(baseUrl + "/transactions")
                        .queryParam("q", paymentCode)
                        .queryParam("transfer_type", "in")
                        .build()
                        .encode()
                        .toUri();

                MatchedSepayTx matched = queryAndMatch(searchUri, apiToken, paymentId, paymentCode, expectedAccount,
                        requiredAmount);

                // Fallback lần 2: quét 20 giao dịch tiền vào gần nhất phòng trường hợp ngân
                // hàng tách/chèn ký tự vào nội dung CK
                if (matched == null) {
                    URI recentUri = UriComponentsBuilder.fromUriString(baseUrl + "/transactions")
                            .queryParam("transfer_type", "in")
                            .queryParam("per_page", 20)
                            .build()
                            .encode()
                            .toUri();
                    matched = queryAndMatch(recentUri, apiToken, paymentId, paymentCode, expectedAccount,
                            requiredAmount);
                }

                if (matched == null) {
                    return false;
                }

                return paymentWebhookService.confirmPaymentFromSepayApi(
                        paymentId,
                        matched.id(),
                        matched.accountNumber(),
                        matched.va(),
                        matched.amountIn(),
                        matched.referenceNumber(),
                        matched.rawJson());
            }
        } catch (Exception ex) {
            log.warn("SePay API v2 check failed for paymentCode={}: {}", payment.getPaymentCode(), ex.getMessage());
            return false;
        } finally {
            inFlightPaymentLocks.remove(paymentId, mutex);
        }
    }

    private MatchedSepayTx queryAndMatch(
            URI uri,
            String apiToken,
            Long paymentId,
            String paymentCode,
            String expectedAccount,
            long requiredAmount) {
        JsonNode root = restClient.get()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiToken)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class);

        if (root == null) {
            return null;
        }
        String status = textOrNull(root, "status");
        if (StringUtils.hasText(status) && !"success".equalsIgnoreCase(status)) {
            return null;
        }

        JsonNode dataNode = root.path("data");
        if (!dataNode.isArray() || dataNode.isEmpty()) {
            // Hỗ trợ thêm trường hợp response trả mảng trong "transactions"
            dataNode = root.path("transactions");
        }
        if (!dataNode.isArray() || dataNode.isEmpty()) {
            return null;
        }

        String normalizedCode = normalizeTransferContent(paymentCode);
        String alnumCode = normalizeAlphanumeric(paymentCode);

        for (JsonNode item : dataNode) {
            String txId = textOrNull(item, "id");
            if (!StringUtils.hasText(txId)) {
                continue;
            }

            String transferType = textOrNull(item, "transfer_type");
            if (!"in".equalsIgnoreCase(transferType)) {
                continue;
            }

            long amountIn = parseAmountVnd(item.get("amount_in"));
            if (amountIn < requiredAmount || requiredAmount <= 0L) {
                continue;
            }

            String accountNumber = textOrNull(item, "account_number");
            String va = textOrNull(item, "va");
            if (StringUtils.hasText(expectedAccount)) {
                String normAcc = normalizeAccount(accountNumber);
                String normVa = normalizeAccount(va);
                if (StringUtils.hasText(normAcc) || StringUtils.hasText(normVa)) {
                    boolean matchAcc = StringUtils.hasText(normAcc) && expectedAccount.equals(normAcc);
                    boolean matchVa = StringUtils.hasText(normVa) && expectedAccount.equals(normVa);
                    if (!matchAcc && !matchVa) {
                        continue;
                    }
                }
            }

            String txContent = textOrNull(item, "transaction_content");
            String txCodeField = textOrNull(item, "code");
            String combinedRaw = (txContent != null ? txContent : "") + " " + (txCodeField != null ? txCodeField : "");
            String normNoSpaceDash = normalizeTransferContent(combinedRaw);
            String normAlnum = normalizeAlphanumeric(combinedRaw);

            boolean contentMatches = (StringUtils.hasText(normalizedCode) && normNoSpaceDash.contains(normalizedCode))
                    || (StringUtils.hasText(alnumCode) && normAlnum.contains(alnumCode));
            if (!contentMatches) {
                continue;
            }

            if (paymentWebhookService.isTransactionIdAlreadyUsedOnOtherPayment(txId, paymentId)) {
                continue;
            }

            String referenceNumber = textOrNull(item, "reference_number");
            return new MatchedSepayTx(txId, accountNumber, va, amountIn, referenceNumber, item.toString());
        }

        return null;
    }

    @Scheduled(fixedDelayString = "${SEPAY_RECONCILIATION_INTERVAL_MS:900000}")
    public void runScheduledReconciliationIfEnabled() {
        if (!isConfiguredAndEnabled()) {
            log.trace("SePay periodic reconciliation skipped (disabled or SEPAY_API_TOKEN not configured)");
            return;
        }
        log.info("SePay reconciliation triggered (lookbackMinutes={})", reconciliationProperties.lookbackMinutes());
    }

    private String resolveApiToken() {
        String candidate = reconciliationProperties != null ? reconciliationProperties.apiToken() : null;
        if (!isRealSecret(candidate) && sepayProperties != null) {
            candidate = sepayProperties.apiToken();
        }
        if (!isRealSecret(candidate)) {
            return null;
        }
        String trimmed = candidate.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            trimmed = trimmed.substring(7).trim();
        }
        return trimmed;
    }

    private String resolveApiBaseUrl() {
        if (reconciliationProperties != null && StringUtils.hasText(reconciliationProperties.apiBaseUrl())) {
            return reconciliationProperties.apiBaseUrl().trim().replaceAll("/+$", "");
        }
        return DEFAULT_API_BASE_URL;
    }

    private static boolean isRealSecret(String value) {
        if (!StringUtils.hasText(value)) {
            return false;
        }
        String lower = value.trim().toLowerCase(Locale.ROOT);
        return !lower.startsWith("your-") && !lower.startsWith("change-me");
    }

    private static String normalizeAccount(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        return raw.trim().replaceAll("[\\s-]+", "");
    }

    private static String normalizeTransferContent(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return raw.replaceAll("[\\s\\-_]+", "").toUpperCase(Locale.ROOT);
    }

    private static String normalizeAlphanumeric(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return raw.replaceAll("[^A-Za-z0-9]+", "").toUpperCase(Locale.ROOT);
    }

    private static String textOrNull(JsonNode parent, String field) {
        if (parent == null) {
            return null;
        }
        JsonNode node = parent.get(field);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        String val = node.asString(null);
        return StringUtils.hasText(val) ? val.trim() : null;
    }

    private static long parseAmountVnd(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return 0L;
        }
        try {
            if (node.isIntegralNumber()) {
                return node.asLong(0L);
            }
            String raw = node.asString(null);
            if (!StringUtils.hasText(raw)) {
                return 0L;
            }
            return new BigDecimal(raw.trim()).longValue();
        } catch (Exception ex) {
            return 0L;
        }
    }

    private record MatchedSepayTx(
            String id,
            String accountNumber,
            String va,
            long amountIn,
            String referenceNumber,
            String rawJson) {
    }
}
