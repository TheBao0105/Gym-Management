package com.gymmanagement.service;

import com.gymmanagement.config.SepayProperties;
import com.gymmanagement.dto.request.SepayWebhookRequest;
import com.gymmanagement.dto.response.WebhookProcessResponse;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.entity.PaymentWebhookLog;
import com.gymmanagement.enums.MembershipStatus;
import com.gymmanagement.enums.PaymentMethod;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.enums.WebhookResult;
import com.gymmanagement.repository.PaymentRepository;
import com.gymmanagement.repository.PaymentWebhookLogRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Xác thực webhook trên nội dung gốc trước khi đọc JSON. Webhook và đối soát qua API
 * dùng chung quy trình kiểm tra giao dịch và kích hoạt gói.
 */
@Service
@Slf4j
public class PaymentWebhookService {

    private static final String PROVIDER_SEPAY = "SEPAY";
    private static final String SEPAY_API_V2 = "SEPAY_API_V2";
    private static final ZoneId DEFAULT_APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String SIGNATURE_PREFIX = "sha256=";
    private static final long TOLERANCE_SECONDS = 300L;
    private static final long MAX_RETRY_SECONDS = 2400L;
    private static final long FUTURE_SKEW_SECONDS = 60L;
    private static final Pattern PAYMENT_CODE_PATTERN = Pattern.compile(
            "(?<![A-Z0-9])GYM(?:(?:[\\s_-]*[A-Z0-9]){12}|[A-Z0-9]{6,24})(?![A-Z0-9])", Pattern.CASE_INSENSITIVE);

    private final SepayProperties sepayProperties;
    private final PaymentRepository paymentRepository;
    private final PaymentWebhookLogRepository webhookLogRepository;
    private final MembershipService membershipService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ActivityService activity;

    public PaymentWebhookService(
            SepayProperties sepayProperties,
            PaymentRepository paymentRepository,
            PaymentWebhookLogRepository webhookLogRepository,
            MembershipService membershipService,
            ObjectMapper objectMapper,
            Clock clock, ActivityService activity
    ) {
        this.activity = activity;
        this.sepayProperties = sepayProperties;
        this.paymentRepository = paymentRepository;
        this.webhookLogRepository = webhookLogRepository;
        this.membershipService = membershipService;
        this.objectMapper = objectMapper;
        this.clock = clock != null ? clock : Clock.system(DEFAULT_APP_ZONE);
    }

    @Transactional
    public WebhookProcessResponse handleSepayWebhook(
            String rawBody,
            String signatureHeader,
            String timestampHeader
    ) {
        String safeRawBody = rawBody != null ? rawBody : "";
        Long parsedTimestamp = parseTimestampSeconds(timestampHeader);

        AuthVerification authResult = verifyAuthentication(safeRawBody, signatureHeader, parsedTimestamp);
        if (!authResult.authenticated()) {
            log.warn("Rejected SePay webhook: reason={}", authResult.reason());
            saveLog(null, safeRawBody, signatureHeader, parsedTimestamp, false, authResult.result(), authResult.reason(), null);
            return new WebhookProcessResponse(false, authResult.result(), authResult.userMessage(), null);
        }

        if (!StringUtils.hasText(safeRawBody)) {
            saveLog(null, "{}", signatureHeader, parsedTimestamp, true, WebhookResult.ERROR, "Empty webhook body", null);
            return new WebhookProcessResponse(false, WebhookResult.ERROR, "Payload webhook trống", null);
        }

        final SepayWebhookRequest payload;
        try {
            payload = objectMapper.readValue(safeRawBody, SepayWebhookRequest.class);
        } catch (Exception ex) {
            log.warn("Invalid SePay webhook JSON payload: {}", ex.getMessage());
            saveLog(null, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.ERROR,
                    "Malformed JSON payload", null);
            return new WebhookProcessResponse(false, WebhookResult.ERROR, "Định dạng JSON webhook không hợp lệ", null);
        }

        if (payload == null || payload.id() == null || payload.id() <= 0) {
            saveLog(null, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.ERROR,
                    "Missing webhook transaction id", null);
            return new WebhookProcessResponse(false, WebhookResult.ERROR, "Payload webhook thiếu mã giao dịch id", null);
        }

        String txId = String.valueOf(payload.id());
        Optional<Payment> existingByTx = paymentRepository.findByProviderTransactionId(txId);
        // Nhật ký có thể đã ghi nhận webhook hợp lệ dù mã giao dịch chưa được gắn với thanh toán.
        if (authResult.delayedRetry() && (existingByTx.isPresent() || webhookLogRepository
                .existsByProviderAndProviderTransactionIdAndAuthenticatedTrue(PROVIDER_SEPAY, txId))) {
            String msg = "Replay rejected: delayed timestamp (> tolerance) for already-processed txId=" + txId;
            log.warn(msg);
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, false, WebhookResult.REPLAY_REJECTED,
                    msg, existingByTx.orElse(null));
            return new WebhookProcessResponse(false, WebhookResult.REPLAY_REJECTED,
                    "Từ chối gói tin phát lại quá hạn cho giao dịch đã xử lý", null);
        }

