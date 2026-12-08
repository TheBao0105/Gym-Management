package com.gymmanagement;

import com.gymmanagement.controller.PaymentWebhookController;
import com.gymmanagement.dto.request.CreateDirectPaymentRequest;
import com.gymmanagement.dto.request.CreateQrPaymentRequest;
import com.gymmanagement.dto.request.RefundPaymentRequest;
import com.gymmanagement.dto.request.RenewMembershipRequest;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.entity.PaymentWebhookLog;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.MemberStatus;
import com.gymmanagement.enums.MembershipStatus;
import com.gymmanagement.enums.PackageStatus;
import com.gymmanagement.enums.PaymentMethod;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.enums.WebhookResult;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.PackageRepository;
import com.gymmanagement.repository.PaymentRepository;
import com.gymmanagement.repository.PaymentWebhookLogRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.JwtTokenProvider;
import com.gymmanagement.service.PaymentWebhookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
                "app.payment.mb-bank.bank-code=MBBank",
                "app.payment.mb-bank.account-number=000000000123",
                "app.payment.mb-bank.account-name=SYNTHETIC TEST HOLDER",
                "app.payment.mb-bank.qr-base-url=https://vietqr.app/img",
                "app.payment.mb-bank.qr-template=compact",
                "app.payment.mb-bank.expires-minutes=15",
                "app.sepay.webhook-secret=it_test_sepay_hmac_secret_key",
                "app.sepay.timestamp-tolerance-seconds=300",
                "app.sepay.max-retry-window-seconds=2400"
})
class PaymentIntegrationTest {

        private static final String HMAC_SECRET = "it_test_sepay_hmac_secret_key";
        private static final String SYNTHETIC_MB_ACC = "000000000123";

        @Autowired
        private MockMvc mockMvc;
        @Autowired
        private ObjectMapper objectMapper;
        @Autowired
        private UserRepository userRepository;
        @Autowired
        private MemberRepository memberRepository;
        @Autowired
        private PackageRepository packageRepository;
        @Autowired
        private MembershipRepository membershipRepository;
        @Autowired
        private PaymentRepository paymentRepository;
        @Autowired
        private PaymentWebhookLogRepository webhookLogRepository;
        @Autowired
        private PlatformTransactionManager transactionManager;
        @Autowired
        private PasswordEncoder passwordEncoder;
        @Autowired
        private JwtTokenProvider jwtTokenProvider;

        private String adminToken;
        private String employeeToken;
        private String memberToken;
        private Member testMember;
        private GymPackage testPkg;
        private Long pendingMembershipId1;
        private Long pendingMembershipId2;

