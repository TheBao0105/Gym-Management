package com.gymmanagement.service;

import com.gymmanagement.config.MbBankProperties;
import com.gymmanagement.config.SepayProperties;
import com.gymmanagement.config.VietQrProperties;
import com.gymmanagement.dto.request.SepayWebhookRequest;
import com.gymmanagement.dto.response.WebhookProcessResponse;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.entity.PaymentWebhookLog;
import com.gymmanagement.enums.MembershipStatus;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.enums.WebhookResult;
import com.gymmanagement.repository.PaymentRepository;
import com.gymmanagement.repository.PaymentWebhookLogRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Xử lý Webhook thông báo giao dịch MB Bank từ SePay.
 * - Bước 1: Kiểm tra chữ ký HMAC-SHA256 trên rawBody gốc: sha256=HMAC_SHA256("{timestamp}.{rawBody}", secret)
 * - Bước 2: Chống Replay Attack kết hợp hỗ trợ SePay Auto-Retry (Fibonacci 8 lần ~33 phút giữ nguyên timestamp gốc):
 *     + Tương lai > 60s hoặc quá khứ > maxRetryWindowSeconds (40 phút): từ chối ngay (REPLAY_REJECTED).
 *     + Cửa sổ tức thời (<= 5 phút): chấp nhận, chống trùng bằng txId + khóa bi quan.
 *     + Cửa sổ retry (5 phút < tuổi <= 40 phút): CHỈ chấp nhận nếu HMAC hợp lệ VÀ txId chưa từng được ghi nhận
 *       trước đó (nếu txId đã xử lý mà bị phát lại sau 5 phút -> từ chối REPLAY_REJECTED) VÀ timestamp không cũ hơn
 *       thời điểm tạo đơn Payment.
 * - Bước 3: Lưu trạng thái chi tiết vào payment_webhook_logs & trả {"success": true} để SePay dừng retry.
 */
@Service
@Slf4j
public class PaymentWebhookService {

    private static final String PROVIDER_SEPAY = "SEPAY";
    private static final ZoneId DEFAULT_APP_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String SIGNATURE_PREFIX = "sha256=";
    private static final long DEFAULT_TOLERANCE_SECONDS = 300L;
    private static final long DEFAULT_MAX_RETRY_SECONDS = 2400L;
    private static final long DEFAULT_FUTURE_SKEW_SECONDS = 60L;
    private static final Pattern PAYMENT_CODE_PATTERN = Pattern.compile("(?<![A-Z0-9])(GYM[A-Z0-9]{6,24})(?![A-Z0-9])", Pattern.CASE_INSENSITIVE);

    private final SepayProperties sepayProperties;
    private final MbBankProperties mbBankProperties;
    private final VietQrProperties vietQrProperties;
    private final PaymentRepository paymentRepository;
    private final PaymentWebhookLogRepository webhookLogRepository;
    private final MembershipService membershipService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public PaymentWebhookService(
            SepayProperties sepayProperties,
            MbBankProperties mbBankProperties,
            VietQrProperties vietQrProperties,
            PaymentRepository paymentRepository,
            PaymentWebhookLogRepository webhookLogRepository,
            MembershipService membershipService,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.sepayProperties = sepayProperties;
        this.mbBankProperties = mbBankProperties;
        this.vietQrProperties = vietQrProperties;
        this.paymentRepository = paymentRepository;
        this.webhookLogRepository = webhookLogRepository;
        this.membershipService = membershipService;
        this.objectMapper = objectMapper;
        this.clock = clock != null ? clock : Clock.system(DEFAULT_APP_ZONE);
    }

    public PaymentWebhookService(
            SepayProperties sepayProperties,
            MbBankProperties mbBankProperties,
            VietQrProperties vietQrProperties,
            PaymentRepository paymentRepository,
            PaymentWebhookLogRepository webhookLogRepository,
            MembershipService membershipService,
            ObjectMapper objectMapper
    ) {
        this(sepayProperties, mbBankProperties, vietQrProperties, paymentRepository, webhookLogRepository,
                membershipService, objectMapper, Clock.system(DEFAULT_APP_ZONE));
    }

