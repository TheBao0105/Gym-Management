package com.gymmanagement.service;

import com.gymmanagement.config.SepayReconciliationProperties;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.enums.WebhookResult;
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
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class SepayReconciliationService {

    static final DateTimeFormatter BANK_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    private LocalDateTime lastSuccessfulScan;

    private final SepayReconciliationProperties reconciliationProperties;
    private final PaymentWebhookService paymentWebhookService;
    private final RestClient restClient;
    private final ConcurrentHashMap<Long, Object> inFlightPaymentLocks = new ConcurrentHashMap<>();

    @Autowired
    public SepayReconciliationService(
            SepayReconciliationProperties reconciliationProperties,
            PaymentWebhookService paymentWebhookService) {
        this(reconciliationProperties, paymentWebhookService, buildDefaultRestClient());
    }

    public SepayReconciliationService(
            SepayReconciliationProperties reconciliationProperties,
            PaymentWebhookService paymentWebhookService,
            RestClient restClient) {
        this.reconciliationProperties = reconciliationProperties;
        this.paymentWebhookService = paymentWebhookService;
        this.restClient = restClient != null ? restClient : buildDefaultRestClient();
    }

    public SepayReconciliationService(SepayReconciliationProperties reconciliationProperties) {
        this(reconciliationProperties, null, buildDefaultRestClient());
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
        return reconciliationProperties.enabled();
    }

    public boolean checkAndConfirmPendingPayment(Payment payment) {
        return payment != null && payment.getStatus() == PaymentStatus.PENDING && checkReceipt(payment);
    }

    public boolean checkReceipt(Payment payment) {
        if (payment == null
                || payment.getId() == null
                || (payment.getStatus() != PaymentStatus.PENDING && payment.getStatus() != PaymentStatus.EXPIRED
                    && payment.getStatus() != PaymentStatus.FAILED)
                || !StringUtils.hasText(payment.getPaymentCode())
                || paymentWebhookService == null || !isConfiguredAndEnabled()) {
            return false;
        }
        Long paymentId = payment.getId();
        Object mutex = inFlightPaymentLocks.computeIfAbsent(paymentId, k -> new Object());
        try {
            synchronized (mutex) {
                String paymentCode = payment.getPaymentCode().trim();
                JsonNode matches = fetchPage(incomingTransactions().queryParam("q", paymentCode));
                if (processPage(matches, paymentCode)) {
                    return true;
                }
                // Ngân hàng có thể chèn dấu cách vào mã chuyển khoản.
                return processPage(fetchPage(incomingTransactions().queryParam("per_page", 20)), paymentCode);
            }
        } catch (Exception ex) {
            log.warn("SePay API v2 check failed for paymentCode={}: {}", payment.getPaymentCode(), ex.getMessage());
            return false;
        } finally {
            inFlightPaymentLocks.remove(paymentId, mutex);
        }
    }

    private UriComponentsBuilder incomingTransactions() {
        return UriComponentsBuilder.fromUriString(reconciliationProperties.apiBaseUrl() + "/transactions")
                .queryParam("transfer_type", "in");
    }

    private JsonNode fetchPage(UriComponentsBuilder request) {
        JsonNode root = restClient.get()
                .uri(request.build().encode().toUri())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + reconciliationProperties.apiToken())
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class);

        if (root == null || !"success".equalsIgnoreCase(textOrNull(root, "status"))) {
            throw new IllegalStateException("SePay không trả về danh sách giao dịch hợp lệ");
        }
        return root;
    }

    private JsonNode transactions(JsonNode page) {
        JsonNode items = page.path("data").isArray() ? page.path("data") : page.path("transactions");
        if (!items.isArray()) {
            throw new IllegalStateException("Thiếu danh sách giao dịch SePay");
        }
        return items;
    }

    private boolean processPage(JsonNode page, String expectedCode) {
        for (JsonNode item : transactions(page)) {
            String txId = textOrNull(item, "id");
            if (txId == null || !"in".equalsIgnoreCase(textOrNull(item, "transfer_type"))) {
                continue;
            }
            String code = PaymentWebhookService.extractPaymentCode(
                    textOrNull(item, "code"), textOrNull(item, "transaction_content"));
            if (code == null || (expectedCode != null && !expectedCode.equalsIgnoreCase(code))) {
                continue;
            }
            try {
                var transfer = new PaymentWebhookService.IncomingTransfer(txId, code,
                        textOrNull(item, "account_number"), textOrNull(item, "va"),
                        new BigDecimal(item.path("amount_in").asString("")),
                        textOrNull(item, "reference_number"),
                        LocalDateTime.parse(item.path("transaction_date").asString(""), BANK_TIME), item.toString());
                WebhookResult result = paymentWebhookService.processSepayApiTransfer(transfer);
                // Báo cho luồng xem chi tiết tải lại trạng thái từ DB, kể cả khi cần đối soát.
                if (expectedCode != null && (result == WebhookResult.PROCESSED || result == WebhookResult.DUPLICATE
                        || result == WebhookResult.REVIEW_REQUIRED || result == WebhookResult.AMOUNT_MISMATCH)) {
                    return true;
                }
            } catch (NumberFormatException | DateTimeParseException ex) {
                log.warn("Invalid SePay amount or transaction date for txId={}", txId);
            } catch (RuntimeException ex) {
                log.error("Could not reconcile SePay txId={}", txId, ex);
            }
        }
        return false;
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 15000)
    public void runScheduledReconciliationIfEnabled() {
        if (!isConfiguredAndEnabled()) {
            return;
        }
        LocalDateTime end = LocalDateTime.now(PaymentService.DEFAULT_APP_ZONE);
        LocalDateTime start = end.minusMinutes(Math.max(1, reconciliationProperties.lookbackMinutes()));
        if (lastSuccessfulScan != null && lastSuccessfulScan.isBefore(start)) {
            start = lastSuccessfulScan.minusMinutes(1);
        }
        try {
            int lastPage = 1;
            for (int page = 1; page <= lastPage; page++) {
                var request = incomingTransactions()
                        .queryParam("transaction_date_from", BANK_TIME.format(start))
                        .queryParam("transaction_date_to", BANK_TIME.format(end))
                        .queryParam("transaction_date_sort", "asc")
                        .queryParam("per_page", 100).queryParam("page", page);
                if (StringUtils.hasText(reconciliationProperties.bankAccountId())) {
                    request.queryParam("bank_account_id", reconciliationProperties.bankAccountId());
                }
                JsonNode response = fetchPage(request);
                if (page == 1) {
                    lastPage = response.path("meta").path("pagination").path("last_page").asInt(1);
                }
                processPage(response, null);
            }
            lastSuccessfulScan = end;
        } catch (RuntimeException ex) {
            log.error("SePay scheduled reconciliation failed for {} to {}", start, end, ex);
        }
    }

    private static String textOrNull(JsonNode parent, String field) {
        if (parent == null) {
            return null;
        }
        JsonNode node = parent.get(field);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        return TextNormalizer.trimOrNull(node.asString(null));
    }
}