        // Never feed debits to the membership activation path.
        if (!"in".equalsIgnoreCase(payload.transferType())) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.IGNORED,
                    "Ignored outgoing/other transferType=" + payload.transferType(), null);
            return new WebhookProcessResponse(true, WebhookResult.IGNORED, "Bỏ qua giao dịch không phải tiền vào", null);
        }

        if (existingByTx.isPresent()) {
            Payment p = existingByTx.get();
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.DUPLICATE,
                    "Duplicate webhook transaction id already linked to payment " + p.getPaymentCode(), p);
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Giao dịch đã được xử lý trước đó", p.getPaymentCode());
        }

        String paymentCode = extractPaymentCode(payload.code(), payload.content(), payload.description());
        if (paymentCode == null) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.PAYMENT_NOT_FOUND,
                    "Anomaly: no payment code found in transfer content/code", null);
            return new WebhookProcessResponse(true, WebhookResult.PAYMENT_NOT_FOUND,
                    "Giao dịch bất thường: không tìm thấy mã thanh toán trong nội dung chuyển khoản", null);
        }

        if (!sepayProperties.bank().equalsIgnoreCase(payload.gateway())) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.ACCOUNT_MISMATCH,
                    "Unexpected bank", null);
            return new WebhookProcessResponse(true, WebhookResult.ACCOUNT_MISMATCH, "Ngân hàng không khớp", paymentCode);
        }
        IncomingTransfer transfer = new IncomingTransfer(txId, paymentCode, payload.accountNumber(),
                payload.subAccount(), payload.transferAmount(), payload.referenceCode(), bankTime(payload.transactionDate()), safeRawBody);
        return processTransfer(transfer, signatureHeader, parsedTimestamp, authResult.delayedRetry(), false);
    }

    record IncomingTransfer(String txId, String paymentCode, String accountNumber, String subAccount,
                            BigDecimal transferAmount, String referenceCode, LocalDateTime transactionTime,
                            String rawBody) {}

    @Transactional
    public WebhookResult processSepayApiTransfer(IncomingTransfer transfer) {
        if (!sepayProperties.enabled() || transfer == null || !StringUtils.hasText(transfer.txId()) || !StringUtils.hasText(transfer.paymentCode())) {
            return WebhookResult.IGNORED;
        }
        WebhookResult result = processTransfer(transfer, SEPAY_API_V2, clock.instant().getEpochSecond(), false, true).result();
        // Reconciliation can run from a scheduled job or GET, outside the write interceptor.
        if (activity != null && (result == WebhookResult.PROCESSED || result == WebhookResult.REVIEW_REQUIRED
                || result == WebhookResult.AMOUNT_MISMATCH)) {
            activity.changed();
        }
        return result;
    }

    private WebhookProcessResponse processTransfer(IncomingTransfer payload, String signatureHeader,
                                                   Long parsedTimestamp, boolean delayedRetry, boolean fromApi) {
        String txId = payload.txId();
        String paymentCode = payload.paymentCode();
        String safeRawBody = payload.rawBody();
        // Cả hai nguồn đều khóa Membership trước Payment và xác nhận trong cùng giao dịch.
        Optional<Long> targetMembershipId = paymentRepository.findMembershipIdByPaymentCode(paymentCode);
        if (targetMembershipId.isEmpty()) {
            if (fromApi) {
                return new WebhookProcessResponse(false, WebhookResult.PAYMENT_NOT_FOUND, "Không tìm thấy đơn", paymentCode);
            }
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.PAYMENT_NOT_FOUND,
                    "Anomaly: payment code not found in database: " + paymentCode, null);
            return new WebhookProcessResponse(true, WebhookResult.PAYMENT_NOT_FOUND,
                    "Giao dịch bất thường: không tồn tại đơn thanh toán " + paymentCode, paymentCode);
        }

        Membership lockedMembership = membershipService.lockMembership(targetMembershipId.get()).orElse(null);
        Optional<Payment> lockedOpt = paymentRepository.findByPaymentCodeForUpdate(paymentCode);
        if (lockedOpt.isEmpty()) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.PAYMENT_NOT_FOUND,
                    "Anomaly: payment code not found in database: " + paymentCode, null);
            return new WebhookProcessResponse(true, WebhookResult.PAYMENT_NOT_FOUND,
                    "Giao dịch bất thường: không tồn tại đơn thanh toán " + paymentCode, paymentCode);
        }

        Payment lockedPayment = lockedOpt.get();
        if (lockedMembership == null || !lockedMembership.getId().equals(lockedPayment.getMembership().getId())) {
            throw new IllegalStateException("Không thể khóa gói đăng ký của giao dịch");
        }
        if (lockedPayment.getMethod() != PaymentMethod.MB_BANK) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.IGNORED,
                    "Payment method is not MB Bank", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.IGNORED, "Không phải QR MB Bank", paymentCode);
        }
        boolean sameReference = StringUtils.hasText(payload.referenceCode())
                && payload.referenceCode().trim().equalsIgnoreCase(lockedPayment.getBankReferenceCode());
        if (fromApi && (txId.equals(lockedPayment.getProviderTransactionId()) || sameReference)) {
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Giao dịch đã ghi nhận", paymentCode);
        }

        // Chấp nhận sai lệch đồng hồ tối đa một phút so với thời điểm tạo giao dịch.
        if (delayedRetry && parsedTimestamp != null && lockedPayment.getCreatedAt() != null) {
            long orderCreatedEpoch = lockedPayment.getCreatedAt()
                    .atZone(clock.getZone())
                    .toEpochSecond();
            if (parsedTimestamp < orderCreatedEpoch - 60L) {
                String msg = "Replay rejected: webhook timestamp predates payment creation for " + paymentCode;
                saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, false, WebhookResult.REPLAY_REJECTED,
                        msg, lockedPayment);
                return new WebhookProcessResponse(false, WebhookResult.REPLAY_REJECTED,
                        "Mốc thời gian webhook không hợp lệ so với thời điểm tạo đơn", paymentCode);
            }
        }

        // Một giao dịch khác có thể đã ghi nhận mã này trong lúc luồng hiện tại chờ khóa.
        if (txId.equals(lockedPayment.getProviderTransactionId())) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.DUPLICATE,
                    "Concurrent duplicate transaction already processed", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Giao dịch đã được xử lý trước đó", paymentCode);
        }
        Optional<Payment> concurrentTxOwner = paymentRepository.findByProviderTransactionId(txId);
        if (concurrentTxOwner.isPresent()) {
            Payment owner = concurrentTxOwner.get();
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.DUPLICATE,
                    "Transaction id already used on payment " + owner.getPaymentCode(), owner);
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Giao dịch ngân hàng đã được ghi nhận trước đó", owner.getPaymentCode());
        }

        String expectedAccountNo = sepayProperties.account();
        String orderRecipient = normalizeAccountForCompare(lockedPayment.getBankAccountNo());
        String incomingAccountNo = normalizeAccountForCompare(payload.accountNumber());
        String incomingVa = StringUtils.hasText(payload.subAccount()) ? payload.subAccount().strip() : "";
        if (!expectedAccountNo.equals(incomingAccountNo) || !sepayProperties.va().equals(incomingVa)
                || (orderRecipient != null && !sepayProperties.recipient().equals(orderRecipient))) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.ACCOUNT_MISMATCH,
                    "Account mismatch: expected " + maskAccount(expectedAccountNo) + ", got " + maskAccount(payload.accountNumber()),
                    lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.ACCOUNT_MISMATCH, "Số tài khoản nhận tiền không khớp", paymentCode);
        }

        // SePay API v2 và webhook có thể dùng các ID khác nhau cho cùng một giao dịch ngân hàng.
        if (StringUtils.hasText(payload.referenceCode())
                && paymentRepository.existsByBankAccountNoAndBankReferenceCodeAndIdNot(
                        lockedPayment.getBankAccountNo(), payload.referenceCode().trim(), lockedPayment.getId())) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.DUPLICATE,
                    "Bank reference already recorded on another payment", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Mã tham chiếu đã được ghi nhận", paymentCode);
        }

        if (lockedPayment.getStatus() == PaymentStatus.SUCCESS
                || lockedPayment.getStatus() == PaymentStatus.REFUND_PENDING
                || lockedPayment.getStatus() == PaymentStatus.REFUNDED) {
            if (!sameReference && !webhookLogRepository.existsByPaymentIdAndProviderTransactionIdAndAuthenticatedTrueAndResult(
                    lockedPayment.getId(), txId, WebhookResult.REVIEW_REQUIRED)) {
                saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                        "Additional transfer on settled order · " + payload.transferAmount(), lockedPayment);
                if (activity != null) activity.notifyAdmins("Đối soát khoản chuyển thêm cho " + paymentCode
                        + " · " + payload.transferAmount() + " VND · " + txId);
                return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED, "Cần đối soát khoản chuyển thêm", paymentCode);
            }
            if (!fromApi) saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.DUPLICATE,
                    "Transfer already recorded", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Giao dịch đã ghi nhận", paymentCode);
        }

        Long transferVnd = exactVnd(payload.transferAmount());
        LocalDateTime now = LocalDateTime.now(clock);

        LocalDateTime effectivePaidTime = payload.transactionTime();
        if (lockedPayment.getExpiresAt() == null || lockedPayment.getCreatedAt() == null
                || effectivePaidTime == null || effectivePaidTime.isAfter(now)
                || beforeRequest(effectivePaidTime, lockedPayment.getCreatedAt(), payload.referenceCode())) {
            if (!webhookLogRepository.existsByPaymentIdAndProviderTransactionIdAndAuthenticatedTrueAndResult(
                    lockedPayment.getId(), txId, WebhookResult.REVIEW_REQUIRED)) {
                saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                        "Invalid or missing bank transaction time or payment window", lockedPayment);
            }
            return new WebhookProcessResponse(false, WebhookResult.IGNORED, "Cần kiểm tra thời gian giao dịch", paymentCode);
        }

        if (lockedPayment.getStatus() != PaymentStatus.PENDING && lockedPayment.getStatus() != PaymentStatus.EXPIRED) {
            if (lockedPayment.getStatus() == PaymentStatus.FAILED) {
                MembershipStatus msStatus = lockedMembership.getStatus();
                String failReason = msStatus != null && msStatus != MembershipStatus.PENDING
                        ? "Nhận được tiền chuyển khoản sau khi gói đăng ký (Membership) đã ở trạng thái " + msStatus + " – cần kiểm tra/đối soát"
                        : "Nhận được tiền chuyển khoản cho giao dịch đã hủy/thất bại – cần kiểm tra/đối soát";
                markPaymentReviewRequired(lockedPayment, payload, transferVnd, failReason);
                saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                        "Transfer received for FAILED/cancelled payment; marked REVIEW_REQUIRED", lockedPayment);
                return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                        "Nhận được tiền cho giao dịch đã hủy (đã chuyển sang cần kiểm tra)", paymentCode);
            }

            if (lockedPayment.getStatus() == PaymentStatus.REVIEW_REQUIRED) {
                if (!StringUtils.hasText(lockedPayment.getProviderTransactionId())) {
                    markPaymentReviewRequired(lockedPayment, payload, transferVnd,
                            lockedPayment.getFailureReason() != null
                                    ? lockedPayment.getFailureReason()
                                    : "Giao dịch cần kiểm tra/đối soát thủ công");
                }
                saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                        "Additional transfer received on payment already in REVIEW_REQUIRED", lockedPayment);
                return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                        "Giao dịch đang ở trạng thái cần kiểm tra/đối soát", paymentCode);
            }

            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                    "Transfer received for payment in state " + lockedPayment.getStatus() + "; manual review needed", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                    "Nhận được tiền cho giao dịch ở trạng thái " + lockedPayment.getStatus() + " (cần kiểm tra)", paymentCode);
        }

        if (effectivePaidTime.isAfter(lockedPayment.getExpiresAt())) {
            markPaymentReviewRequired(lockedPayment, payload, transferVnd,
                    "Nhận được tiền chuyển khoản sau khi giao dịch QR đã hết hạn – cần kiểm tra/đối soát");

            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                    "Payment expired before transfer occurred; marked REVIEW_REQUIRED", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                    "Giao dịch đến sau khi đã hết hạn thanh toán (chuyển sang cần kiểm tra)", paymentCode);
        }

        if (lockedMembership.getStatus() != MembershipStatus.PENDING || lockedMembership.awaitingConfirmation()
                || lockedMembership.orderExpiredAt(effectivePaidTime)) {
            MembershipStatus msStatus = lockedMembership.getStatus();
            markPaymentReviewRequired(lockedPayment, payload, transferVnd,
                    "Nhận được tiền chuyển khoản nhưng gói đăng ký (Membership) không ở trạng thái chờ thanh toán ("
                            + msStatus + ") – cần kiểm tra/đối soát");
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                    "Transfer received while membership in state " + msStatus + "; marked REVIEW_REQUIRED", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                    "Gói đăng ký (Membership) không ở trạng thái chờ thanh toán (" + msStatus + ") – đã chuyển sang cần kiểm tra",
                    paymentCode);
        }

        if (!lockedPayment.getMember().getId().equals(lockedMembership.getMember().getId())
                || !lockedPayment.getGymPackage().getId().equals(lockedMembership.getGymPackage().getId())
                || lockedPayment.getAmount() == null || lockedPayment.getAmount() != lockedMembership.paymentAmountVnd()) {
            markPaymentReviewRequired(lockedPayment, payload, transferVnd,
                    "Hội viên, gói tập hoặc giá đăng ký không khớp giao dịch. Cần đối soát.");
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                    "Payment and membership details differ", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                    lockedPayment.getFailureReason(), paymentCode);
        }

        if (!lockedMembership.getMember().canUseGym()) {
            markPaymentReviewRequired(lockedPayment, payload, transferVnd,
                    "Đã nhận tiền khi hồ sơ hoặc tài khoản hội viên không hoạt động. Cần đối soát.");
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                    "Member unavailable at settlement", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                    lockedPayment.getFailureReason(), paymentCode);
        }

        if (transferVnd == null || transferVnd <= 0 || !transferVnd.equals(lockedPayment.getAmount())) {
            markPaymentReviewRequired(lockedPayment, payload, transferVnd,
                    "Sai số tiền chuyển khoản: nhận " + payload.transferAmount()
                            + " VND, yêu cầu " + lockedPayment.getAmount() + " VND");

            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.AMOUNT_MISMATCH,
                    lockedPayment.getFailureReason(), lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.AMOUNT_MISMATCH,
                    "Số tiền chuyển khoản không khớp (đã chuyển sang cần kiểm tra)", paymentCode);
        }

        String conflict = membershipService.activationConflict(lockedMembership);
        if (conflict != null) {
            markPaymentReviewRequired(lockedPayment, payload, transferVnd, conflict);
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                    conflict, lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED, conflict, paymentCode);
        }

        // An earlier, on-time transfer can be discovered after a replacement QR was issued.
        if (lockedPayment.getStatus() == PaymentStatus.EXPIRED) {
            if (paymentRepository.existsByMembershipIdAndStatusIn(lockedMembership.getId(),
                    java.util.List.of(PaymentStatus.SUCCESS, PaymentStatus.REFUND_PENDING, PaymentStatus.REVIEW_REQUIRED))) {
                markPaymentReviewRequired(lockedPayment, payload, transferVnd,
                        "Gói đã có giao dịch khác cần đối soát.");
                saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                        "Another receipt exists for membership", lockedPayment);
                return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                        lockedPayment.getFailureReason(), paymentCode);
            }
            for (Payment replacement : paymentRepository.findByMembershipIdAndStatusForUpdate(
                    lockedMembership.getId(), PaymentStatus.PENDING)) {
                replacement.setStatus(PaymentStatus.EXPIRED);
                replacement.setFailureReason("Gói đã được thanh toán bằng mã QR trước đó.");
            }
            paymentRepository.flush();
        }
        lockedPayment.setStatus(PaymentStatus.SUCCESS);
        lockedPayment.setPaidAt(effectivePaidTime);
        lockedPayment.setProvider(PROVIDER_SEPAY);
        lockedPayment.setProviderTransactionId(txId);
        lockedPayment.setBankReferenceCode(payload.referenceCode());
        lockedPayment.setReceivedAmount(transferVnd);
        lockedPayment.setFailureReason(null);
        paymentRepository.save(lockedPayment);

        membershipService.activateMembership(lockedMembership.getId());

        String channel = fromApi ? "SePay API v2" : (delayedRetry ? "delayed SePay retry" : "MB Bank SePay webhook");
        String auditNote = "Payment confirmed via " + channel + " and membership activated";
        saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.PROCESSED,
                auditNote, lockedPayment);
        log.info("Processed SePay transfer txId={} for paymentCode={} (delayedRetry={})",
                txId, paymentCode, delayedRetry);

        return new WebhookProcessResponse(true, WebhookResult.PROCESSED,
                "Thanh toán thành công và đã kích hoạt gói tập", paymentCode);
    }

    private static LocalDateTime bankTime(String text) {
        if (!StringUtils.hasText(text)) return null;
        try {
            return LocalDateTime.parse(text.trim(), SepayReconciliationService.BANK_TIME);
        } catch (DateTimeParseException invalidTime) {
            return null;
        }
    }

    // MB can report a whole minute (HH:mm:00). Only allow that same minute with a bank reference.
    private static boolean beforeRequest(LocalDateTime transfer, LocalDateTime requested, String reference) {
        if (!transfer.isBefore(requested.withNano(0))) return false;
        return !StringUtils.hasText(reference) || !transfer.equals(requested.withSecond(0).withNano(0));
    }

    private static Long exactVnd(BigDecimal amount) {
        try {
            return amount == null ? null : amount.longValueExact();
        } catch (ArithmeticException invalidAmount) {
            return null;
        }
    }

    /**
     * Tiện ích tính chữ ký chuẩn SePay HMAC-SHA256: "sha256=" + hex(HMAC_SHA256(timestamp + "." + rawBody, secret)).
     */
    public static String computeSepaySignature(String secret, long timestampSeconds, String rawBody) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            SecretKeySpec keySpec = new SecretKeySpec(secret.trim().getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
            mac.init(keySpec);
            String signedPayload = timestampSeconds + "." + (rawBody != null ? rawBody : "");
            byte[] digest = mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8));
            return SIGNATURE_PREFIX + HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Không thể khởi tạo thuật toán HMAC-SHA256", ex);
        }
    }

    private AuthVerification verifyAuthentication(String rawBody, String signature, Long timestamp) {
        if (!sepayProperties.enabled() || timestamp == null || !StringUtils.hasText(signature)) {
            return new AuthVerification(false, false, WebhookResult.UNAUTHORIZED,
                    "SePay disabled or missing signature or timestamp", "Thiếu thông tin xác thực webhook");
        }
        String expected = computeSepaySignature(sepayProperties.webhookSecret(), timestamp, rawBody);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signature.strip().getBytes(StandardCharsets.UTF_8))) {
            return new AuthVerification(false, false, WebhookResult.UNAUTHORIZED,
                    "HMAC-SHA256 signature mismatch", "Chữ ký xác thực webhook không hợp lệ");
        }

        long ageSeconds = clock.instant().getEpochSecond() - timestamp;
        if (ageSeconds < -FUTURE_SKEW_SECONDS || ageSeconds > MAX_RETRY_SECONDS) {
            return new AuthVerification(false, false, WebhookResult.REPLAY_REJECTED,
                    "Webhook timestamp outside retry window: age=" + ageSeconds + "s",
                    "Mốc thời gian webhook nằm ngoài khoảng cho phép");
        }
        return new AuthVerification(true, ageSeconds > TOLERANCE_SECONDS, WebhookResult.PROCESSED, null, null);
    }

    private static String normalizeAccountForCompare(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        return raw.trim().replaceAll("[\\s-]+", "");
    }

    private static String maskAccount(String accountNo) {
        if (!StringUtils.hasText(accountNo)) {
            return "EMPTY";
        }
        String trimmed = accountNo.trim();
        if (trimmed.length() <= 4) {
            return "****";
        }
        return "***" + trimmed.substring(trimmed.length() - 4);
    }

    private Long parseTimestampSeconds(String timestampHeader) {
        return timestampHeader != null && timestampHeader.matches("[0-9]{10}") ? Long.valueOf(timestampHeader) : null;
    }

    static String extractPaymentCode(String... fields) {
        String code = null;
        for (String field : fields) {
            if (!StringUtils.hasText(field)) {
                continue;
            }
            Matcher matcher = PAYMENT_CODE_PATTERN.matcher(field);
            while (matcher.find()) {
                String candidate = matcher.group().replaceAll("[\\s_-]", "").toUpperCase(Locale.ROOT);
                if (code != null && !code.equals(candidate)) {
                    return null;
                }
                code = candidate;
            }
        }
        return code;
    }

    private void markPaymentReviewRequired(Payment lockedPayment, IncomingTransfer transfer,
                                           Long receivedAmount, String failureReason) {
        lockedPayment.setStatus(PaymentStatus.REVIEW_REQUIRED);
        lockedPayment.setProvider(PROVIDER_SEPAY);
        lockedPayment.setProviderTransactionId(transfer.txId());
        lockedPayment.setBankReferenceCode(transfer.referenceCode());
        lockedPayment.setReceivedAmount(receivedAmount);
        lockedPayment.setFailureReason(failureReason);
        paymentRepository.save(lockedPayment);
    }

    private void saveLog(
            String txId,
            String rawPayload,
            String signature,
            Long webhookTimestamp,
            boolean authenticated,
            WebhookResult result,
            String message,
            Payment payment
    ) {
        PaymentWebhookLog logEntry = new PaymentWebhookLog();
        logEntry.setProvider(PROVIDER_SEPAY);
        logEntry.setProviderTransactionId(txId);
        logEntry.setPayload(StringUtils.hasText(rawPayload) ? rawPayload : "{}");
        logEntry.setSignature(signature != null && signature.length() > 200 ? signature.substring(0, 200) : signature);
        logEntry.setWebhookTimestamp(webhookTimestamp);
        logEntry.setAuthenticated(authenticated);
        logEntry.setResult(result);
        logEntry.setMessage(message);
        logEntry.setPayment(payment);
        webhookLogRepository.save(logEntry);
    }

    private record AuthVerification(
            boolean authenticated,
            boolean delayedRetry,
            WebhookResult result,
            String reason,
            String userMessage
    ) {
    }
}