    public PaymentWebhookService(
            SepayProperties sepayProperties,
            VietQrProperties vietQrProperties,
            PaymentRepository paymentRepository,
            PaymentWebhookLogRepository webhookLogRepository,
            MembershipService membershipService,
            ObjectMapper objectMapper
    ) {
        this(sepayProperties, null, vietQrProperties, paymentRepository, webhookLogRepository, membershipService, objectMapper);
    }

    @Transactional
    public WebhookProcessResponse handleSepayWebhook(
            String rawBody,
            String signatureHeader,
            String timestampHeader,
            String authorizationHeader
    ) {
        String safeRawBody = rawBody != null ? rawBody : "";
        Long parsedTimestamp = parseTimestampSeconds(timestampHeader);

        // 1. Xác thực chữ ký HMAC-SHA256 & khung thời gian trên rawBody nguyên bản
        AuthVerification authResult = verifyAuthentication(safeRawBody, signatureHeader, timestampHeader, parsedTimestamp, authorizationHeader);
        if (!authResult.authenticated()) {
            log.warn("Rejected SePay webhook: reason={}", authResult.reason());
            saveLog(null, safeRawBody, signatureHeader, parsedTimestamp, false, authResult.result(), authResult.reason(), null);
            return new WebhookProcessResponse(false, authResult.result(), authResult.userMessage(), null);
        }

        // 2. Parse JSON sau khi chữ ký trên rawBody đã được xác minh hợp lệ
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

        String txId = payload != null && payload.id() != null ? String.valueOf(payload.id()) : null;
        if (payload == null || !StringUtils.hasText(txId)) {
            saveLog(null, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.ERROR,
                    "Missing webhook transaction id", null);
            return new WebhookProcessResponse(false, WebhookResult.ERROR, "Payload webhook thiếu mã giao dịch id", null);
        }

        // 3. Kiểm tra chống Replay nghiêm ngặt khi request rơi vào cửa sổ Retry muộn (> 5 phút):
        // Nếu txId đã từng được xác thực và ghi nhận trước đó, mọi gói tin phát lại với timestamp cũ > 5 phút đều bị chặn!
        boolean alreadySeenInAuditLog = webhookLogRepository
                .existsByProviderAndProviderTransactionIdAndAuthenticatedTrue(PROVIDER_SEPAY, txId);
        Optional<Payment> existingByTx = findExistingByTransactionId(txId);

        if (authResult.delayedRetry() && (existingByTx.isPresent() || alreadySeenInAuditLog)) {
            String msg = "Replay rejected: delayed timestamp (> tolerance) for already-processed txId=" + txId;
            log.warn(msg);
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, false, WebhookResult.REPLAY_REJECTED,
                    msg, existingByTx.orElse(null));
            return new WebhookProcessResponse(false, WebhookResult.REPLAY_REJECTED,
                    "Từ chối gói tin phát lại quá hạn cho giao dịch đã xử lý", null);
        }

