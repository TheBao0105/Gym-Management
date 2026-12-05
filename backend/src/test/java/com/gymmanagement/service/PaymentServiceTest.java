package com.gymmanagement.service;

import com.gymmanagement.config.MbBankProperties;
import com.gymmanagement.config.SepayReconciliationProperties;
import com.gymmanagement.dto.request.CancelPaymentRequest;
import com.gymmanagement.dto.request.CreateDirectPaymentRequest;
import com.gymmanagement.dto.request.CreateQrPaymentRequest;
import com.gymmanagement.dto.request.RefundPaymentRequest;
import com.gymmanagement.dto.response.PaymentResponse;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.MembershipStatus;
import com.gymmanagement.enums.PackageStatus;
import com.gymmanagement.enums.PaymentMethod;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.PaymentRepository;
import com.gymmanagement.scheduler.PaymentExpiryScheduler;
import com.gymmanagement.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final String SYNTHETIC_MB_ACC = "000000000123";

    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private MembershipRepository membershipRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private VietQrService vietQrService;

    @InjectMocks
    private PaymentService paymentService;

    private User memberUser;
    private User otherMemberUser;
    private User employeeUser;
    private Membership pendingMembership;

    @BeforeEach
    void setUp() {
        memberUser = new User();
        memberUser.setId(3L);
        memberUser.setEmail("m@apex.gym");
        memberUser.setPasswordHash("h");
        memberUser.setFullName("Minh Tâm");
        memberUser.setRole(Role.MEMBER);
        memberUser.setStatus(UserStatus.ACTIVE);

        otherMemberUser = new User();
        otherMemberUser.setId(4L);
        otherMemberUser.setEmail("other@apex.gym");
        otherMemberUser.setPasswordHash("h");
        otherMemberUser.setFullName("Other");
        otherMemberUser.setRole(Role.MEMBER);
        otherMemberUser.setStatus(UserStatus.ACTIVE);

        employeeUser = new User();
        employeeUser.setId(2L);
        employeeUser.setEmail("emp@apex.gym");
        employeeUser.setPasswordHash("h");
        employeeUser.setFullName("Staff");
        employeeUser.setRole(Role.EMPLOYEE);
        employeeUser.setStatus(UserStatus.ACTIVE);

        Member member = new Member();
        member.setId(10L);
        member.setUser(memberUser);
        member.setMemberCode("APX-01");

        GymPackage pkg = new GymPackage();
        pkg.setId(7L);
        pkg.setCode("FIT-03M");
        pkg.setName("Standard 3M");
        pkg.setPrice(new BigDecimal("2400000"));
        pkg.setStatus(PackageStatus.ACTIVE);

        pendingMembership = new Membership();
        pendingMembership.setId(50L);
        pendingMembership.setMember(member);
        pendingMembership.setGymPackage(pkg);
        pendingMembership.setPackageName("Standard 3M");
        pendingMembership.setPriceAtPurchase(new BigDecimal("2400000"));
        pendingMembership.setStatus(MembershipStatus.PENDING);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createQrPaymentSuccessWithMbBankAndBackendCalculatedAmount() {
        setPrincipal(memberUser);
        when(membershipRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(pendingMembership));
        when(paymentRepository.existsByMembershipIdAndStatusIn(eq(50L), anyList())).thenReturn(false);
        when(vietQrService.getConfiguredBankCode()).thenReturn("MBBank");
        when(vietQrService.getConfiguredAccountNo()).thenReturn(SYNTHETIC_MB_ACC);
        when(vietQrService.getConfiguredAccountName()).thenReturn("SYNTHETIC TEST HOLDER");
        when(vietQrService.getExpiresMinutes()).thenReturn(15);
        when(paymentRepository.existsByPaymentCode(anyString())).thenReturn(false);
        when(paymentRepository.existsByTransferContentAndStatus(anyString(), eq(PaymentStatus.PENDING))).thenReturn(false);
        when(vietQrService.buildQrImageUrl(eq(2400000L), anyString()))
                .thenAnswer(inv -> "https://vietqr.app/img?acc=" + SYNTHETIC_MB_ACC + "&bank=MBBank&amount=2400000&des=" + inv.getArgument(1));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> {
            Payment p = inv.getArgument(0);
            p.setId(100L);
            return p;
        });

        PaymentResponse res = paymentService.createQrPayment(new CreateQrPaymentRequest(50L, "Thanh toán gói 3M"));

        assertThat(res.id()).isEqualTo(100L);
        assertThat(res.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(res.method()).isEqualTo(PaymentMethod.MB_BANK);
        assertThat(res.amount()).isEqualTo(2400000L);
        assertThat(res.packageId()).isEqualTo(7L);
        assertThat(res.bankCode()).isEqualTo("MBBank");
        assertThat(res.bankAccountNo()).isEqualTo(SYNTHETIC_MB_ACC);
        assertThat(res.bankAccountName()).isEqualTo("SYNTHETIC TEST HOLDER");
        assertThat(res.paymentCode()).startsWith("GYM").hasSize(15);
        assertThat(res.transferContent()).isEqualTo(res.paymentCode());
        assertThat(res.qrImageUrl())
                .startsWith("https://vietqr.app/img?")
                .contains("acc=" + SYNTHETIC_MB_ACC)
                .contains("bank=MBBank")
                .contains("amount=2400000")
                .contains("des=" + res.paymentCode());
        assertThat(res.expiresAt()).isNotNull();
    }

    @Test
    void vietQrServiceBuildsOfficialSepayDynamicQrUrlOfflineAndRejectsMissingAccount() {
        VietQrService qrSvc = new VietQrService(new MbBankProperties(
                "MB_BANK", SYNTHETIC_MB_ACC, "TEST ACCOUNT NAME", "https://vietqr.app/img", "compact", 15));

        String qrUrl = qrSvc.buildQrImageUrl(4900000L, "GYM7K8M9P2Q3R4S");

        assertThat(qrUrl).isEqualTo(
                "https://vietqr.app/img?acc=" + SYNTHETIC_MB_ACC + "&bank=MBBank&amount=4900000&des=GYM7K8M9P2Q3R4S&template=compact");

        VietQrService unconfiguredSvc = new VietQrService(new MbBankProperties(
                "MBBank", "", "", "https://vietqr.app/img", "compact", 15));
        assertThatThrownBy(() -> unconfiguredSvc.buildQrImageUrl(1000000L, "GYM123456789"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("MB_ACCOUNT_NUMBER");

        // Chấp nhận BIN 970422 chuẩn hóa về MBBank và tự loại bỏ khoảng trắng trong số tài khoản
        VietQrService binConfiguredSvc = new VietQrService(new MbBankProperties(
                "970422", "0000 0000 0123", "GYMPRO HOLDER", "https://vietqr.app/img", "compact", 15));
        assertThat(binConfiguredSvc.getConfiguredBankCode()).isEqualTo("MBBank");
        assertThat(binConfiguredSvc.getConfiguredAccountNo()).isEqualTo("000000000123");
        assertThat(binConfiguredSvc.getConfiguredAccountName()).isEqualTo("GYMPRO HOLDER");

        // Từ chối giá trị placeholder trong .env.example để không sinh QR sai tài khoản
        VietQrService placeholderSvc = new VietQrService(new MbBankProperties(
                "MBBank", "your-mb-bank-account-number", "YOUR MB BANK ACCOUNT NAME", "https://vietqr.app/img", "compact", 15));
        assertThatThrownBy(placeholderSvc::getConfiguredAccountNo)
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("MB_ACCOUNT_NUMBER");
        assertThat(placeholderSvc.getConfiguredAccountName()).isNull();
    }

    @Test
    void paymentServiceUsesConfiguredClockAndStartupSchedulerHandlesErrorsSafely() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-05T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        PaymentService clockAwareService = new PaymentService(
                paymentRepository, membershipRepository, memberRepository, vietQrService, fixedClock
        );

        LocalDateTime expectedNow = LocalDateTime.of(2026, 12, 5, 10, 0);
        when(paymentRepository.expireOverduePayments(expectedNow)).thenReturn(2);
        assertThat(clockAwareService.expireOverduePayments()).isEqualTo(2);

        PaymentService mockPaySvc = mock(PaymentService.class);
        PaymentExpiryScheduler scheduler = new PaymentExpiryScheduler(mockPaySvc);
        when(mockPaySvc.expireOverduePayments()).thenReturn(1);
        assertThatCode(scheduler::expireOverduePaymentsOnStartup).doesNotThrowAnyException();
        verify(mockPaySvc).expireOverduePayments();

        doThrow(new RuntimeException("Transient DB error")).when(mockPaySvc).expireOverduePayments();
        assertThatCode(scheduler::expireOverduePaymentsOnStartup).doesNotThrowAnyException();
    }

    @Test
    void reconciliationServiceStaysDisabledWithoutValidApiToken() {
        SepayReconciliationService disabledByFlag = new SepayReconciliationService(
                new SepayReconciliationProperties(false, "https://userapi.sepay.vn/v2", "token", "", 120));
        assertThat(disabledByFlag.isConfiguredAndEnabled()).isFalse();

        SepayReconciliationService disabledByMissingToken = new SepayReconciliationService(
                new SepayReconciliationProperties(true, "https://userapi.sepay.vn/v2", "", "", 120));
        assertThat(disabledByMissingToken.isConfiguredAndEnabled()).isFalse();
        assertThat(disabledByMissingToken.toString()).doesNotContain("secret");
    }

    @Test
    void createQrPaymentThrowsWhenAlreadyPaidOrPending() {
        setPrincipal(memberUser);
        when(membershipRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(pendingMembership));
        when(paymentRepository.existsByMembershipIdAndStatusIn(eq(50L), anyList())).thenReturn(true);

        assertThatThrownBy(() -> paymentService.createQrPayment(new CreateQrPaymentRequest(50L, null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void memberCannotPayForAnotherMember() {
        setPrincipal(otherMemberUser);
        when(membershipRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(pendingMembership));

        assertThatThrownBy(() -> paymentService.createQrPayment(new CreateQrPaymentRequest(50L, null)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void createDirectCashPaymentIsRejectedBecauseOnlyMbBankAllowed() {
        setPrincipal(employeeUser);

        assertThatThrownBy(() -> paymentService.createDirectPayment(new CreateDirectPaymentRequest(
                50L, PaymentMethod.CASH, true, null, "Thu tiền mặt"
        )))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("MB Bank");
    }

    @Test
    void cancelPendingPaymentMarksFailed() {
        setPrincipal(memberUser);
        Payment payment = new Payment();
        payment.setId(100L);
        payment.setMember(pendingMembership.getMember());
        payment.setMembership(pendingMembership);
        payment.setStatus(PaymentStatus.PENDING);

        when(paymentRepository.findMembershipIdById(100L)).thenReturn(Optional.of(50L));
        when(membershipRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(pendingMembership));
        when(paymentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(payment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse res = paymentService.cancelPayment(100L, new CancelPaymentRequest("Đổi phương thức"));
        assertThat(res.status()).isEqualTo(PaymentStatus.FAILED);

        InOrder lockOrder = inOrder(membershipRepository, paymentRepository);
        lockOrder.verify(membershipRepository).findByIdForUpdate(50L);
        lockOrder.verify(paymentRepository).findByIdForUpdate(100L);
    }

    @Test
    void refundExceedingAmountThrowsBadRequest() {
        Payment payment = new Payment();
        payment.setId(100L);
        payment.setMember(pendingMembership.getMember());
        payment.setMembership(pendingMembership);
        payment.setAmount(2400000L);
        payment.setStatus(PaymentStatus.SUCCESS);

        when(paymentRepository.findMembershipIdById(100L)).thenReturn(Optional.of(50L));
        when(membershipRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(pendingMembership));
        when(paymentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(payment));

        assertThatThrownBy(() -> paymentService.refundPayment(100L, new RefundPaymentRequest(
                new BigDecimal("3000000"), "Sai", false
        ))).isInstanceOf(BadRequestException.class);

        InOrder lockOrder = inOrder(membershipRepository, paymentRepository);
        lockOrder.verify(membershipRepository).findByIdForUpdate(50L);
        lockOrder.verify(paymentRepository).findByIdForUpdate(100L);
    }

    private void setPrincipal(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }
}