        @BeforeEach
        void setUp() {
                cleanupFixtures();
                User admin = saveUser("admin.pay.test@apex.gym", "0900001001", Role.ADMIN);
                User employee = saveUser("emp.pay.test@apex.gym", "0900001002", Role.EMPLOYEE);
                User memberUser = saveUser("mem.pay.test@apex.gym", "0900001003", Role.MEMBER);

                Member member = new Member();
                member.setUser(memberUser);
                member.setMemberCode("APX-PAY-01");
                member.setJoinDate(LocalDate.now());
                member.setStatus(MemberStatus.ACTIVE);
                member.setCheckinToken("tok-pay-1");
                testMember = memberRepository.save(member);

                GymPackage pkg = new GymPackage();
                pkg.setCode("PAY-PKG-01");
                pkg.setName("Payment Test Pkg");
                pkg.setPrice(new BigDecimal("2400000"));
                pkg.setDurationDays(90);
                pkg.setDurationMonths(3);
                pkg.setStatus(PackageStatus.ACTIVE);
                testPkg = packageRepository.save(pkg);

                pendingMembershipId1 = savePendingMembership(testMember, testPkg).getId();
                pendingMembershipId2 = savePendingMembership(testMember, testPkg).getId();

                adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
                employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(employee));
                memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(memberUser));
        }

        @Test
        void mbBankDynamicQrStrictAckResponseAndHmacRetryFlow() throws Exception {
                // 1. Hội viên tạo mã QR động MB Bank
                MvcResult qrRes = mockMvc.perform(post("/payments/create-qr")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateQrPaymentRequest(pendingMembershipId1,
                                                                "Thanh toán QR MB Bank"))))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.data.status").value("PENDING"))
                                .andExpect(jsonPath("$.data.method").value("MB_BANK"))
                                .andExpect(jsonPath("$.data.amount").value(2400000))
                                .andExpect(jsonPath("$.data.bankCode").value("MBBank"))
                                .andExpect(jsonPath("$.data.bankAccountNo").value(SYNTHETIC_MB_ACC))
                                .andExpect(jsonPath("$.data.qrImageUrl").isNotEmpty())
                                .andReturn();

                JsonNode qrJson = objectMapper.readTree(qrRes.getResponse().getContentAsString()).path("data");
                long paymentId = qrJson.path("id").asLong();
                String paymentCode = qrJson.path("paymentCode").asString();
                String qrImageUrl = qrJson.path("qrImageUrl").asString();

                assertThat(qrImageUrl)
                                .startsWith("https://vietqr.app/img?")
                                .contains("acc=" + SYNTHETIC_MB_ACC)
                                .contains("bank=MBBank")
                                .contains("amount=2400000")
                                .contains("des=" + paymentCode);

                // 2. Webhook sai chữ ký HMAC -> 401 với đúng JSON {"success":false} (không lộ
                // trường nội bộ)
                String validRawJson = buildRawSepayJson(777001L, SYNTHETIC_MB_ACC, "in", 2400000L,
                                "CHUYEN KHOAN " + paymentCode, "FT26777001");
                long nowTs = Instant.now().getEpochSecond();

                mockMvc.perform(post("/payments/webhook/sepay")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, "sha256=invalid0000")
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP, String.valueOf(nowTs))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(validRawJson))
                                .andExpect(status().isUnauthorized())
                                .andExpect(content().json("{\"success\":false}"))
                                .andExpect(jsonPath("$.result").doesNotExist())
                                .andExpect(jsonPath("$.message").doesNotExist());

                // 3. Webhook quá hạn vượt ngoài cửa sổ retry (> 2400s) -> 401
                // {"success":false}, DB lưu REPLAY_REJECTED
                long expiredWindowTs = nowTs - 2600L;
                String expiredWindowSig = PaymentWebhookService.computeSepaySignature(HMAC_SECRET, expiredWindowTs,
                                validRawJson);
                mockMvc.perform(post("/payments/webhook/sepay")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, expiredWindowSig)
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP,
                                                String.valueOf(expiredWindowTs))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(validRawJson))
                                .andExpect(status().isUnauthorized())
                                .andExpect(content().json("{\"success\":false}"));

                // 4. Giao dịch tiền ra (transferType = "out") -> 200 {"success":true}, DB lưu
                // IGNORED
                String outRawJson = buildRawSepayJson(777002L, SYNTHETIC_MB_ACC, "out", 2400000L, paymentCode,
                                "FT26777002");
                String outSig = PaymentWebhookService.computeSepaySignature(HMAC_SECRET, nowTs, outRawJson);
                mockMvc.perform(post("/payments/webhook/sepay")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, outSig)
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP, String.valueOf(nowTs))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(outRawJson))
                                .andExpect(status().isOk())
                                .andExpect(content().json("{\"success\":true}"))
                                .andExpect(jsonPath("$.result").doesNotExist());

                assertThat(findLatestLogByTxId("777002").getResult()).isEqualTo(WebhookResult.IGNORED);

                // 5. Giả lập SePay Auto-Retry hợp lệ sau 8 phút (480s > 300s) với timestamp &
                // signature gốc:
                // Đơn tạo trước thời điểm ký để hợp lệ logic vòng đời đơn hàng
                Payment pendingEntity = paymentRepository.findById(paymentId).orElseThrow();
                pendingEntity.setCreatedAt(LocalDateTime.now().minusMinutes(12));
                paymentRepository.saveAndFlush(pendingEntity);

                long retryOriginalTs = nowTs - 480L;
                String retrySig = PaymentWebhookService.computeSepaySignature(HMAC_SECRET, retryOriginalTs,
                                validRawJson);
                MvcResult okRes = mockMvc.perform(post("/payments/webhook/sepay")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, retrySig)
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP,
                                                String.valueOf(retryOriginalTs))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(validRawJson))
                                .andExpect(status().isOk())
                                .andExpect(content().json("{\"success\":true}"))
                                .andExpect(jsonPath("$.result").doesNotExist())
                                .andExpect(jsonPath("$.paymentCode").doesNotExist())
                                .andReturn();

                assertThat(okRes.getResponse().getContentAsString()).isEqualTo("{\"success\":true}");
                assertThat(findLatestLogByTxId("777001").getResult()).isEqualTo(WebhookResult.PROCESSED);

                Membership activatedMs = membershipRepository.findById(pendingMembershipId1).orElseThrow();
                assertThat(activatedMs.getStatus()).isEqualTo(MembershipStatus.ACTIVE);

                // 6. Phát lại (Replay Attack) cùng gói tin cũ > 5 phút sau khi txId=777001 ĐÃ
                // được xử lý -> bị chặn 401 REPLAY_REJECTED!
                mockMvc.perform(post("/payments/webhook/sepay")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, retrySig)
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP,
                                                String.valueOf(retryOriginalTs))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(validRawJson))
                                .andExpect(status().isUnauthorized())
                                .andExpect(content().json("{\"success\":false}"));

                assertThat(findLatestLogByTxId("777001").getResult()).isEqualTo(WebhookResult.REPLAY_REJECTED);
        }

        @Test
        void renewMembershipViaMbBankWebhookExtendsOnceAndBlocksDoubleExtension() throws Exception {
                User renewUser = saveUser("renew.pay.test@apex.gym", "0900001099", Role.MEMBER);
                Member renewMember = new Member();
                renewMember.setUser(renewUser);
                renewMember.setMemberCode("APX-PAY-RNW");
                renewMember.setJoinDate(LocalDate.now());
                renewMember.setStatus(MemberStatus.ACTIVE);
                renewMember.setCheckinToken("tok-pay-rnw");
                renewMember = memberRepository.save(renewMember);
                String renewMemberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(renewUser));

                LocalDate currentEnd = LocalDate.now().plusDays(10);
                Membership activeMs = new Membership();
                activeMs.setMember(renewMember);
                activeMs.setGymPackage(testPkg);
                activeMs.setPackageName(testPkg.getName());
                activeMs.setDurationMonths(3);
                activeMs.setDurationDays(90);
                activeMs.setPriceAtPurchase(testPkg.getPrice());
                activeMs.setStartDate(LocalDate.now().minusDays(79));
                activeMs.setEndDate(currentEnd);
                activeMs.setStatus(MembershipStatus.ACTIVE);
                activeMs = membershipRepository.save(activeMs);

                MvcResult renewRes = mockMvc.perform(put("/memberships/{id}/renew", activeMs.getId())
                                .header("Authorization", "Bearer " + renewMemberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new RenewMembershipRequest(testPkg.getId(), "Gia hạn MB"))))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.data.status").value("PENDING"))
                                .andReturn();
                long renewedMsId = objectMapper.readTree(renewRes.getResponse().getContentAsString())
                                .path("data").path("id").asLong();

                MvcResult qrRes = mockMvc.perform(post("/payments/create-qr")
                                .header("Authorization", "Bearer " + renewMemberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateQrPaymentRequest(renewedMsId, "QR Gia hạn"))))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.data.method").value("MB_BANK"))
                                .andExpect(jsonPath("$.data.amount").value(2400000))
                                .andReturn();
                String paymentCode = objectMapper.readTree(qrRes.getResponse().getContentAsString())
                                .path("data").path("paymentCode").asString();

                long ts = Instant.now().getEpochSecond();
                String rawJson = buildRawSepayJson(778001L, SYNTHETIC_MB_ACC, "in", 2400000L, "MB " + paymentCode,
                                "FT26778001");
                String sig = PaymentWebhookService.computeSepaySignature(HMAC_SECRET, ts, rawJson);

                mockMvc.perform(post("/payments/webhook/sepay")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, sig)
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP, String.valueOf(ts))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(rawJson))
                                .andExpect(status().isOk())
                                .andExpect(content().json("{\"success\":true}"));

                Membership renewedAfterPay = membershipRepository.findById(renewedMsId).orElseThrow();
                LocalDate expectedStart = currentEnd.plusDays(1);
                LocalDate expectedEnd = expectedStart.plusDays(89);
                assertThat(renewedAfterPay.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
                assertThat(renewedAfterPay.getStartDate()).isEqualTo(expectedStart);
                assertThat(renewedAfterPay.getEndDate()).isEqualTo(expectedEnd);

                // Gửi trùng trong cửa sổ tức thời -> trả 200 {"success":true}, DB ghi
                // DUPLICATE, không cộng ngày lần 2
                mockMvc.perform(post("/payments/webhook/sepay")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, sig)
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP, String.valueOf(ts))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(rawJson))
                                .andExpect(status().isOk())
                                .andExpect(content().json("{\"success\":true}"));

                assertThat(findLatestLogByTxId("778001").getResult()).isEqualTo(WebhookResult.DUPLICATE);
                assertThat(membershipRepository.findById(renewedMsId).orElseThrow().getEndDate())
                                .isEqualTo(expectedEnd);
        }

        @Test
        void anomalousWebhooksMarkReviewRequiredInDbAndReturnStrictSuccessAck() throws Exception {
                // 1. Chặn hoàn toàn tạo giao dịch CASH mới tại quầy
                mockMvc.perform(post("/payments/direct")
                                .header("Authorization", "Bearer " + employeeToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateDirectPaymentRequest(
                                                pendingMembershipId2, PaymentMethod.CASH, true, null,
                                                "Thử thu tiền mặt"))))
                                .andExpect(status().isBadRequest());

                // 2. Sai số tiền -> trả 200 {"success":true} cho SePay, lưu AMOUNT_MISMATCH
                // trong log & REVIEW_REQUIRED trong Payment
                MvcResult qrRes = mockMvc.perform(post("/payments/create-qr")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateQrPaymentRequest(pendingMembershipId2, null))))
                                .andExpect(status().isCreated())
                                .andReturn();
                JsonNode qrData = objectMapper.readTree(qrRes.getResponse().getContentAsString()).path("data");
                long wrongAmtPaymentId = qrData.path("id").asLong();
                String wrongAmtCode = qrData.path("paymentCode").asString();

                long ts = Instant.now().getEpochSecond();
                String wrongAmtJson = buildRawSepayJson(779001L, SYNTHETIC_MB_ACC, "in", 500000L, wrongAmtCode,
                                "FT26779001");
                String wrongAmtSig = PaymentWebhookService.computeSepaySignature(HMAC_SECRET, ts, wrongAmtJson);

                mockMvc.perform(post("/payments/webhook/sepay")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, wrongAmtSig)
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP, String.valueOf(ts))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(wrongAmtJson))
                                .andExpect(status().isOk())
                                .andExpect(content().json("{\"success\":true}"));

                assertThat(findLatestLogByTxId("779001").getResult()).isEqualTo(WebhookResult.AMOUNT_MISMATCH);
                assertThat(paymentRepository.findById(wrongAmtPaymentId).orElseThrow().getStatus())
                                .isEqualTo(PaymentStatus.REVIEW_REQUIRED);
                assertThat(membershipRepository.findById(pendingMembershipId2).orElseThrow().getStatus())
                                .isEqualTo(MembershipStatus.PENDING);

                // 3. Giao dịch phát sinh sau khi Payment đã hết hạn -> REVIEW_REQUIRED trong DB
                MvcResult qrExpiredRes = mockMvc.perform(post("/payments/create-qr")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateQrPaymentRequest(pendingMembershipId1, null))))
                                .andExpect(status().isCreated())
                                .andReturn();
                JsonNode expData = objectMapper.readTree(qrExpiredRes.getResponse().getContentAsString()).path("data");
                long expiredPayId = expData.path("id").asLong();
                String expiredCode = expData.path("paymentCode").asString();

                Payment expEntity = paymentRepository.findById(expiredPayId).orElseThrow();
                expEntity.setExpiresAt(LocalDateTime.now().minusMinutes(5));
                paymentRepository.saveAndFlush(expEntity);

                String lateJson = buildRawSepayJson(779002L, SYNTHETIC_MB_ACC, "in", 2400000L, expiredCode,
                                "FT26779002");
                String lateSig = PaymentWebhookService.computeSepaySignature(HMAC_SECRET, ts, lateJson);

                mockMvc.perform(post("/payments/webhook/sepay")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, lateSig)
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP, String.valueOf(ts))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(lateJson))
                                .andExpect(status().isOk())
                                .andExpect(content().json("{\"success\":true}"));

                assertThat(findLatestLogByTxId("779002").getResult()).isEqualTo(WebhookResult.REVIEW_REQUIRED);
                assertThat(paymentRepository.findById(expiredPayId).orElseThrow().getStatus())
                                .isEqualTo(PaymentStatus.REVIEW_REQUIRED);
                assertThat(membershipRepository.findById(pendingMembershipId1).orElseThrow().getStatus())
                                .isEqualTo(MembershipStatus.PENDING);

                // 4. Dữ liệu lịch sử CASH cũ trong DB vẫn đọc được bình thường và Admin vẫn
                // hoàn tiền được
                Membership legacyMs = savePendingMembership(testMember, testPkg);
                legacyMs.setStatus(MembershipStatus.ACTIVE);
                legacyMs.setStartDate(LocalDate.now().minusDays(5));
                legacyMs.setEndDate(LocalDate.now().plusDays(84));
                legacyMs = membershipRepository.save(legacyMs);

                Payment legacyCash = new Payment();
                legacyCash.setPaymentCode("GYMLEGACYCASH01");
                legacyCash.setMembership(legacyMs);
                legacyCash.setMember(testMember);
                legacyCash.setGymPackage(testPkg);
                legacyCash.setAmount(2400000L);
                legacyCash.setReceivedAmount(2400000L);
                legacyCash.setMethod(PaymentMethod.CASH);
                legacyCash.setStatus(PaymentStatus.SUCCESS);
                legacyCash.setPaidAt(LocalDateTime.now().minusDays(5));
                legacyCash = paymentRepository.saveAndFlush(legacyCash);

                mockMvc.perform(get("/payments/history")
                                .header("Authorization", "Bearer " + adminToken)
                                .param("keyword", "GYMLEGACYCASH01"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.content[0].method").value("CASH"))
                                .andExpect(jsonPath("$.data.content[0].status").value("SUCCESS"));

                mockMvc.perform(post("/payments/{id}/refund", legacyCash.getId())
                                .header("Authorization", "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new RefundPaymentRequest(
                                                new BigDecimal("2400000"), "Hoàn tiền GD lịch sử", true))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.status").value("REFUNDED"));
        }

        @Test
        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        void concurrentWebhooksForSamePaymentActivateMembershipExactlyOnce() throws Exception {
                TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                String suffix = String.valueOf(System.nanoTime());
                long sepayTxId = 990000L + (System.nanoTime() % 90000L);

                Object[] created = txTemplate.execute(status -> {
                        User memU = saveUser("conc.pay." + suffix + "@apex.gym",
                                        "0988" + suffix.substring(Math.max(0, suffix.length() - 6)), Role.MEMBER);
                        Member mem = new Member();
                        mem.setUser(memU);
                        mem.setMemberCode("APX-CP-" + suffix.substring(Math.max(0, suffix.length() - 5)));
                        mem.setJoinDate(LocalDate.now());
                        mem.setStatus(MemberStatus.ACTIVE);
                        mem.setCheckinToken("tok-cp-" + suffix);
                        mem = memberRepository.save(mem);

                        GymPackage pkg = new GymPackage();
                        pkg.setCode("CP-PKG-" + suffix.substring(Math.max(0, suffix.length() - 5)));
                        pkg.setName("Concurrent Pay Pkg");
                        pkg.setPrice(new BigDecimal("1800000"));
                        pkg.setDurationDays(30);
                        pkg.setDurationMonths(1);
                        pkg.setStatus(PackageStatus.ACTIVE);
                        pkg = packageRepository.save(pkg);

                        Membership ms = savePendingMembership(mem, pkg);
                        String payCode = "GYMCC" + suffix.substring(Math.max(0, suffix.length() - 10));

                        Payment p = new Payment();
                        p.setPaymentCode(payCode);
                        p.setTransferContent(payCode);
                        p.setMembership(ms);
                        p.setMember(mem);
                        p.setGymPackage(pkg);
                        p.setAmount(1800000L);
                        p.setMethod(PaymentMethod.MB_BANK);
                        p.setProvider("SEPAY");
                        p.setBankCode("MBBank");
                        p.setBankAccountNo(SYNTHETIC_MB_ACC);
                        p.setStatus(PaymentStatus.PENDING);
                        p.setExpiresAt(LocalDateTime.now().plusMinutes(15));
                        p = paymentRepository.save(p);

                        return new Object[] { memU.getId(), mem.getId(), pkg.getId(), ms.getId(), p.getId(), payCode };
                });

                Long userId = (Long) created[0];
                Long memberId = (Long) created[1];
                Long pkgId = (Long) created[2];
                Long msId = (Long) created[3];
                Long payId = (Long) created[4];
                String payCode = (String) created[5];

                try {
                        long ts = Instant.now().getEpochSecond();
                        String rawJson = buildRawSepayJson(sepayTxId, SYNTHETIC_MB_ACC, "in", 1800000L, "MB " + payCode,
                                        "FTCONC01");
                        String sig = PaymentWebhookService.computeSepaySignature(HMAC_SECRET, ts, rawJson);

                        int threads = 2;
                        ExecutorService executor = Executors.newFixedThreadPool(threads);
                        CountDownLatch ready = new CountDownLatch(threads);
                        CountDownLatch start = new CountDownLatch(1);
                        List<Future<?>> futures = new ArrayList<>();

                        for (int i = 0; i < threads; i++) {
                                futures.add(executor.submit(() -> {
                                        ready.countDown();
                                        start.await(5, TimeUnit.SECONDS);
                                        mockMvc.perform(post("/payments/webhook/sepay")
                                                        .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, sig)
                                                        .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP,
                                                                        String.valueOf(ts))
                                                        .contentType(MediaType.APPLICATION_JSON)
                                                        .content(rawJson))
                                                        .andExpect(status().isOk())
                                                        .andExpect(content().json("{\"success\":true}"));
                                        return null;
                                }));
                        }

                        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                        start.countDown();
                        for (Future<?> f : futures) {
                                f.get(15, TimeUnit.SECONDS);
                        }
                        executor.shutdownNow();

                        txTemplate.executeWithoutResult(status -> {
                                Payment verifiedPay = paymentRepository.findById(payId).orElseThrow();
                                Membership verifiedMs = membershipRepository.findById(msId).orElseThrow();
                                assertThat(verifiedPay.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
                                assertThat(verifiedMs.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
                                assertThat(verifiedMs.getStartDate()).isEqualTo(LocalDate.now());
                                assertThat(verifiedMs.getEndDate()).isEqualTo(LocalDate.now().plusDays(29));

                                List<WebhookResult> results = webhookLogRepository.findAll().stream()
                                                .filter(l -> String.valueOf(sepayTxId)
                                                                .equals(l.getProviderTransactionId()))
                                                .map(PaymentWebhookLog::getResult)
                                                .toList();
                                assertThat(results).containsExactlyInAnyOrder(WebhookResult.PROCESSED,
                                                WebhookResult.DUPLICATE);
                        });
                } finally {
                        txTemplate.executeWithoutResult(status -> {
                                webhookLogRepository.findAll().stream()
                                                .filter(l -> String.valueOf(sepayTxId)
                                                                .equals(l.getProviderTransactionId())
                                                                || (l.getPayment() != null && l.getPayment().getId()
                                                                                .equals(payId)))
                                                .forEach(webhookLogRepository::delete);
                                paymentRepository.deleteById(payId);
                                membershipRepository.deleteById(msId);
                                packageRepository.deleteById(pkgId);
                                memberRepository.deleteById(memberId);
                                userRepository.deleteById(userId);
                                cleanupFixtures();
                        });
                }
        }

        private PaymentWebhookLog findLatestLogByTxId(String txId) {
                return webhookLogRepository.findAll().stream()
                                .filter(l -> txId.equals(l.getProviderTransactionId()))
                                .reduce((first, second) -> second)
                                .orElseThrow();
        }

        private void cleanupFixtures() {
                TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                txTemplate.executeWithoutResult(status -> {
                        List<String> codes = List.of("APX-PAY-01", "APX-PAY-RNW");
                        List<String> emails = List.of(
                                        "admin.pay.test@apex.gym",
                                        "emp.pay.test@apex.gym",
                                        "mem.pay.test@apex.gym",
                                        "renew.pay.test@apex.gym");
                        webhookLogRepository.findAll().stream()
                                        .filter(l -> l.getPayment() != null
                                                        && codes.contains(l.getPayment().getMember().getMemberCode()))
                                        .forEach(webhookLogRepository::delete);
                        paymentRepository.findAll().stream()
                                        .filter(p -> codes.contains(p.getMember().getMemberCode()))
                                        .forEach(paymentRepository::delete);
                        membershipRepository.findAll().stream()
                                        .filter(m -> codes.contains(m.getMember().getMemberCode())
                                                        || "PAY-PKG-01".equals(m.getGymPackage().getCode()))
                                        .forEach(membershipRepository::delete);
                        packageRepository.findAll().stream()
                                        .filter(pkg -> "PAY-PKG-01".equals(pkg.getCode()))
                                        .forEach(packageRepository::delete);
                        memberRepository.findAll().stream()
                                        .filter(m -> codes.contains(m.getMemberCode()))
                                        .forEach(memberRepository::delete);
                        userRepository.findAll().stream()
                                        .filter(u -> emails.contains(u.getEmail()))
                                        .forEach(userRepository::delete);
                        webhookLogRepository.flush();
                        paymentRepository.flush();
                        membershipRepository.flush();
                        packageRepository.flush();
                        memberRepository.flush();
                        userRepository.flush();
                });
        }

        private String buildRawSepayJson(
                        long id,
                        String accountNumber,
                        String transferType,
                        long transferAmount,
                        String content,
                        String referenceCode) {
                return """
                                {"id":%d,"gateway":"MBBank","transactionDate":"2026-12-03 23:50:00","accountNumber":"%s","subAccount":"","code":null,"content":"%s","transferType":"%s","description":"%s","transferAmount":%d,"accumulated":50000000,"referenceCode":"%s"}"""
                                .formatted(id, accountNumber, content, transferType, content, transferAmount,
                                                referenceCode);
        }

        private User saveUser(String email, String phone, Role role) {
                User u = new User();
                u.setEmail(email);
                u.setPasswordHash(passwordEncoder.encode("Test@1234"));
                u.setFullName("User " + role.name());
                u.setPhone(phone);
                u.setRole(role);
                u.setStatus(UserStatus.ACTIVE);
                return userRepository.save(u);
        }

        private Membership savePendingMembership(Member member, GymPackage pkg) {
                Membership ms = new Membership();
                ms.setMember(member);
                ms.setGymPackage(pkg);
                ms.setPackageName(pkg.getName());
                ms.setDurationMonths(pkg.getDurationMonths());
                ms.setDurationDays(pkg.getDurationDays());
                ms.setPriceAtPurchase(pkg.getPrice());
                ms.setStatus(MembershipStatus.PENDING);
                return membershipRepository.save(ms);
        }
}