        // 4. Chỉ xử lý giao dịch tiền vào (transferType = "in")
        if (!"in".equalsIgnoreCase(payload.transferType())) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.IGNORED,
                    "Ignored outgoing/other transferType=" + payload.transferType(), null);
            return new WebhookProcessResponse(true, WebhookResult.IGNORED, "Bỏ qua giao dịch không phải tiền vào", null);
        }

        // 5. Kiểm tra trùng lặp sớm trong cửa sổ tức thời (<= 5 phút)
        if (existingByTx.isPresent()) {
            Payment p = existingByTx.get();
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.DUPLICATE,
                    "Duplicate webhook transaction id already linked to payment " + p.getPaymentCode(), p);
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Giao dịch đã được xử lý trước đó", p.getPaymentCode());
        }

        // 6. Bóc tách mã thanh toán từ code/content/description
        String paymentCode = extractPaymentCode(payload);
        if (paymentCode == null) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.PAYMENT_NOT_FOUND,
                    "Anomaly: no payment code found in transfer content/code", null);
            return new WebhookProcessResponse(true, WebhookResult.PAYMENT_NOT_FOUND,
                    "Giao dịch bất thường: không tìm thấy mã thanh toán trong nội dung chuyển khoản", null);
        }

        // 7. Chuẩn hóa thứ tự khóa chống Deadlock: khóa Membership trước, khóa Payment sau
        Optional<Long> targetMembershipId = paymentRepository.findMembershipIdByPaymentCode(paymentCode);
        if (targetMembershipId.isEmpty() && paymentCode.length() > 15 && paymentCode.startsWith("GYM")) {
            String trimmed15Code = paymentCode.substring(0, 15);
            Optional<Long> fallbackMembershipId = paymentRepository.findMembershipIdByPaymentCode(trimmed15Code);
            if (fallbackMembershipId.isPresent()) {
                paymentCode = trimmed15Code;
                targetMembershipId = fallbackMembershipId;
            }
        }
        if (targetMembershipId.isEmpty()) {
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
        if (lockedMembership == null) {
            lockedMembership = lockedPayment.getMembership();
        }

        // Nếu là retry muộn (> 5 phút), kiểm tra thêm: timestamp gốc của SePay không thể cũ hơn thời điểm tạo đơn Payment!
        if (authResult.delayedRetry() && parsedTimestamp != null && lockedPayment.getCreatedAt() != null) {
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

        // Kiểm tra lại txId sau khi giành được khóa bi quan (trường hợp luồng song song vừa commit trước đó)
        if (txId.equals(lockedPayment.getProviderTransactionId())) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.DUPLICATE,
                    "Concurrent duplicate transaction already processed", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Giao dịch đã được xử lý trước đó", paymentCode);
        }
        Optional<Payment> concurrentTxOwner = findExistingByTransactionId(txId);
        if (concurrentTxOwner.isPresent()) {
            Payment owner = concurrentTxOwner.get();
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.DUPLICATE,
                    "Transaction id already used on payment " + owner.getPaymentCode(), owner);
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Giao dịch ngân hàng đã được ghi nhận trước đó", owner.getPaymentCode());
        }

        // 8. Đối chiếu số tài khoản MB Bank nhận tiền (che số tài khoản trong log)
        String expectedAccountNo = normalizeAccountForCompare(resolveExpectedAccountNo(lockedPayment));
        String incomingAccountNo = normalizeAccountForCompare(payload.accountNumber());
        String incomingSubAccount = normalizeAccountForCompare(payload.subAccount());
        if (StringUtils.hasText(expectedAccountNo)
                && StringUtils.hasText(incomingAccountNo)
                && !expectedAccountNo.equals(incomingAccountNo)
                && (!StringUtils.hasText(incomingSubAccount) || !expectedAccountNo.equals(incomingSubAccount))) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.ACCOUNT_MISMATCH,
                    "Account mismatch: expected " + maskAccount(expectedAccountNo) + ", got " + maskAccount(payload.accountNumber()),
                    lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.ACCOUNT_MISMATCH, "Số tài khoản nhận tiền không khớp", paymentCode);
        }

        // 9. Payment đã SUCCESS trước đó -> tuyệt đối không xử lý lại hoặc kích hoạt Membership lần 2
        if (lockedPayment.getStatus() == PaymentStatus.SUCCESS) {
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.DUPLICATE,
                    "Payment already SUCCESS; ignoring secondary/duplicate transfer txId=" + txId, lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.DUPLICATE, "Đơn thanh toán đã hoàn tất trước đó", paymentCode);
        }

        Long transferVnd = payload.transferAmount() != null ? payload.transferAmount().longValue() : null;
        boolean hasFraction = payload.transferAmount() != null
                && payload.transferAmount().stripTrailingZeros().scale() > 0;
        LocalDateTime now = LocalDateTime.now(clock);

        // Lưu ý quan trọng cho Retry hợp lệ: nếu SePay ký giao dịch lúc QR CÒN HẠN (signedTime <= expiresAt),
        // nhưng do đứt mạng nên bản retry đến lúc đồng hồ đã qua expiresAt, đánh giá hạn dựa trên thời điểm giao dịch thực (signedTime)!
        LocalDateTime effectivePaidTime = (authResult.delayedRetry() && parsedTimestamp != null)
                ? LocalDateTime.ofInstant(Instant.ofEpochSecond(parsedTimestamp), clock.getZone())
                : now;

        // 10. Payment đã bị hủy (FAILED) hoặc không còn ở trạng thái chờ thanh toán (REVIEW_REQUIRED, REFUNDED...)
        if (lockedPayment.getStatus() != PaymentStatus.PENDING && lockedPayment.getStatus() != PaymentStatus.EXPIRED) {
            if (lockedPayment.getStatus() == PaymentStatus.FAILED) {
                MembershipStatus msStatus = lockedMembership != null ? lockedMembership.getStatus() : null;
                String failReason = msStatus != null && msStatus != MembershipStatus.PENDING
                        ? "Nhận được tiền chuyển khoản sau khi gói đăng ký (Membership) đã ở trạng thái " + msStatus + " – cần kiểm tra/đối soát"
                        : "Nhận được tiền chuyển khoản cho giao dịch đã hủy/thất bại – cần kiểm tra/đối soát";
                markPaymentReviewRequired(lockedPayment, txId, payload.referenceCode(), transferVnd, failReason);
                saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                        "Transfer received for FAILED/cancelled payment; marked REVIEW_REQUIRED", lockedPayment);
                return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                        "Nhận được tiền cho giao dịch đã hủy (đã chuyển sang cần kiểm tra)", paymentCode);
            }

            if (lockedPayment.getStatus() == PaymentStatus.REVIEW_REQUIRED) {
                if (!StringUtils.hasText(lockedPayment.getProviderTransactionId())) {
                    markPaymentReviewRequired(lockedPayment, txId, payload.referenceCode(), transferVnd,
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

        // 11. Giao dịch thực sự phát sinh sau khi Payment đã hết hạn -> chuyển sang REVIEW_REQUIRED
        boolean isExpiredAtTransferTime = lockedPayment.getExpiresAt() != null
                && effectivePaidTime.isAfter(lockedPayment.getExpiresAt());
        boolean isExpiredWithoutValidRetry = lockedPayment.getStatus() == PaymentStatus.EXPIRED && !authResult.delayedRetry();
        if (isExpiredAtTransferTime || isExpiredWithoutValidRetry) {
            markPaymentReviewRequired(lockedPayment, txId, payload.referenceCode(), transferVnd,
                    "Nhận được tiền chuyển khoản sau khi giao dịch QR đã hết hạn – cần kiểm tra/đối soát");

            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                    "Payment expired before transfer occurred; marked REVIEW_REQUIRED", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                    "Giao dịch đến sau khi đã hết hạn thanh toán (chuyển sang cần kiểm tra)", paymentCode);
        }

        // 12. Kiểm tra lại trạng thái Membership sau khi giữ khóa: nếu không còn PENDING (ví dụ CANCELLED), đưa vào REVIEW_REQUIRED, tuyệt đối không kích hoạt và không đánh dấu FAILED
        if (lockedMembership != null
                && lockedMembership.getStatus() != null
                && lockedMembership.getStatus() != MembershipStatus.PENDING) {
            MembershipStatus msStatus = lockedMembership.getStatus();
            markPaymentReviewRequired(lockedPayment, txId, payload.referenceCode(), transferVnd,
                    "Nhận được tiền chuyển khoản nhưng gói đăng ký (Membership) không ở trạng thái chờ thanh toán ("
                            + msStatus + ") – cần kiểm tra/đối soát");
            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.REVIEW_REQUIRED,
                    "Transfer received while membership in state " + msStatus + "; marked REVIEW_REQUIRED", lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.REVIEW_REQUIRED,
                    "Gói đăng ký (Membership) không ở trạng thái chờ thanh toán (" + msStatus + ") – đã chuyển sang cần kiểm tra",
                    paymentCode);
        }

        // 13. Sai số tiền chuyển khoản -> chuyển sang REVIEW_REQUIRED, không kích hoạt Membership
        if (transferVnd == null || hasFraction || !transferVnd.equals(lockedPayment.getAmount())) {
            markPaymentReviewRequired(lockedPayment, txId, payload.referenceCode(), transferVnd,
                    "Sai số tiền chuyển khoản: nhận " + payload.transferAmount()
                            + " VND, yêu cầu " + lockedPayment.getAmount() + " VND");

            saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.AMOUNT_MISMATCH,
                    lockedPayment.getFailureReason(), lockedPayment);
            return new WebhookProcessResponse(true, WebhookResult.AMOUNT_MISMATCH,
                    "Số tiền chuyển khoản không khớp (đã chuyển sang cần kiểm tra)", paymentCode);
        }

        // 14. Hợp lệ 100%: cập nhật Payment SUCCESS & kích hoạt đăng ký / gia hạn Membership trong cùng Transaction
        lockedPayment.setStatus(PaymentStatus.SUCCESS);
        lockedPayment.setPaidAt(now);
        lockedPayment.setProvider(PROVIDER_SEPAY);
        lockedPayment.setProviderTransactionId(txId);
        lockedPayment.setBankReferenceCode(payload.referenceCode());
        lockedPayment.setReceivedAmount(transferVnd);
        lockedPayment.setFailureReason(null);
        paymentRepository.save(lockedPayment);

        Long membershipIdToActivate = lockedMembership != null
                ? lockedMembership.getId()
                : lockedPayment.getMembership().getId();
        membershipService.activateMembership(membershipIdToActivate);

        String auditNote = authResult.delayedRetry()
                ? "Payment confirmed via legitimate delayed SePay retry and membership activated"
                : "Payment confirmed via MB Bank SePay webhook and membership activated";
        saveLog(txId, safeRawBody, signatureHeader, parsedTimestamp, true, WebhookResult.PROCESSED,
                auditNote, lockedPayment);
        log.info("Processed SePay webhook txId={} for paymentCode={} (delayedRetry={})",
                txId, paymentCode, authResult.delayedRetry());

        return new WebhookProcessResponse(true, WebhookResult.PROCESSED,
                "Thanh toán thành công và đã kích hoạt gói tập", paymentCode);
    }

    /**
     * Xác nhận giao dịch thành công từ đối soát chủ động SePay API v2 (hỗ trợ chạy trực tiếp trên localhost không cần ngrok).
     * Khóa theo đúng thứ tự Membership -> Payment để chống xử lý trùng lặp và chống deadlock.
     */
    @Transactional
    public boolean confirmPaymentFromSepayApi(
            Long paymentId,
            String txId,
            String accountNumber,
            String va,
            long amountInVnd,
            String referenceNumber,
            String rawItemJson
    ) {
        if (paymentId == null || !StringUtils.hasText(txId)) {
            return false;
        }

        Optional<Long> targetMembershipId = paymentRepository.findMembershipIdById(paymentId);
        if (targetMembershipId.isEmpty()) {
            return false;
        }

        Membership lockedMembership = membershipService.lockMembership(targetMembershipId.get()).orElse(null);
        Optional<Payment> lockedOpt = paymentRepository.findByIdForUpdate(paymentId);
        if (lockedOpt.isEmpty()) {
            return false;
        }

        Payment lockedPayment = lockedOpt.get();
        if (lockedMembership == null) {
            lockedMembership = lockedPayment.getMembership();
        }

        if (lockedPayment.getStatus() == PaymentStatus.SUCCESS) {
            return true;
        }
        if (lockedPayment.getStatus() != PaymentStatus.PENDING) {
            return false;
        }

        Optional<Payment> concurrentTxOwner = findExistingByTransactionId(txId);
        if (concurrentTxOwner.isPresent() && !concurrentTxOwner.get().getId().equals(lockedPayment.getId())) {
            return false;
        }

        String expectedAccountNo = normalizeAccountForCompare(resolveExpectedAccountNo(lockedPayment));
        String incomingAccountNo = normalizeAccountForCompare(accountNumber);
        String incomingVa = normalizeAccountForCompare(va);
        if (StringUtils.hasText(expectedAccountNo)
                && (StringUtils.hasText(incomingAccountNo) || StringUtils.hasText(incomingVa))) {
            boolean matchAcc = StringUtils.hasText(incomingAccountNo) && expectedAccountNo.equals(incomingAccountNo);
            boolean matchVa = StringUtils.hasText(incomingVa) && expectedAccountNo.equals(incomingVa);
            if (!matchAcc && !matchVa) {
                return false;
            }
        }

        if (amountInVnd < lockedPayment.getAmount()) {
            return false;
        }

        if (lockedMembership != null
                && lockedMembership.getStatus() != null
                && lockedMembership.getStatus() != MembershipStatus.PENDING) {
            return false;
        }

        LocalDateTime now = LocalDateTime.now(clock);
        lockedPayment.setStatus(PaymentStatus.SUCCESS);
        lockedPayment.setPaidAt(now);
        lockedPayment.setProvider(PROVIDER_SEPAY);
        lockedPayment.setProviderTransactionId(txId);
        lockedPayment.setBankReferenceCode(referenceNumber);
        lockedPayment.setReceivedAmount(amountInVnd);
        lockedPayment.setFailureReason(null);
        paymentRepository.save(lockedPayment);

        Long membershipIdToActivate = lockedMembership != null
                ? lockedMembership.getId()
                : lockedPayment.getMembership().getId();
        membershipService.activateMembership(membershipIdToActivate);

        saveLog(txId, rawItemJson, "SEPAY_API_V2", clock.instant().getEpochSecond(), true,
                WebhookResult.PROCESSED,
                "Payment confirmed via SePay API v2 active check and membership activated", lockedPayment);
        log.info("Confirmed payment via SePay API v2 txId={} for paymentCode={}", txId, lockedPayment.getPaymentCode());
        return true;
    }

    public boolean isTransactionIdAlreadyUsedOnOtherPayment(String txId, Long currentPaymentId) {
        if (!StringUtils.hasText(txId)) {
            return false;
        }
        return findExistingByTransactionId(txId)
                .map(p -> !p.getId().equals(currentPaymentId))
                .orElse(false);
    }

    public String resolveExpectedAccountForPayment(Payment payment) {
        return normalizeAccountForCompare(resolveExpectedAccountNo(payment));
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

    private AuthVerification verifyAuthentication(
            String rawBody,
            String signatureHeader,
            String timestampHeader,
            Long parsedTimestamp,
            String authorizationHeader
    ) {
        String configuredHmacSecret = sepayProperties != null ? sepayProperties.webhookSecret() : null;
        String configuredApiKey = sepayProperties != null ? sepayProperties.webhookApiKey() : null;
        boolean hasHmacSecret = isConfiguredSecret(configuredHmacSecret);
        boolean hasApiKey = isConfiguredSecret(configuredApiKey);

        // Nếu SePay gửi Authorization: Apikey <key> (không có X-SePay-Signature), cho phép xác thực bằng SEPAY_WEBHOOK_API_KEY
        // (hoặc fallback sang SEPAY_WEBHOOK_SECRET nếu người dùng điền API key vào biến SEPAY_WEBHOOK_SECRET)
        if (!StringUtils.hasText(signatureHeader) && StringUtils.hasText(authorizationHeader)) {
            if (hasApiKey && isLegacyApiKeyValid(configuredApiKey, authorizationHeader)) {
                return new AuthVerification(true, false, WebhookResult.PROCESSED, "SePay Apikey verified", null);
            }
            if (!hasApiKey && hasHmacSecret && isLegacyApiKeyValid(configuredHmacSecret, authorizationHeader)) {
                return new AuthVerification(true, false, WebhookResult.PROCESSED, "SePay Apikey verified (secret fallback)", null);
            }
        }

        String effectiveHmacSecret = hasHmacSecret
                ? configuredHmacSecret
                : (StringUtils.hasText(signatureHeader) && hasApiKey ? configuredApiKey : null);

        if (isConfiguredSecret(effectiveHmacSecret)) {
            if (!StringUtils.hasText(signatureHeader) || !StringUtils.hasText(timestampHeader) || parsedTimestamp == null) {
                return new AuthVerification(false, false, WebhookResult.UNAUTHORIZED,
                        "Missing X-SePay-Signature or X-SePay-Timestamp header",
                        "Thiếu chữ ký xác thực hoặc mốc thời gian webhook");
            }

            String trimmedSig = signatureHeader.trim();
            if (!trimmedSig.regionMatches(true, 0, SIGNATURE_PREFIX, 0, SIGNATURE_PREFIX.length())) {
                return new AuthVerification(false, false, WebhookResult.UNAUTHORIZED,
                        "Invalid X-SePay-Signature format",
                        "Định dạng chữ ký webhook không hợp lệ");
            }

            // BƯỚC 1: Luôn kiểm tra chữ ký mật mã HMAC-SHA256 TRƯỚC TIÊN để loại bỏ mọi webhook giả mạo
            String normalizedProvided = SIGNATURE_PREFIX + trimmedSig.substring(SIGNATURE_PREFIX.length()).trim().toLowerCase();
            String expected = computeSepaySignature(effectiveHmacSecret, parsedTimestamp, rawBody);

            boolean validSignature = MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8),
                    normalizedProvided.getBytes(StandardCharsets.UTF_8)
            );
            if (!validSignature) {
                return new AuthVerification(false, false, WebhookResult.UNAUTHORIZED,
                        "HMAC-SHA256 signature mismatch",
                        "Chữ ký xác thực webhook không hợp lệ");
            }

            // BƯỚC 2: Kiểm tra cửa sổ thời gian 2 tầng (Fresh <= 300s, Controlled Retry <= 2400s cho Fibonacci retry SePay)
            long tolerance = sepayProperties.timestampToleranceSeconds() > 0
                    ? sepayProperties.timestampToleranceSeconds()
                    : DEFAULT_TOLERANCE_SECONDS;
            long maxRetryWindow = sepayProperties.maxRetryWindowSeconds() > 0
                    ? sepayProperties.maxRetryWindowSeconds()
                    : DEFAULT_MAX_RETRY_SECONDS;
            long futureSkew = sepayProperties.futureSkewSeconds() > 0
                    ? sepayProperties.futureSkewSeconds()
                    : DEFAULT_FUTURE_SKEW_SECONDS;

            long nowEpochSeconds = clock.instant().getEpochSecond();
            long ageSeconds = nowEpochSeconds - parsedTimestamp;

            if (ageSeconds < -futureSkew) {
                return new AuthVerification(false, false, WebhookResult.REPLAY_REJECTED,
                        "Webhook timestamp is in the future: skew=" + ageSeconds + "s",
                        "Mốc thời gian webhook vượt quá thời gian máy chủ");
            }
            if (ageSeconds > maxRetryWindow) {
                return new AuthVerification(false, false, WebhookResult.REPLAY_REJECTED,
                        "Webhook timestamp older than max retry window (" + maxRetryWindow + "s): age=" + ageSeconds + "s",
                        "Yêu cầu webhook đã quá thời hạn chấp nhận retry");
            }

            boolean isDelayedRetry = ageSeconds > tolerance;
            return new AuthVerification(true, isDelayedRetry, WebhookResult.PROCESSED,
                    isDelayedRetry ? "HMAC verified (within bounded retry window)" : "HMAC verified", null);
        }

        // Fallback cho môi trường cấu hình xác thực SePay API Key (Header Authorization: Apikey <key>)
        if (hasApiKey && isLegacyApiKeyValid(configuredApiKey, authorizationHeader)) {
            return new AuthVerification(true, false, WebhookResult.PROCESSED, "SePay Apikey verified", null);
        }

        return new AuthVerification(false, false, WebhookResult.UNAUTHORIZED,
                "Webhook secret not configured or invalid credentials",
                "Xác thực webhook không hợp lệ");
    }

    private boolean isConfiguredSecret(String value) {
        if (!StringUtils.hasText(value)) {
            return false;
        }
        String lower = value.trim().toLowerCase();
        return !lower.startsWith("your-") && !lower.startsWith("change-me");
    }

    private boolean isLegacyApiKeyValid(String configuredKey, String authorizationHeader) {
        if (!StringUtils.hasText(authorizationHeader) || !StringUtils.hasText(configuredKey)) {
            return false;
        }
        String normalizedExpected = extractRawApiKey(configuredKey);
        String providedKey = extractRawApiKey(authorizationHeader);
        if (!StringUtils.hasText(normalizedExpected) || !StringUtils.hasText(providedKey)) {
            return false;
        }
        return MessageDigest.isEqual(
                normalizedExpected.getBytes(StandardCharsets.UTF_8),
                providedKey.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static String extractRawApiKey(String raw) {
        String trimmed = raw.trim();
        if (trimmed.regionMatches(true, 0, "Apikey ", 0, 7)) {
            return trimmed.substring(7).trim();
        }
        if (trimmed.regionMatches(true, 0, "Api-Key ", 0, 8)) {
            return trimmed.substring(8).trim();
        }
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return trimmed.substring(7).trim();
        }
        return trimmed;
    }

    private static String normalizeAccountForCompare(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        return raw.trim().replaceAll("[\\s-]+", "");
    }

    private Optional<Payment> findExistingByTransactionId(String txId) {
        Optional<Payment> byTx = paymentRepository.findByProviderTransactionId(txId);
        if (byTx.isPresent()) {
            return byTx;
        }
        return paymentRepository.findByProviderAndProviderTransactionId(PROVIDER_SEPAY, txId);
    }

    private String resolveExpectedAccountNo(Payment lockedPayment) {
        if (mbBankProperties != null && isConfiguredSecret(mbBankProperties.accountNumber())) {
            return mbBankProperties.accountNumber().trim();
        }
        if (StringUtils.hasText(lockedPayment.getBankAccountNo())) {
            return lockedPayment.getBankAccountNo().trim();
        }
        if (vietQrProperties != null && isConfiguredSecret(vietQrProperties.accountNo())) {
            return vietQrProperties.accountNo().trim();
        }
        return null;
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
        if (!StringUtils.hasText(timestampHeader)) {
            return null;
        }
        try {
            return Long.parseLong(timestampHeader.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String extractPaymentCode(SepayWebhookRequest payload) {
        if (StringUtils.hasText(payload.code())) {
            String candidate = payload.code().trim().toUpperCase();
            if (candidate.startsWith("GYM")) {
                return candidate;
            }
        }
        if (StringUtils.hasText(payload.content())) {
            Matcher matcher = PAYMENT_CODE_PATTERN.matcher(payload.content());
            if (matcher.find()) {
                return matcher.group(1).toUpperCase();
            }
        }
        if (StringUtils.hasText(payload.description())) {
            Matcher matcher = PAYMENT_CODE_PATTERN.matcher(payload.description());
            if (matcher.find()) {
                return matcher.group(1).toUpperCase();
            }
        }
        return null;
    }

    private void markPaymentReviewRequired(
            Payment lockedPayment,
            String txId,
            String referenceCode,
            Long receivedAmount,
            String failureReason
    ) {
        lockedPayment.setStatus(PaymentStatus.REVIEW_REQUIRED);
        lockedPayment.setProvider(PROVIDER_SEPAY);
        lockedPayment.setProviderTransactionId(txId);
        lockedPayment.setBankReferenceCode(referenceCode);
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
