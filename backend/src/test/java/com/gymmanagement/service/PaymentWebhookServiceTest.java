package com.gymmanagement.service;

import com.gymmanagement.config.MbBankProperties;
import com.gymmanagement.config.SepayProperties;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentWebhookServiceTest {

    private static final String TEST_HMAC_SECRET = "sepay_hmac_unit_test_secret_2026";
    private static final String SYNTHETIC_MB_ACC = "000000000123";

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentWebhookLogRepository webhookLogRepository;
    @Mock
    private MembershipService membershipService;

    private PaymentWebhookService webhookService;
    private Payment pendingPayment;

    @BeforeEach
    void setUp() {
        SepayProperties sepayProps = new SepayProperties(TEST_HMAC_SECRET, 300L, 2400L, 60L, null);
        MbBankProperties mbProps = new MbBankProperties("MBBank", SYNTHETIC_MB_ACC, "TEST HOLDER", "https://vietqr.app/img", "compact", 15);
        webhookService = new PaymentWebhookService(
                sepayProps, mbProps, null, paymentRepository, webhookLogRepository, membershipService, new ObjectMapper()
        );

        Membership ms = new Membership();
        ms.setId(50L);
        ms.setStatus(MembershipStatus.PENDING);

        pendingPayment = new Payment();
        pendingPayment.setId(100L);
        pendingPayment.setPaymentCode("GYMABC123456789");
        pendingPayment.setTransferContent("GYMABC123456789");
        pendingPayment.setMembership(ms);
        pendingPayment.setAmount(2400000L);
        pendingPayment.setMethod(PaymentMethod.MB_BANK);
        pendingPayment.setBankCode("MBBank");
        pendingPayment.setBankAccountNo(SYNTHETIC_MB_ACC);
        pendingPayment.setStatus(PaymentStatus.PENDING);
        pendingPayment.setCreatedAt(LocalDateTime.now().minusMinutes(20));
        pendingPayment.setExpiresAt(LocalDateTime.now().plusMinutes(10));
    }

    @Test
    void invalidHmacSignatureRejectedAndLogged() {
        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9001L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "GYMABC123456789", "FT26001");

        WebhookProcessResponse res = webhookService.handleSepayWebhook(
                rawBody, "sha256=deadbeef0000invalid", String.valueOf(ts), null
        );

        assertThat(res.success()).isFalse();
        assertThat(res.result()).isEqualTo(WebhookResult.UNAUTHORIZED);
        verify(membershipService, never()).activateMembership(any());
        verify(webhookLogRepository).save(any());
    }

    @Test
    void tamperedRawBodyOrTimestampFailsHmacVerification() {
        long ts = Instant.now().getEpochSecond();
        String originalRawBody = buildSepayJson(9001L, "MBBank", SYNTHETIC_MB_ACC, "in", 100000L, "GYMABC123456789", "FT26001");
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, originalRawBody);

        // 1. Sửa nội dung rawBody nhưng giữ nguyên signature
        String tamperedRawBody = buildSepayJson(9001L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "GYMABC123456789", "FT26001");
        WebhookProcessResponse res1 = webhookService.handleSepayWebhook(tamperedRawBody, signature, String.valueOf(ts), null);
        assertThat(res1.success()).isFalse();
        assertThat(res1.result()).isEqualTo(WebhookResult.UNAUTHORIZED);

        // 2. Sửa X-SePay-Timestamp thành thời điểm mới để cố vượt anti-replay nhưng dùng signature cũ
        long forgedNewTs = ts + 120L;
        WebhookProcessResponse res2 = webhookService.handleSepayWebhook(originalRawBody, signature, String.valueOf(forgedNewTs), null);
        assertThat(res2.success()).isFalse();
        assertThat(res2.result()).isEqualTo(WebhookResult.UNAUTHORIZED);

        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void placeholderWebhookSecretIsRejectedEvenIfAttackerSignsWithPlaceholderString() {
        SepayProperties placeholderProps = new SepayProperties(
                "your-sepay-hmac-secret", 300L, 2400L, 60L, "your-sepay-webhook-api-key"
        );
        PaymentWebhookService unconfiguredWebhookSvc = new PaymentWebhookService(
                placeholderProps, null, null, paymentRepository, webhookLogRepository, membershipService, new ObjectMapper()
        );

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9099L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "GYMABC123456789", "FT26099");
        String forgedSigWithPlaceholder = PaymentWebhookService.computeSepaySignature("your-sepay-hmac-secret", ts, rawBody);

        WebhookProcessResponse res = unconfiguredWebhookSvc.handleSepayWebhook(
                rawBody, forgedSigWithPlaceholder, String.valueOf(ts), "Apikey your-sepay-webhook-api-key"
        );

        assertThat(res.success()).isFalse();
        assertThat(res.result()).isEqualTo(WebhookResult.UNAUTHORIZED);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void staleTimestampBeyondMaxRetryWindowRejected() {
        // Cũ hơn 40 phút (2400s) -> vượt ngoài lịch Fibonacci retry ~33 phút của SePay -> từ chối
        long staleTs = Instant.now().getEpochSecond() - 2500L;
        String rawBody = buildSepayJson(9001L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "GYMABC123456789", "FT26001");
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, staleTs, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(
                rawBody, signature, String.valueOf(staleTs), null
        );

        assertThat(res.success()).isFalse();
        assertThat(res.result()).isEqualTo(WebhookResult.REPLAY_REJECTED);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void futureTimestampBeyondClockSkewRejected() {
        long futureTs = Instant.now().getEpochSecond() + 180L; // > 60s trong tương lai
        String rawBody = buildSepayJson(9001L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "GYMABC123456789", "FT26001");
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, futureTs, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(
                rawBody, signature, String.valueOf(futureTs), null
        );

        assertThat(res.success()).isFalse();
        assertThat(res.result()).isEqualTo(WebhookResult.REPLAY_REJECTED);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void legitimateDelayedSepayRetryAfterFiveMinutesSucceedsWhenUnseen() {
        // Giả lập SePay gửi retry ở phút thứ 12 (720s > 300s) giữ nguyên timestamp & signature gốc lúc khách vừa chuyển tiền.
        // Kể cả khi đồng hồ hiện tại đã qua hạn QR 2 phút, nhưng tại thời điểm ký gốc (12 phút trước) QR vẫn còn hạn!
        pendingPayment.setCreatedAt(LocalDateTime.now().minusMinutes(20));
        pendingPayment.setExpiresAt(LocalDateTime.now().minusMinutes(2)); // Đã hết hạn lúc t-2m, nhưng khách chuyển lúc t-12m!

        long originalSignedTs = Instant.now().getEpochSecond() - 720L; // t - 12 phút (còn hạn 10 phút so với expiresAt!)
        String rawBody = buildSepayJson(9012L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26012");
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, originalSignedTs, rawBody);

        when(webhookLogRepository.existsByProviderAndProviderTransactionIdAndAuthenticatedTrue("SEPAY", "9012"))
                .thenReturn(false);
        when(paymentRepository.findByProviderTransactionId("9012")).thenReturn(Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9012")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(
                rawBody, signature, String.valueOf(originalSignedTs), null
        );

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.PROCESSED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(membershipService).activateMembership(50L);
    }

    @Test
    void replayOfAlreadyProcessedWebhookAfterFiveMinutesIsRejectedWith401() {
        // Kẻ tấn công bắt được gói tin hợp lệ đã xử lý lúc t-12 phút và phát lại sau hơn 5 phút
        long oldTs = Instant.now().getEpochSecond() - 720L;
        String rawBody = buildSepayJson(9013L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26013");
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, oldTs, rawBody);

        when(webhookLogRepository.existsByProviderAndProviderTransactionIdAndAuthenticatedTrue("SEPAY", "9013"))
                .thenReturn(true);
        when(paymentRepository.findByProviderTransactionId("9013")).thenReturn(Optional.of(pendingPayment));

        WebhookProcessResponse res = webhookService.handleSepayWebhook(
                rawBody, signature, String.valueOf(oldTs), null
        );

        assertThat(res.success()).isFalse();
        assertThat(res.result()).isEqualTo(WebhookResult.REPLAY_REJECTED);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void outgoingTransactionIsIgnoredCleanly() {
        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9002L, "MBBank", SYNTHETIC_MB_ACC, "out", 500000L, "Rut tien", "FT26002");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.IGNORED);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void duplicateTransactionIdWithinFreshWindowIsIdempotentAndCannotPayAnotherOrder() {
        when(paymentRepository.findByProviderTransactionId("9003")).thenReturn(Optional.of(pendingPayment));

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9003L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "GYMOTHER99999999", "FT26003");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.DUPLICATE);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void missingOrNonExistentPaymentCodeRecordedAsAnomalyWithoutActivating() {
        when(paymentRepository.findByProviderTransactionId("9004")).thenReturn(Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9004")).thenReturn(Optional.empty());
        when(paymentRepository.findMembershipIdByPaymentCode("GYMNOTEXIST1234")).thenReturn(Optional.empty());

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9004L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "CK GYMNOTEXIST1234", "FT26004");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.PAYMENT_NOT_FOUND);
        verify(membershipService, never()).activateMembership(any());
        verify(webhookLogRepository).save(any());
    }

    @Test
    void wrongAmountMarksPaymentReviewRequiredAndDoesNotActivateMembership() {
        when(paymentRepository.findByProviderTransactionId("9005")).thenReturn(Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9005")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9005L, "MBBank", SYNTHETIC_MB_ACC, "in", 1000000L, "CK GYMABC123456789", "FT26005");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.AMOUNT_MISMATCH);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
        assertThat(pendingPayment.getReceivedAmount()).isEqualTo(1000000L);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void wrongBankAccountDoesNotActivateMembershipAndMasksAccountInAuditMessage() {
        when(paymentRepository.findByProviderTransactionId("9006")).thenReturn(Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9006")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String wrongAcc = "000000000999";
        String rawBody = buildSepayJson(9006L, "MBBank", wrongAcc, "in", 2400000L, "GYMABC123456789", "FT26006");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.ACCOUNT_MISMATCH);
        verify(membershipService, never()).activateMembership(any());

        ArgumentCaptor<PaymentWebhookLog> logCaptor = ArgumentCaptor.forClass(PaymentWebhookLog.class);
        verify(webhookLogRepository).save(logCaptor.capture());
        assertThat(logCaptor.getValue().getMessage())
                .doesNotContain(SYNTHETIC_MB_ACC)
                .doesNotContain(wrongAcc)
                .contains("***0123");
    }

    @Test
    void lateWebhookAfterPaymentExpiredTransitionsToReviewRequired() {
        pendingPayment.setExpiresAt(LocalDateTime.now().minusMinutes(2));

        when(paymentRepository.findByProviderTransactionId("9007")).thenReturn(Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9007")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9007L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26007");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.REVIEW_REQUIRED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void alreadySucceededPaymentIsNeverProcessedOrActivatedAgain() {
        pendingPayment.setStatus(PaymentStatus.SUCCESS);
        pendingPayment.setProviderTransactionId("8888");

        when(paymentRepository.findByProviderTransactionId("9008")).thenReturn(Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9008")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9008L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26008");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.DUPLICATE);
        assertThat(pendingPayment.getProviderTransactionId()).isEqualTo("8888");
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void lateWebhookAfterMembershipCancelledMarksReviewRequiredWithBankDetailsAndDoesNotActivate() {
        pendingPayment.getMembership().setStatus(MembershipStatus.CANCELLED);

        when(paymentRepository.findByProviderTransactionId("9009")).thenReturn(Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9009")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9009L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26009");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.REVIEW_REQUIRED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
        assertThat(pendingPayment.getProvider()).isEqualTo("SEPAY");
        assertThat(pendingPayment.getProviderTransactionId()).isEqualTo("9009");
        assertThat(pendingPayment.getBankReferenceCode()).isEqualTo("FT26009");
        assertThat(pendingPayment.getReceivedAmount()).isEqualTo(2400000L);
        assertThat(pendingPayment.getFailureReason()).contains("CANCELLED");
        verify(membershipService, never()).activateMembership(any());

        InOrder lockOrder = inOrder(membershipService, paymentRepository);
        lockOrder.verify(membershipService).lockMembership(50L);
        lockOrder.verify(paymentRepository).findByPaymentCodeForUpdate("GYMABC123456789");
    }

    @Test
    void webhookForCancelledFailedPaymentMarksReviewRequiredAndRetryIsIdempotent() {
        pendingPayment.setStatus(PaymentStatus.FAILED);
        pendingPayment.setFailureReason("Gói đăng ký (Membership) đã bị hủy");
        pendingPayment.getMembership().setStatus(MembershipStatus.CANCELLED);

        when(paymentRepository.findByProviderTransactionId("9014"))
                .thenAnswer(inv -> "9014".equals(pendingPayment.getProviderTransactionId())
                        ? Optional.of(pendingPayment)
                        : Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9014"))
                .thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9014L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26014");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse first = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(first.success()).isTrue();
        assertThat(first.result()).isEqualTo(WebhookResult.REVIEW_REQUIRED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
        assertThat(pendingPayment.getProvider()).isEqualTo("SEPAY");
        assertThat(pendingPayment.getProviderTransactionId()).isEqualTo("9014");
        assertThat(pendingPayment.getBankReferenceCode()).isEqualTo("FT26014");
        assertThat(pendingPayment.getReceivedAmount()).isEqualTo(2400000L);
        assertThat(pendingPayment.getFailureReason()).isNotBlank();
        verify(paymentRepository, times(1)).save(pendingPayment);
        verify(membershipService, never()).activateMembership(any());

        // SePay gửi lại cùng giao dịch txId=9014 -> trả DUPLICATE, không lưu đối soát trùng lần 2
        WebhookProcessResponse retry = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);
        assertThat(retry.success()).isTrue();
        assertThat(retry.result()).isEqualTo(WebhookResult.DUPLICATE);
        verify(paymentRepository, times(1)).save(pendingPayment);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void validHmacWebhookOnFormattedRawBodyMarksSuccessAndActivatesMembership() {
        when(paymentRepository.findByProviderTransactionId("9010")).thenReturn(Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9010")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = """
                {
                  "id": 9010,
                  "gateway": "MBBank",
                  "transactionDate": "2026-12-03 23:45:00",
                  "accountNumber": "%s",
                  "subAccount": "",
                  "code": "GYMABC123456789",
                  "content": "NGUYEN MINH TAM chuyen tien GYMABC123456789",
                  "transferType": "in",
                  "description": "MBVCB.9010.GYMABC123456789",
                  "transferAmount": 2400000,
                  "accumulated": 58400000,
                  "referenceCode": "FT263389010"
                }
                """.formatted(SYNTHETIC_MB_ACC);
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.PROCESSED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(pendingPayment.getProviderTransactionId()).isEqualTo("9010");
        assertThat(pendingPayment.getBankReferenceCode()).isEqualTo("FT263389010");
        verify(membershipService).activateMembership(50L);
    }

    @Test
    void parsesExtraUnknownFieldsAndExtractsCodeWithUnderscoreOrBankStatementDelimiters() {
        when(paymentRepository.findByProviderTransactionId("9011")).thenReturn(Optional.empty());
        when(paymentRepository.findByProviderAndProviderTransactionId("SEPAY", "9011")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBodyWithExtraFields = """
                {
                  "id": 9011,
                  "gateway": "MBBank",
                  "transactionDate": "2026-12-03 23:58:00",
                  "accountNumber": "%s",
                  "subAccount": null,
                  "code": null,
                  "content": "MBVCB.998877.CK_GYMABC123456789-NAPAS247",
                  "transferType": "in",
                  "description": "GD Napas 247",
                  "transferAmount": 2400000,
                  "accumulated": 90000000,
                  "referenceCode": "FT263389011",
                  "unexpectedFutureField": "ignored-safely"
                }
                """.formatted(SYNTHETIC_MB_ACC);
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBodyWithExtraFields);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBodyWithExtraFields, sig, String.valueOf(ts), null);

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.PROCESSED);
        assertThat(res.paymentCode()).isEqualTo("GYMABC123456789");
        verify(membershipService).activateMembership(50L);
    }

    private void stubPaymentLockSequence(String paymentCode, Payment payment) {
        Long membershipId = payment.getMembership().getId();
        when(paymentRepository.findMembershipIdByPaymentCode(paymentCode)).thenReturn(Optional.of(membershipId));
        when(membershipService.lockMembership(membershipId)).thenReturn(Optional.of(payment.getMembership()));
        when(paymentRepository.findByPaymentCodeForUpdate(paymentCode)).thenReturn(Optional.of(payment));
    }

    private String buildSepayJson(
            long id,
            String gateway,
            String accountNumber,
            String transferType,
            long transferAmount,
            String content,
            String referenceCode
    ) {
        return """
                {"id":%d,"gateway":"%s","transactionDate":"2026-12-03 23:45:00","accountNumber":"%s","subAccount":"","code":null,"content":"%s","transferType":"%s","description":"%s","transferAmount":%d,"accumulated":10000000,"referenceCode":"%s"}"""
                .formatted(id, gateway, accountNumber, content, transferType, content, transferAmount, referenceCode);
    }
}
