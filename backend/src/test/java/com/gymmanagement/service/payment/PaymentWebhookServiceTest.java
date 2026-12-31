package com.gymmanagement.service.payment;

import com.gymmanagement.config.payment.SepayProperties;
import com.gymmanagement.dto.response.payment.WebhookProcessResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.payment.Payment;
import com.gymmanagement.entity.payment.PaymentWebhookLog;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
import com.gymmanagement.enums.payment.WebhookResult;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.repository.payment.PaymentWebhookLogRepository;
import com.gymmanagement.service.membership.MembershipService;
import com.gymmanagement.service.training.ActivityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    @Mock
    private ActivityService activity;

    private PaymentWebhookService webhookService;
    private Payment pendingPayment;

    @BeforeEach
    void setUp() {
        webhookService = webhookService(SepayProperties.Mode.TEST, true, "");

        Membership ms = new Membership();
        User user = new User();
        user.setRole(Role.MEMBER);
        Member member = new Member();
        member.setUser(user);
        member.setId(2L);
        ms.setMember(member);
        GymPackage plan = new GymPackage();
        plan.setId(3L);
        ms.setGymPackage(plan);
        ms.setPriceAtPurchase(BigDecimal.valueOf(2400000L));
        ms.setId(50L);
        ms.setStatus(MembershipStatus.PENDING);

        pendingPayment = new Payment();
        pendingPayment.setId(100L);
        pendingPayment.setPaymentCode("GYMABC123456789");
        pendingPayment.setTransferContent("GYMABC123456789");
        pendingPayment.setMembership(ms);
        pendingPayment.setMember(member);
        pendingPayment.setGymPackage(plan);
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
                rawBody, "sha256=deadbeef0000invalid", String.valueOf(ts)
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
        WebhookProcessResponse res1 = webhookService.handleSepayWebhook(tamperedRawBody, signature, String.valueOf(ts));
        assertThat(res1.success()).isFalse();
        assertThat(res1.result()).isEqualTo(WebhookResult.UNAUTHORIZED);

        // 2. Sửa X-SePay-Timestamp thành thời điểm mới để cố vượt anti-replay nhưng dùng signature cũ
        long forgedNewTs = ts + 120L;
        WebhookProcessResponse res2 = webhookService.handleSepayWebhook(originalRawBody, signature, String.valueOf(forgedNewTs));
        assertThat(res2.success()).isFalse();
        assertThat(res2.result()).isEqualTo(WebhookResult.UNAUTHORIZED);

        verify(membershipService, never()).activateMembership(any());
    }

    private PaymentWebhookService webhookService(SepayProperties.Mode mode, boolean enabled, String va) {
        var config = new SepayProperties(mode, enabled, "MBBank", SYNTHETIC_MB_ACC, va, TEST_HMAC_SECRET, "live-secret");
        return new PaymentWebhookService(config, paymentRepository, webhookLogRepository, membershipService,
                new ObjectMapper(), Clock.system(DEFAULT_APP_ZONE), activity);
    }

    @Test
    void disabledAndLiveWebhooksRejectTestSignaturesAndPlaceholderSecretsFailAtStartup() {
        assertThatThrownBy(() -> new SepayProperties(SepayProperties.Mode.TEST, true,
                "MBBank", SYNTHETIC_MB_ACC, "", "your-sepay-hmac-secret", ""))
                .isInstanceOf(IllegalArgumentException.class);
        long ts = Instant.now().getEpochSecond();
        String body = buildSepayJson(9099L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "GYMABC123456789", "FT26099");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, body);
        for (var service : java.util.List.of(webhookService(SepayProperties.Mode.LIVE, true, ""),
                webhookService(SepayProperties.Mode.TEST, false, ""))) {
            var result = service.handleSepayWebhook(body, sig, String.valueOf(ts));
            assertThat(result.success()).isFalse();
            assertThat(result.result()).isEqualTo(WebhookResult.UNAUTHORIZED);
        }
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void staleTimestampBeyondMaxRetryWindowRejected() {
        // Cũ hơn 40 phút (2400s) -> vượt ngoài lịch Fibonacci retry ~33 phút của SePay -> từ chối
        long staleTs = Instant.now().getEpochSecond() - 2500L;
        String rawBody = buildSepayJson(9001L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "GYMABC123456789", "FT26001");
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, staleTs, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(
                rawBody, signature, String.valueOf(staleTs)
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
                rawBody, signature, String.valueOf(futureTs)
        );

        assertThat(res.success()).isFalse();
        assertThat(res.result()).isEqualTo(WebhookResult.REPLAY_REJECTED);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void verifiedReceiptWithChangedEntitlementGoesToReviewWithoutActivation() {
        String body = buildSepayJson(9051L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L,
                "MB GYMABC123456789", "FT26051");
        long timestamp = Instant.now().getEpochSecond();
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);
        when(membershipService.activationConflict(pendingPayment.getMembership())).thenReturn("Credit changed");
        var result = webhookService.handleSepayWebhook(body,
                PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, timestamp, body), String.valueOf(timestamp));
        assertThat(result.result()).isEqualTo(WebhookResult.REVIEW_REQUIRED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
        assertThat(pendingPayment.getReceivedAmount()).isEqualTo(2400000L);
        assertThat(pendingPayment.getFailureReason()).isEqualTo("Credit changed");
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void legitimateDelayedSepayRetryAfterFiveMinutesSucceedsWhenUnseen() {
        // Giả lập SePay gửi retry ở phút thứ 12 (720s > 300s) giữ nguyên timestamp & signature gốc lúc khách vừa chuyển tiền.
        // Kể cả khi đồng hồ hiện tại đã qua hạn QR 2 phút, nhưng tại thời điểm ký gốc (12 phút trước) QR vẫn còn hạn!
        pendingPayment.setCreatedAt(LocalDateTime.now().minusMinutes(20));
        pendingPayment.setExpiresAt(LocalDateTime.now().minusMinutes(2)); // Đã hết hạn lúc t-2m, nhưng khách chuyển lúc t-12m!

        long originalSignedTs = Instant.now().getEpochSecond() - 720L; // t - 12 phút (còn hạn 10 phút so với expiresAt!)
        String rawBody = buildSepayJson(9012L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26012")
                .replaceFirst("\"transactionDate\":\"[^\"]+\"", "\"transactionDate\":\"" +
                        SepayReconciliationService.BANK_TIME.format(LocalDateTime.now().minusMinutes(12)) + "\"");
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, originalSignedTs, rawBody);

        when(webhookLogRepository.existsByProviderAndProviderTransactionIdAndAuthenticatedTrue("SEPAY", "9012"))
                .thenReturn(false);
        when(paymentRepository.findByProviderTransactionId("9012")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(
                rawBody, signature, String.valueOf(originalSignedTs)
        );

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.PROCESSED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(membershipService).activateMembership(50L);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void delayedReplayIsRejectedWhenSeenInPaymentOrAuditLog(boolean linkedToPayment) {
        long oldTs = Instant.now().getEpochSecond() - 720L;
        String rawBody = buildSepayJson(9013L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26013");
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, oldTs, rawBody);

        when(paymentRepository.findByProviderTransactionId("9013"))
                .thenReturn(linkedToPayment ? Optional.of(pendingPayment) : Optional.empty());
        if (!linkedToPayment) {
            when(webhookLogRepository.existsByProviderAndProviderTransactionIdAndAuthenticatedTrue("SEPAY", "9013"))
                    .thenReturn(true);
        }

        WebhookProcessResponse res = webhookService.handleSepayWebhook(
                rawBody, signature, String.valueOf(oldTs)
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

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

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

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.DUPLICATE);
        verify(webhookLogRepository, never()).existsByProviderAndProviderTransactionIdAndAuthenticatedTrue("SEPAY", "9003");
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void missingOrNonExistentPaymentCodeRecordedAsAnomalyWithoutActivating() {
        when(paymentRepository.findByProviderTransactionId("9004")).thenReturn(Optional.empty());
        when(paymentRepository.findMembershipIdByPaymentCode("GYMNOTEXIST1234")).thenReturn(Optional.empty());

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9004L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "CK GYMNOTEXIST1234", "FT26004");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.PAYMENT_NOT_FOUND);
        verify(membershipService, never()).activateMembership(any());
        verify(webhookLogRepository).save(any());
    }

    @Test
    void wrongAmountMarksPaymentReviewRequiredAndDoesNotActivateMembership() {
        when(paymentRepository.findByProviderTransactionId("9005")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9005L, "MBBank", SYNTHETIC_MB_ACC, "in", 1000000L, "CK GYMABC123456789", "FT26005");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.AMOUNT_MISMATCH);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
        assertThat(pendingPayment.getReceivedAmount()).isEqualTo(1000000L);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void wrongBankAccountDoesNotActivateMembershipAndMasksAccountInAuditMessage() {
        when(paymentRepository.findByProviderTransactionId("9006")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String wrongAcc = "000000000999";
        String rawBody = buildSepayJson(9006L, "MBBank", wrongAcc, "in", 2400000L, "GYMABC123456789", "FT26006");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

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
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9007L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26007");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.REVIEW_REQUIRED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
        verify(membershipService, never()).activateMembership(any());
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = {"SUCCESS", "REFUND_PENDING", "REFUNDED"})
    void alreadySucceededPaymentIsNeverProcessedOrActivatedAgain(PaymentStatus status) {
        pendingPayment.setStatus(status);
        pendingPayment.setBankReferenceCode("FT26008");
        pendingPayment.setProviderTransactionId("8888");

        when(paymentRepository.findByProviderTransactionId("9008")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9008L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26008");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.DUPLICATE);
        assertThat(pendingPayment.getProviderTransactionId()).isEqualTo("8888");
        assertThat(pendingPayment.getStatus()).isEqualTo(status);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void secondTransferWithNewReferenceNeedsReviewAndCannotReplaceReceipt() {
        pendingPayment.setStatus(PaymentStatus.SUCCESS);
        pendingPayment.setProviderTransactionId("8888");
        pendingPayment.setBankReferenceCode("ORIGINAL");
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);
        long ts = Instant.now().getEpochSecond();
        String json = buildSepayJson(9008L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L,
                "MB GYMABC123456789", "SECOND");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, json);
        var response = webhookService.handleSepayWebhook(json, sig, String.valueOf(ts));
        assertThat(response.result()).isEqualTo(WebhookResult.REVIEW_REQUIRED);
        assertThat(pendingPayment.getBankReferenceCode()).isEqualTo("ORIGINAL");
        assertThat(pendingPayment.getProviderTransactionId()).isEqualTo("8888");
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void lateWebhookAfterMembershipCancelledMarksReviewRequiredWithBankDetailsAndDoesNotActivate() {
        pendingPayment.getMembership().setStatus(MembershipStatus.CANCELLED);

        when(paymentRepository.findByProviderTransactionId("9009")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9009L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26009");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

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
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = buildSepayJson(9014L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, "MB GYMABC123456789", "FT26014");
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse first = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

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
        WebhookProcessResponse retry = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));
        assertThat(retry.success()).isTrue();
        assertThat(retry.result()).isEqualTo(WebhookResult.DUPLICATE);
        verify(paymentRepository, times(1)).save(pendingPayment);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void validHmacWebhookOnFormattedRawBodyMarksSuccessAndActivatesMembership() {
        when(paymentRepository.findByProviderTransactionId("9010")).thenReturn(Optional.empty());
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBody = """
                {
                  "id": 9010,
                  "gateway": "MBBank",
                  "transactionDate": "%s",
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
                """.formatted(SepayReconciliationService.BANK_TIME.format(LocalDateTime.now()), SYNTHETIC_MB_ACC);
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBody);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBody, sig, String.valueOf(ts));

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
        stubPaymentLockSequence("GYMABC123456789", pendingPayment);

        long ts = Instant.now().getEpochSecond();
        String rawBodyWithExtraFields = """
                {
                  "id": 9011,
                  "gateway": "MBBank",
                  "transactionDate": "%s",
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
                """.formatted(SepayReconciliationService.BANK_TIME.format(LocalDateTime.now()), SYNTHETIC_MB_ACC);
        String sig = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, rawBodyWithExtraFields);

        WebhookProcessResponse res = webhookService.handleSepayWebhook(rawBodyWithExtraFields, sig, String.valueOf(ts));

        assertThat(res.success()).isTrue();
        assertThat(res.result()).isEqualTo(WebhookResult.PROCESSED);
        assertThat(res.paymentCode()).isEqualTo("GYMABC123456789");
        verify(membershipService).activateMembership(50L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2400001", "2399999", "2400000.01", "18446744073711951616"})
    void apiRequiresExactVnd(String amount) {
        stubPaymentLockSequence(pendingPayment.getPaymentCode(), pendingPayment);
        assertThat(webhookService.processSepayApiTransfer(apiTransfer(SYNTHETIC_MB_ACC, amount, LocalDateTime.now())))
                .isEqualTo(WebhookResult.AMOUNT_MISMATCH);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void webhookRequiresTheConfiguredBankAndBothAccountNumbersWhenUsingAVirtualAccount() {
        pendingPayment.setBankAccountNo("VA123");
        var service = webhookService(SepayProperties.Mode.TEST, true, "VA123");
        String code = pendingPayment.getPaymentCode();
        stubPaymentLockSequence(code, pendingPayment);
        String valid = buildSepayJson(9123L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L, code, "VA-REF")
                .replace("\"subAccount\":\"\"", "\"subAccount\":\"VA123\"");
        long ts = Instant.now().getEpochSecond();
        for (String invalid : java.util.List.of(valid.replace("MBBank", "OtherBank"),
                valid.replace(SYNTHETIC_MB_ACC, "999999"), valid.replace("VA123", ""), valid.replace("VA123", "VA999"))) {
            String signed = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, invalid);
            assertThat(service.handleSepayWebhook(invalid, signed, String.valueOf(ts)).result())
                    .isEqualTo(WebhookResult.ACCOUNT_MISMATCH);
        }
        verify(membershipService, never()).activateMembership(any());
        String signed = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, ts, valid);
        assertThat(service.handleSepayWebhook(valid, signed, String.valueOf(ts)).result()).isEqualTo(WebhookResult.PROCESSED);
        verify(membershipService).activateMembership(50L);
    }

    @Test
    void missingAccountFailsClosedForWebhookAndApi() {
        stubPaymentLockSequence(pendingPayment.getPaymentCode(), pendingPayment);
        String body = buildSepayJson(123L, "MBBank", "", "in", 2400000L, pendingPayment.getPaymentCode(), "REF");
        long now = Instant.now().getEpochSecond();
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, now, body);
        assertThat(webhookService.handleSepayWebhook(body, signature, String.valueOf(now)).result())
                .isEqualTo(WebhookResult.ACCOUNT_MISMATCH);
        assertThat(webhookService.processSepayApiTransfer(apiTransfer(null, "2400000", LocalDateTime.now())))
                .isEqualTo(WebhookResult.ACCOUNT_MISMATCH);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void apiRejectsPreOrderTransferAndReviewsExpiredPendingPayment() {
        stubPaymentLockSequence(pendingPayment.getPaymentCode(), pendingPayment);
        assertThat(webhookService.processSepayApiTransfer(
                apiTransfer(SYNTHETIC_MB_ACC, "2400000", pendingPayment.getCreatedAt().minusSeconds(2)))).isEqualTo(WebhookResult.IGNORED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        pendingPayment.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        webhookService.processSepayApiTransfer(apiTransfer(SYNTHETIC_MB_ACC, "2400000", LocalDateTime.now()));
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void differentProviderIdCannotReuseBankReferenceFromAnotherOrder() {
        stubPaymentLockSequence(pendingPayment.getPaymentCode(), pendingPayment);
        when(paymentRepository.existsByBankAccountNoAndBankReferenceCodeAndIdNot(SYNTHETIC_MB_ACC, "REF", 100L))
                .thenReturn(true);
        webhookService.processSepayApiTransfer(apiTransfer(SYNTHETIC_MB_ACC, "2400000", LocalDateTime.now()));
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void rejectsAmbiguousTransferReferences() {
        assertThat(PaymentWebhookService.extractPaymentCode("GYMABC123456789", "CK GYMDEF123456789")).isNull();
        assertThat(PaymentWebhookService.extractPaymentCode("GYMABC123456789 GYMDEF123456789")).isNull();
        assertThat(PaymentWebhookService.extractPaymentCode("GYMABC123456789", "CK GYM-ABC 123456 789"))
                .isEqualTo("GYMABC123456789");
    }

    @Test
    void apiAndWebhookForSameOrderActivateOnceDespiteDifferentProviderIds() {
        stubPaymentLockSequence(pendingPayment.getPaymentCode(), pendingPayment);
        var transfer = apiTransfer(SYNTHETIC_MB_ACC, "2400000.00", LocalDateTime.now());
        assertThat(webhookService.processSepayApiTransfer(transfer)).isEqualTo(WebhookResult.PROCESSED);
        assertThat(pendingPayment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        String body = buildSepayJson(123L, "MBBank", SYNTHETIC_MB_ACC, "in", 2400000L,
                pendingPayment.getPaymentCode(), transfer.referenceCode());
        long now = Instant.now().getEpochSecond();
        String signature = PaymentWebhookService.computeSepaySignature(TEST_HMAC_SECRET, now, body);
        assertThat(webhookService.handleSepayWebhook(body, signature, String.valueOf(now)).result())
                .isEqualTo(WebhookResult.DUPLICATE);
        verify(membershipService, times(1)).activateMembership(50L);
    }

    @Test
    void differentOrderPriceDoesNotActivateEvenWhenTransferMatchesQr() {
        stubPaymentLockSequence(pendingPayment.getPaymentCode(), pendingPayment);
        pendingPayment.getMembership().setPriceAtPurchase(BigDecimal.valueOf(2500000L));
        var transfer = apiTransfer(SYNTHETIC_MB_ACC, "2400000", LocalDateTime.now());
        assertThat(webhookService.processSepayApiTransfer(transfer)).isEqualTo(WebhookResult.REVIEW_REQUIRED);
        assertThat(pendingPayment.getPaidAt()).isNull();
        assertThat(pendingPayment.getReceivedAmount()).isEqualTo(2400000L);
        verify(membershipService, never()).activateMembership(any());
    }

    @Test
    void onTimeTransferIsPaidAtBankTimeEvenAfterQrExpires() {
        stubPaymentLockSequence(pendingPayment.getPaymentCode(), pendingPayment);
        pendingPayment.setExpiresAt(LocalDateTime.now().minusMinutes(5));
        pendingPayment.setStatus(PaymentStatus.EXPIRED);
        LocalDateTime bankTime = LocalDateTime.now().minusMinutes(10);
        var transfer = apiTransfer(SYNTHETIC_MB_ACC, "2400000", bankTime);
        assertThat(webhookService.processSepayApiTransfer(transfer)).isEqualTo(WebhookResult.PROCESSED);
        assertThat(pendingPayment.getPaidAt()).isEqualTo(bankTime);
        assertThat(webhookService.processSepayApiTransfer(transfer)).isEqualTo(WebhookResult.DUPLICATE);
        verify(membershipService, times(1)).activateMembership(50L);
    }

    @Test
    void bankMinuteMatchesOnlyTheMinuteOfIssueWithReference() {
        stubPaymentLockSequence(pendingPayment.getPaymentCode(), pendingPayment);
        var issued = LocalDateTime.now().minusMinutes(3).withSecond(32).withNano(0);
        pendingPayment.setCreatedAt(issued);
        var previous = apiTransfer(SYNTHETIC_MB_ACC, "2400000", issued.minusMinutes(1).withSecond(0));
        assertThat(webhookService.processSepayApiTransfer(previous)).isEqualTo(WebhookResult.IGNORED);
        var same = apiTransfer(SYNTHETIC_MB_ACC, "2400000", issued.withSecond(0));
        assertThat(webhookService.processSepayApiTransfer(same)).isEqualTo(WebhookResult.PROCESSED);
        verify(membershipService).activateMembership(50L);
    }

    @Test
    void lockedMemberKeepsReceiptForReviewWithoutStartingThePass() {
        stubPaymentLockSequence(pendingPayment.getPaymentCode(), pendingPayment);
        pendingPayment.getMembership().getMember().getUser().setStatus(UserStatus.LOCKED);
        var transfer = apiTransfer(SYNTHETIC_MB_ACC, "2400000", LocalDateTime.now());
        assertThat(webhookService.processSepayApiTransfer(transfer)).isEqualTo(WebhookResult.REVIEW_REQUIRED);
        assertThat(pendingPayment.getReceivedAmount()).isEqualTo(2400000L);
        assertThat(pendingPayment.getPaidAt()).isNull();
        verify(membershipService, never()).activateMembership(any());
    }

    private PaymentWebhookService.IncomingTransfer apiTransfer(String account, String amount, LocalDateTime time) {
        return new PaymentWebhookService.IncomingTransfer("tx-api", pendingPayment.getPaymentCode(), account, null,
                new BigDecimal(amount), "REF", time, "{}");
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
                {"id":%d,"gateway":"%s","transactionDate":"%s","accountNumber":"%s","subAccount":"","code":null,"content":"%s","transferType":"%s","description":"%s","transferAmount":%d,"accumulated":10000000,"referenceCode":"%s"}"""
                .formatted(id, gateway, SepayReconciliationService.BANK_TIME.format(LocalDateTime.now()), accountNumber, content, transferType, content, transferAmount, referenceCode);
    }
}
