package com.gymmanagement.service.payment;

import com.gymmanagement.config.payment.SepayProperties;
import com.gymmanagement.config.payment.SepayReconciliationProperties;
import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.payment.CreateDirectPaymentRequest;
import com.gymmanagement.dto.request.payment.CreateQrPaymentRequest;
import com.gymmanagement.dto.response.payment.PaymentResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.payment.Payment;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
import com.gymmanagement.enums.payment.WebhookResult;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.scheduler.PaymentExpiryScheduler;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.service.training.ActivityService;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import org.springframework.web.client.RestClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.mock.env.MockEnvironment;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;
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
import static org.mockito.Mockito.never;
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

    @Mock private SepayReconciliationService reconciliationService;
    @Spy private Clock clock = Clock.system(DEFAULT_APP_ZONE);

    @InjectMocks
    private PaymentService paymentService;

    private User memberUser;
    private User otherMemberUser;
    private User employeeUser;
    private Membership pendingMembership;

    @Test
    void sepayModeSelectsOneDatabaseAndOneSigningSecretAcrossProfiles() {
        for (String profile : List.of("dev", "prod", "live")) {
            var test = settings(profile, "TEST");
            assertThat(test.getProperty("spring.datasource.url")).isEqualTo("sandbox-db");
            var live = settings(profile, "LIVE");
            assertThat(live.getProperty("spring.datasource.url")).isEqualTo("live-db");
            assertThat(live.getProperty("gym.sepay.account")).isEqualTo(SYNTHETIC_MB_ACC);
            assertThat(live.getProperty("app.gemini.api-key")).isEqualTo("shared-test-key");
        }
        assertThat(settings("unknown", "TEST").getProperty("spring.datasource.url")).isNull();
        var test = sepay(SepayProperties.Mode.TEST);
        var live = sepay(SepayProperties.Mode.LIVE);
        assertThat(test.webhookSecret()).isEqualTo("test-signing-key");
        assertThat(live.webhookSecret()).isEqualTo("live-signing-key");
        assertThat(test.toString()).doesNotContain("signing-key", SYNTHETIC_MB_ACC);
        var env = new MockEnvironment().withProperty("GYM_SEPAY_TEST_API_TOKEN", "sandbox-token")
                .withProperty("GYM_SEPAY_LIVE_API_TOKEN", "live-token");
        assertThat(new SepayReconciliationProperties(test, env).enabled()).isFalse();
        env.setProperty("GYM_SEPAY_RECONCILIATION_ENABLED", "true");
        var sandbox = new SepayReconciliationProperties(test, env);
        assertThat(sandbox.apiBaseUrl()).isEqualTo("https://userapi-sandbox.sepay.vn/v2");
        assertThat(sandbox.apiToken()).isEqualTo("sandbox-token");
        assertThat(new SepayReconciliationProperties(live, env).apiToken()).isEqualTo("live-token");
    }

    private MockEnvironment settings(String profile, String mode) {
        var env = new MockEnvironment()
                .withProperty("spring.config.location", "classpath:/application.properties")
                .withProperty("DB_URL", "live-db")
                .withProperty("GYM_TEST_DB_URL", "sandbox-db")
                .withProperty("GYM_SEPAY_MODE", mode)
                .withProperty("GEMINI_API_KEY", "shared-test-key")
                .withProperty("GYM_SEPAY_ACCOUNT", SYNTHETIC_MB_ACC);
        ConfigDataEnvironmentPostProcessor.applyTo(env, null, null, profile);
        return env;
    }

    private SepayProperties sepay(SepayProperties.Mode mode) {
        return new SepayProperties(mode, true, "MBBank", SYNTHETIC_MB_ACC, "", "test-signing-key", "live-signing-key");
    }

    @Test
    void rejectsMissingOrSharedWebhookKeys() {
        for (String key : List.of("", "your-hmac-key", "same-key", " key ")) {
            assertThatThrownBy(() -> new SepayProperties(SepayProperties.Mode.TEST, true, "MBBank",
                    SYNTHETIC_MB_ACC, "", key, "same-key")).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void startupRejectsOverlappingPaymentDatabasesBeforeOpeningSqlConnections() {
        var app = new org.springframework.boot.SpringApplication(PaymentServiceTest.class);
        app.setWebApplicationType(org.springframework.boot.WebApplicationType.NONE);
        app.setBannerMode(org.springframework.boot.Banner.Mode.OFF);
        assertThatThrownBy(() -> {
            try (var ignored = app.run("--gym.sepay.mode=TEST",
                    "--spring.datasource.url=jdbc:sqlserver://127.0.0.1:1;databaseName=Gym;encrypt=true",
                    "--gym.db.LIVE=jdbc:sqlserver://127.0.0.1:1;database=gym;encrypt=false")) {
                throw new AssertionError("Expected an isolated database for each mode");
            }
        }).isInstanceOf(IllegalStateException.class).hasMessageContaining("GYM_TEST_DB_URL");
    }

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
        assertThat(res.bankAccountName()).isNull();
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
        VietQrService qrSvc = new VietQrService(sepay(SepayProperties.Mode.LIVE));
        String qrUrl = qrSvc.buildQrImageUrl(4900000L, "GYM7K8M9P2Q3R4S");

        assertThat(qrUrl).isEqualTo(
                "https://vietqr.app/img?acc=" + SYNTHETIC_MB_ACC + "&bank=MBBank&amount=4900000&des=GYM7K8M9P2Q3R4S&template=compact");

        for (String account : List.of("", "your-mb-bank-account-number")) {
            assertThatThrownBy(() -> new SepayProperties(SepayProperties.Mode.LIVE, true, "MBBank",
                    account, "", "", "live-key")).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("GYM_SEPAY_ACCOUNT");
        }
        var va = new VietQrService(new SepayProperties(SepayProperties.Mode.LIVE, true, "970422",
                "0000 0000 0123", "VA123", "", "live-key"));
        assertThat(va.getConfiguredBankCode()).isEqualTo("MBBank");
        assertThat(va.getConfiguredAccountNo()).isEqualTo("VA123");
        assertThat(va.buildQrImageUrl(1000L, "GYM123456789012")).contains("acc=VA123&bank=MBBank");
    }

    @Test
    void testModeNeverGeneratesOrReturnsStoredBankQrAndDisabledSePayRejectsNewPayments() {
        var testQr = new VietQrService(sepay(SepayProperties.Mode.TEST));
        assertThat(testQr.buildQrImageUrl(1000L, "GYM123456789012")).isNull();
        var off = new VietQrService(new SepayProperties(SepayProperties.Mode.TEST, false, "MBBank", "", "", "", ""));
        assertThatThrownBy(() -> off.buildQrImageUrl(1000L, "GYM123456789012"))
                .isInstanceOf(BadRequestException.class);
        setPrincipal(memberUser);
        Payment pending = new Payment();
        pending.setStatus(PaymentStatus.PENDING);
        pending.setMethod(PaymentMethod.MB_BANK);
        pending.setMember(pendingMembership.getMember());
        pending.setMembership(pendingMembership);
        pending.setQrCodeUrl("https://vietqr.app/img?acc=stored");
        when(paymentRepository.findByIdWithDetails(100L)).thenReturn(Optional.of(pending));
        var reconciliation = mock(SepayReconciliationService.class);
        for (var qr : List.of(testQr, off)) {
            var service = new PaymentService(paymentRepository, membershipRepository, memberRepository, qr,
                    reconciliation, clock);
            assertThat(service.getPaymentById(100L).qrImageUrl()).isNull();
        }
        verify(reconciliation, never()).checkAndConfirmPendingPayment(pending);
    }

    @Test
    void paymentServiceUsesConfiguredClockAndStartupSchedulerHandlesErrorsSafely() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-05T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        PaymentService clockAwareService = new PaymentService(
                paymentRepository, membershipRepository, memberRepository, vietQrService, reconciliationService, fixedClock
        );

        LocalDateTime expectedNow = LocalDateTime.of(2026, 12, 5, 10, 0);
        when(paymentRepository.expireOverduePayments(expectedNow)).thenReturn(2);
        assertThat(clockAwareService.expireOverduePayments()).isEqualTo(2);

        PaymentService mockPaySvc = mock(PaymentService.class);
        ActivityService activity = mock(ActivityService.class);
        PaymentExpiryScheduler scheduler = new PaymentExpiryScheduler(mockPaySvc, activity);
        when(mockPaySvc.expireOverduePayments()).thenReturn(1);
        assertThatCode(scheduler::expireOverduePayments).doesNotThrowAnyException();
        verify(mockPaySvc).expireOverduePayments();
        verify(activity).changed();

        doThrow(new RuntimeException("Transient DB error")).when(mockPaySvc).expireOverduePayments();
        assertThatCode(scheduler::expireOverduePayments).doesNotThrowAnyException();
    }

    @Test
    void reconciliationServiceStaysDisabledWithoutValidApiToken() {
        PaymentWebhookService webhook = mock(PaymentWebhookService.class);
        SepayReconciliationService disabledByFlag = new SepayReconciliationService(
                new SepayReconciliationProperties(false, "https://userapi.sepay.vn/v2", "token", "", 120), webhook);
        assertThat(disabledByFlag.isConfiguredAndEnabled()).isFalse();

        SepayReconciliationService disabledByMissingToken = new SepayReconciliationService(
                new SepayReconciliationProperties(true, "https://userapi.sepay.vn/v2", "", "", 120), webhook);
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
    void pendingQrIsHiddenWhileBankEvidenceNeedsReview() {
        when(vietQrService.canDisplayQr()).thenReturn(true);
        setPrincipal(memberUser);
        Payment payment = new Payment();
        payment.setId(100L);
        payment.setMember(pendingMembership.getMember());
        payment.setMembership(pendingMembership);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setMethod(PaymentMethod.MB_BANK);
        payment.setQrCodeUrl("https://example.org/qr");
        when(paymentRepository.findByIdWithDetails(100L)).thenReturn(Optional.of(payment));

        assertThat(paymentService.getPaymentById(100L).qrImageUrl()).isEqualTo(payment.getQrCodeUrl());
        payment.setReviewLogCount(1);
        var disputed = paymentService.getPaymentById(100L);
        assertThat(disputed.needsReview()).isTrue();
        assertThat(disputed.qrImageUrl()).isNull();
        assertThat(payment.getQrCodeUrl()).isNotNull();

        payment.setReviewLogCount(0);
        pendingMembership.setOrderExpiresAt(LocalDateTime.of(2000, 1, 1, 0, 0));
        assertThat(paymentService.getPaymentById(100L).qrImageUrl()).isNull();
    }

    @Test
    void cannotCancelPendingPaymentWithUnresolvedBankNotification() {
        setPrincipal(memberUser);
        Payment payment = new Payment();
        payment.setId(100L);
        payment.setMember(pendingMembership.getMember());
        payment.setMembership(pendingMembership);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setReviewLogCount(1);
        when(paymentRepository.findMembershipIdById(100L)).thenReturn(Optional.of(50L));
        when(membershipRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(pendingMembership));
        when(paymentRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(payment));
        assertThatThrownBy(() -> paymentService.cancelPayment(100L, new CancelRequest("Cancel")))
                .isInstanceOf(ConflictException.class);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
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

        PaymentResponse res = paymentService.cancelPayment(100L, new CancelRequest("Đổi phương thức"));
        assertThat(res.status()).isEqualTo(PaymentStatus.FAILED);

        InOrder lockOrder = inOrder(membershipRepository, paymentRepository);
        lockOrder.verify(membershipRepository).findByIdForUpdate(50L);
        lockOrder.verify(paymentRepository).findByIdForUpdate(100L);
    }

    @Test
    void statusCheckSeesSettlementByAnotherWorkerEvenWhenApiSearchReturnsNothing() {
        setPrincipal(memberUser);
        var reconciliation = mock(SepayReconciliationService.class);
        when(reconciliation.isConfiguredAndEnabled()).thenReturn(true);
        var service = new PaymentService(paymentRepository, membershipRepository, memberRepository,
                vietQrService, reconciliation, clock);
        var pending = new Payment();
        pending.setMember(pendingMembership.getMember());
        pending.setStatus(PaymentStatus.PENDING);
        var settled = new Payment();
        settled.setMember(pendingMembership.getMember());
        settled.setMembership(pendingMembership);
        settled.setStatus(PaymentStatus.SUCCESS);
        when(paymentRepository.findByIdWithDetails(100L)).thenReturn(Optional.of(pending)).thenReturn(Optional.of(settled));

        assertThat(service.getPaymentById(100L).status()).isEqualTo(PaymentStatus.SUCCESS);
        verify(reconciliation).checkAndConfirmPendingPayment(pending);
    }

    @Test
    void getPaymentByIdActivelyPollsSepayApiV2WithFallbackAndConfirmsSuccess() throws Exception {
        setPrincipal(memberUser);

        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        String baseUrl = "https://sepay.test/v2";
        var requestedQueries = new ArrayList<String>();
        var authHeaders = new ArrayList<String>();

        server.expect(ExpectedCount.twice(), request ->
                assertThat(request.getURI().getPath()).isEqualTo("/v2/transactions")).andRespond(request -> {
            String query = request.getURI().getQuery();
            requestedQueries.add(query);
            authHeaders.add(request.getHeaders().getFirst("Authorization"));
            String json;
            if (query != null && query.contains("q=")) {
                // Giả lập lần 1 tìm theo q không ra do ngân hàng chèn khoảng trắng/gạch ngang vào nội dung CK
                json = "{\"status\":\"success\",\"data\":[]}";
            } else {
                json = """
                        {
                          "status": "success",
                          "data": [
                            {
                              "id": "889911",
                              "account_number": "000000000123",
                              "va": null,
                              "transfer_type": "in",
                              "amount_in": 2400000,
                              "transaction_content": "MBVCB.12345 GYM-ABC 123456 789 CT tu NGUYEN VAN A",
                              "reference_number": "FT26342001",
                              "transaction_date": "2026-12-08 09:20:00"
                            }
                          ]
                        }
                        """;
            }
            return MockRestResponseCreators.withSuccess(json, MediaType.APPLICATION_JSON).createResponse(request);
        });

        Payment payment = new Payment();
        payment.setId(100L);
        payment.setPaymentCode("GYMABC123456789");
        payment.setTransferContent("GYMABC123456789");
        payment.setBankAccountNo(SYNTHETIC_MB_ACC);
        payment.setAmount(2400000L);
        payment.setMethod(PaymentMethod.MB_BANK);
        payment.setStatus(PaymentStatus.PENDING);
        payment.setMember(pendingMembership.getMember());
        payment.setMembership(pendingMembership);
        payment.setGymPackage(pendingMembership.getGymPackage());

        PaymentWebhookService webhookSvc = mock(PaymentWebhookService.class);
        when(webhookSvc.processSepayApiTransfer(any())).thenAnswer(inv -> {
            PaymentWebhookService.IncomingTransfer transfer = inv.getArgument(0);
            assertThat(transfer.txId()).isEqualTo("889911");
            assertThat(transfer.paymentCode()).isEqualTo(payment.getPaymentCode());
            assertThat(transfer.accountNumber()).isEqualTo(SYNTHETIC_MB_ACC);
            assertThat(transfer.transferAmount()).isEqualByComparingTo("2400000");
            assertThat(transfer.referenceCode()).isEqualTo("FT26342001");
            assertThat(transfer.transactionTime()).isEqualTo("2026-12-08T09:20:00");
            payment.setStatus(PaymentStatus.SUCCESS);
            pendingMembership.setStatus(MembershipStatus.ACTIVE);
            return WebhookResult.PROCESSED;
        });

        SepayReconciliationService reconSvc = new SepayReconciliationService(
                new SepayReconciliationProperties(true, baseUrl, "test-sepay-bearer-token", "", 120),
                webhookSvc, builder.build()
        );

        PaymentService svc = new PaymentService(
                paymentRepository, membershipRepository, memberRepository, vietQrService, reconSvc, clock
        );
        when(paymentRepository.findByIdWithDetails(100L)).thenReturn(Optional.of(payment));

        PaymentResponse res = svc.getPaymentById(100L);

        assertThat(res.status()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(res.membershipStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(authHeaders).containsOnly("Bearer test-sepay-bearer-token");
        assertThat(requestedQueries).hasSize(2);
        assertThat(requestedQueries.get(0)).contains("q=GYMABC123456789").contains("transfer_type=in");
        assertThat(requestedQueries.get(1)).contains("per_page=20").contains("transfer_type=in");
        server.verify();
    }

    @Test
    void scheduledReconciliationReadsAllPagesAndSkipsInvalidTransfers() throws Exception {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        String baseUrl = "https://sepay.test/v2";
        var queries = new ArrayList<String>();
        server.expect(ExpectedCount.twice(), request ->
                assertThat(request.getURI().getPath()).isEqualTo("/v2/transactions")).andRespond(request -> {
            queries.add(request.getURI().getQuery());
            String rows = queries.size() == 1
                    ? """
                      {"id":"out","transfer_type":"out","code":"GYMABC123456789"},
                      {"id":"bad","transfer_type":"in","code":"GYMABC123456789","amount_in":"invalid"}
                      """
                    : """
                      {"id":"ok","transfer_type":"in","code":"GYMABC123456789","amount_in":2400000,
                       "account_number":"000000000123","transaction_date":"2026-12-08 09:20:00"}
                      """;
            String response = """
                    {"status":"success","meta":{"pagination":{"last_page":2}},"data":[%s]}
                    """.formatted(rows);
            return MockRestResponseCreators.withSuccess(response, MediaType.APPLICATION_JSON).createResponse(request);
        });

        PaymentWebhookService webhook = mock(PaymentWebhookService.class);
        var reconciliation = new SepayReconciliationService(
                new SepayReconciliationProperties(true, baseUrl, "test-token", "bank-id", 120),
                webhook, builder.build());
        reconciliation.runScheduledReconciliationIfEnabled();
        assertThat(queries).hasSize(2);
        assertThat(queries.getFirst()).contains("transaction_date_from=", "transaction_date_to=", "bank_account_id=bank-id");
        assertThat(queries.getLast()).contains("&page=2");
        var transfer = org.mockito.ArgumentCaptor.forClass(PaymentWebhookService.IncomingTransfer.class);
        verify(webhook).processSepayApiTransfer(transfer.capture());
        assertThat(transfer.getValue().txId()).isEqualTo("ok");
        server.verify();
    }

    private void setPrincipal(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }
}
