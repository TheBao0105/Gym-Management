package com.gymmanagement.integration.payment;

import com.gymmanagement.config.payment.SepayReconciliationProperties;
import com.gymmanagement.controller.payment.PaymentWebhookController;
import com.gymmanagement.dto.request.membership.RenewMembershipRequest;
import com.gymmanagement.dto.request.payment.CreateDirectPaymentRequest;
import com.gymmanagement.dto.request.payment.CreateQrPaymentRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.payment.Payment;
import com.gymmanagement.entity.payment.PaymentWebhookLog;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.CheckIn;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
import com.gymmanagement.enums.payment.WebhookResult;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.CheckInMethod;
import com.gymmanagement.enums.training.CheckInStatus;
import com.gymmanagement.enums.training.RoomType;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.membership.PackageRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.repository.payment.PaymentWebhookLogRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtTokenProvider;
import com.gymmanagement.service.payment.PaymentWebhookService;
import com.gymmanagement.service.payment.SepayReconciliationService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.match.MockRestRequestMatchers;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
                "gym.sepay.mode=LIVE",
                "gym.sepay.live-webhook-secret=it_live_sepay_hmac_secret_key"
})
class PaymentIntegrationTest {

        private static final String HMAC_SECRET = "it_live_sepay_hmac_secret_key";
        private static final String SYNTHETIC_MB_ACC = "000000000123";

        @Autowired
        private MockMvc mockMvc;
    @Autowired
    private RequestMappingHandlerMapping requestMappingHandlerMapping;
        @Autowired
        private EntityManager em;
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
        private PaymentWebhookService paymentWebhookService;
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
        pkg.setCategory(PackageCategory.STANDARD);
        pkg.setStatus(PackageStatus.ACTIVE);
                testPkg = packageRepository.save(pkg);

                pendingMembershipId1 = savePendingMembership(testMember, testPkg).getId();
                pendingMembershipId2 = savePendingMembership(testMember, testPkg).getId();

                adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
                employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(employee));
                memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(memberUser));
        }

        @Test
        void activePassBlocksUpgradeAndLegacyUpgradeOrdersCannotBePaid() throws Exception {
                Membership source = paidPass(false);
                source.setAccessCategory(PackageCategory.STANDARD);
                source.setStartDate(LocalDate.now().minusDays(60));
                source.setEndDate(LocalDate.now().plusDays(29));
                membershipRepository.findById(pendingMembershipId2).orElseThrow().setStatus(MembershipStatus.CANCELLED);
                GymPackage vip = new GymPackage();
                vip.setCode("UPGRADE-VIP");
                vip.setName("VIP");
                vip.setCategory(PackageCategory.PREMIUM);
                vip.setPtSessionsIncluded(4);
                vip.setDurationDays(30);
                vip.setDurationMonths(1);
                vip.setPrice(new BigDecimal("2500000"));
                vip.setStatus(PackageStatus.ACTIVE);
                packageRepository.saveAndFlush(vip);
                String path = "/memberships/" + source.getId() + "/upgrade";
                String body = "{\"packageId\":" + vip.getId() + ",\"expectedPrice\":1700000}";
                mockMvc.perform(put(path).header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON).content(body.replace("1700000", "1")))
                        .andExpect(status().isConflict());
                mockMvc.perform(put(path).header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isConflict());
                assertThat(membershipRepository.existsByMemberIdAndStatus(testMember.getId(), MembershipStatus.PENDING)).isFalse();
                Membership legacy = savePendingMembership(testMember, vip);
                legacy.setRenewedFrom(source);
                legacy.setUpgradeCredit(800000L);
                legacy.setPriceAtPurchase(new BigDecimal("1700000"));
                long id = legacy.getId();
                em.flush();
                ptPost("/payments/create-qr", memberToken, "{\"membershipId\":" + id + "}")
                        .andExpect(status().isConflict());
                assertThat(source.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
                assertThat(legacy.getStatus()).isEqualTo(MembershipStatus.PENDING);
                assertThat(paymentRepository.hasConfirmedPayment(id)).isFalse();
        }

        @Test
    void onlyAdminCanApproveAndCancellationPreservesVerifiedReceipts() throws Exception {
                Payment qr = createPendingQr(pendingMembershipId1);
                String path = "/memberships/" + pendingMembershipId1;
                assertThat(sendSignedTransfer(buildRawSepayJson(784208L, SYNTHETIC_MB_ACC, "in", 2400000L,
                        qr.getPaymentCode(), "REF-LIVE-SIM"))).isEqualTo(WebhookResult.PROCESSED);
        String request = "{\"reason\":\"Đổi lịch làm việc\"}";
        patchAs(path + "/cancel", adminToken, request).andExpect(status().isConflict());
        patchAs(path + "/request-cancellation", memberToken, "{}").andExpect(status().isBadRequest());
        patchAs(path + "/request-cancellation", memberToken, request).andExpect(status().isOk());
        patchAs(path + "/cancel", employeeToken, request).andExpect(status().isForbidden());
        patchAs(path + "/reject-cancellation", adminToken, request).andExpect(status().isOk());
        patchAs(path + "/cancel", adminToken, request).andExpect(status().isConflict());
        patchAs(path + "/request-cancellation", memberToken, request).andExpect(status().isOk());
        patchAs(path + "/cancel", adminToken, "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        em.flush();
        em.clear();
        Payment receipt = paymentRepository.findById(qr.getId()).orElseThrow();
        assertThat(receipt.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(receipt.getReceivedAmount()).isEqualTo(2400000L);
        assertThat(receipt.getRefundAmount()).isNull();
        assertThat(paymentRepository.hasConfirmedPayment(pendingMembershipId1)).isTrue();
    }

        @Test
        void renewalAfterExpiryUpdatesDashboardOnFirstVerifiedCheck() throws Exception {
                Membership current = paidPass(false);
                current.setStartDate(LocalDate.now().minusDays(90));
                current.setEndDate(LocalDate.now().minusDays(1));
                current.setStatus(MembershipStatus.EXPIRED);
                membershipRepository.findById(pendingMembershipId2).orElseThrow().setStatus(MembershipStatus.CANCELLED);
                em.flush();
                var order = mockMvc.perform(put("/memberships/{id}/renew", current.getId())
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"packageId\":" + testPkg.getId() + ",\"expectedPrice\":2400000}"))
                        .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("PENDING"))
                        .andReturn().getResponse();
                long id = objectMapper.readTree(order.getContentAsString()).path("data").path("id").asLong();
                Payment payment = createPendingQr(id);
                assertThat(payment.getQrCodeUrl()).contains(payment.getPaymentCode());
                assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
                var builder = RestClient.builder();
                var server = MockRestServiceServer.bindTo(builder).build();
                var reconciliation = new SepayReconciliationService(
                        new SepayReconciliationProperties(true, "https://sepay.test/v2", "test-token", "", 120),
                        paymentWebhookService, builder.build());
                var bankTime = LocalDateTime.now().withNano(0);
                String receipt = """
                        {"status":"success","data":[{"id":"verified-renew","transfer_type":"in",
                          "transaction_date":"%s","account_number":"%s","amount_in":2400000,
                          "code":"%s","reference_number":"REF-RENEW"}]}
                        """.formatted(bankTime.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                                SYNTHETIC_MB_ACC, payment.getPaymentCode());
                server.expect(MockRestRequestMatchers.header("Authorization", "Bearer test-token"))
                        .andRespond(MockRestResponseCreators.withSuccess(receipt, MediaType.APPLICATION_JSON));
                assertThat(reconciliation.checkAndConfirmPendingPayment(payment)).isTrue();
                server.verify();
                em.flush();
                assertThat(payment.getPaidAt()).isEqualTo(bankTime);
                assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
                assertThat(payment.getMembership().getStartDate()).isEqualTo(current.getEndDate().plusDays(1));
                mockMvc.perform(get("/statistics/dashboard").header("Authorization", "Bearer " + memberToken))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.member.totalPaidAmount").value(4800000));
        }

        @Test
        void scheduledReconciliationActivatesOnceWithoutBrowserAndReviewsOverpayment() throws Exception {
                Payment exact = createPendingQr(pendingMembershipId1);
                Payment overpaid = createPendingQr(pendingMembershipId2);
                var builder = RestClient.builder();
                var server = MockRestServiceServer.bindTo(builder).build();
                var properties = new SepayReconciliationProperties(true, "https://sepay.test/v2", "test-token", "", 120);
                var scheduler = new SepayReconciliationService(properties, paymentWebhookService, builder.build());
                String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
                String response = """
                        {"status":"success","data":[
                          {"id":"tx-exact","transfer_type":"in","transaction_date":"%s","account_number":"%s",
                           "amount_in":2400000,"code":"%s","reference_number":"REF-EXACT"},
                          {"id":"tx-over","transfer_type":"in","transaction_date":"%s","account_number":"%s",
                           "amount_in":2400001,"code":"%s","reference_number":"REF-OVER"}
                        ]}
                        """.formatted(date, SYNTHETIC_MB_ACC, exact.getPaymentCode(), date, SYNTHETIC_MB_ACC,
                                overpaid.getPaymentCode());
                server.expect(ExpectedCount.twice(),
                                MockRestRequestMatchers.header(
                                        "Authorization", "Bearer test-token"))
                        .andRespond(MockRestResponseCreators
                                .withSuccess(response, MediaType.APPLICATION_JSON));
                scheduler.runScheduledReconciliationIfEnabled();
                paymentRepository.flush();
                LocalDate firstEnd = exact.getMembership().getEndDate();
                assertThat(firstEnd).isNotNull();
                scheduler.runScheduledReconciliationIfEnabled();
                server.verify();
                assertThat(exact.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
                assertThat(exact.getMembership().getStatus()).isEqualTo(MembershipStatus.ACTIVE);
                assertThat(exact.getMembership().getEndDate()).isEqualTo(firstEnd);
                assertThat(overpaid.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
                assertThat(overpaid.getMembership().getStatus()).isEqualTo(MembershipStatus.PENDING);
                assertThat(findLatestLogByTxId("tx-over").getResult()).isEqualTo(WebhookResult.AMOUNT_MISMATCH);
        }

        @Test
        void existingPassBlocksAnotherQrAndLateTransferRequiresReview() throws Exception {
                Payment qr = createPendingQr(pendingMembershipId2);
                Membership current = paidPass(false);
                Membership other = savePendingMembership(testMember, testPkg);
                other.setPtOnly(true);
                other.setPtSessionsIncluded(3);
                other.setAccessCategory(PackageCategory.PT_ONLY);
                other.setConfirmationRequired(true);
                em.flush();
                patchAs("/memberships/" + other.getId() + "/confirm", memberToken, "{}")
                        .andExpect(status().isConflict());
                other.setConfirmationRequired(false);
                ptPost("/payments/create-qr", memberToken, "{\"membershipId\":" + other.getId() + "}")
                        .andExpect(status().isConflict());
                String transfer = buildRawSepayJson(784207L, SYNTHETIC_MB_ACC, "in", 2400000L,
                        qr.getPaymentCode(), "REF-BLOCKED");
                assertThat(sendSignedTransfer(transfer)).isEqualTo(WebhookResult.REVIEW_REQUIRED);
                assertThat(qr.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
                assertThat(qr.getMembership().getStatus()).isEqualTo(MembershipStatus.PENDING);
                assertThat(current.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        }

        @Test
        void ptPurchaseAfterGymCancellationActivatesSnapshotOnlyOnceAfterVerifiedPayment() throws Exception {
                Membership gym = membershipRepository.findById(pendingMembershipId1).orElseThrow();
                gym.setStatus(MembershipStatus.CANCELLED);
                gym.setStartDate(LocalDate.now().minusDays(5));
                gym.setEndDate(LocalDate.now().plusDays(84));
                Membership prior = membershipRepository.findById(pendingMembershipId2).orElseThrow();
                assertThat(prior.getStatus()).isEqualTo(MembershipStatus.PENDING);
                prior.setPtOnly(true);
                prior.setAccessCategory(PackageCategory.PT_ONLY);
                prior.setPtSessionsIncluded(3);
                long id = prior.getId();
                Payment qr = createPendingQr(id);
                Membership pt = membershipRepository.findById(id).orElseThrow();
                assertThat(pt.isValidOn(LocalDate.now())).isFalse();
                assertThat(pt.getPtSessionsRemaining()).isZero();
                long ts = Instant.now().getEpochSecond();
                String body = buildRawSepayJson(778301L, SYNTHETIC_MB_ACC, "in", 2400000L,
                                "MB " + qr.getPaymentCode(), "FT26778301");
                String signature = PaymentWebhookService.computeSepaySignature(HMAC_SECRET, ts, body);
                for (int i = 0; i < 2; i++) {
                        mockMvc.perform(post("/sepay/webhook")
                                        .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, signature)
                                        .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP, String.valueOf(ts))
                                        .contentType(MediaType.APPLICATION_JSON).content(body))
                                .andExpect(status().isOk()).andExpect(content().json("{\"success\":true}"));
                }
                assertThat(pt.isValidOn(LocalDate.now())).isTrue();
                assertThat(pt.getPtSessionsRemaining()).isEqualTo(3);
                assertThat(pt.getEndDate()).isEqualTo(LocalDate.now().plusDays(89));
                assertThat(gym.getEndDate()).isEqualTo(LocalDate.now().plusDays(84));

                verifyBookingSnapshotAndCancellation(id);
        }

    private void verifyBookingSnapshotAndCancellation(long membershipId) throws Exception {
                User coach = saveUser("pt.booked@apex.gym", "0900001081", Role.TRAINER);
                String token = jwtTokenProvider.generateAccessToken(new CustomUserDetails(coach));
                Trainer trainer = new Trainer();
                trainer.setCode("PT-BOOKED");
                trainer.setFullName("Test trainer");
                trainer.setUserId(coach.getId());
        trainer.setSessionRate(150000L);
        em.persist(trainer);
                Booking booked = reservePt(trainer);
                assertThat(booked.getPtMembership().getId()).isEqualTo(membershipId);
        assertThat(booked.getPtSessionRate()).isEqualTo(150000L);
        assertThat(booked.getPtTrainerId()).isEqualTo(trainer.getId());
        assertThat(booked.getPtCommission()).isNull();
                assertThat(booked.getPtConfirmedAt()).isNull();
                String month = booked.getSchedule().getStartTime().toString().substring(0, 7);
        mockMvc.perform(get("/pt/my").param("month", month).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalPay").value(0));
        ptPost("/pt/bookings/" + booked.getId() + "/report", token, "{\"status\":\"COMPLETED\"}")
                .andExpect(status().isConflict());
        booked.cancel(LocalDateTime.now(), "Cancellation");
        assertThat(booked.earnedSessionPay()).isNull();
        assertThat(booked.getPayoutId()).isNull();
        }

        private Schedule availablePtSlot(Trainer trainer) {
        em.flush();
        em.refresh(trainer);
                Room room = new Room();
                room.setCode("R-PT-BOOK");
                room.setName("PT Booking");
                room.setRoomType(RoomType.PT_VIP);
                room.setCapacity(1);
                em.persist(room);
                Schedule slot = new Schedule();
                slot.setTrainer(trainer);
                slot.setPersonalTraining(true);
                slot.setTitle("PT booking");
                slot.setRoom(room);
                slot.setStartTime(LocalDate.now().plusDays(1).atTime(11, 0));
                slot.setEndTime(slot.getStartTime().plusMinutes(45));
                slot.setCapacity(1);
                em.persist(slot);
                return slot;
        }

        private Booking reservePt(Trainer trainer) throws Exception {
                return reserveSlot(availablePtSlot(trainer));
        }

        private Booking reserveSlot(Schedule slot) throws Exception {
                var result = ptPost("/bookings", memberToken, "{\"scheduleId\":" + slot.getId() + "}")
                        .andExpect(status().isCreated()).andReturn().getResponse();
                return em.find(Booking.class, objectMapper.readTree(result.getContentAsString()).path("data").path("id").asLong());
        }

    @Test
    void adminRestrictsNewPtBookingsByPackageAndPreservesTheBookedRoster() throws Exception {
        User coach = saveUser("pt-plans@apex.gym", "0900001073", Role.TRAINER);
        String bearer = "Bearer " + jwtTokenProvider.generateAccessToken(new CustomUserDetails(coach));
        Trainer trainer = new Trainer();
        trainer.setCode("PT-PLANS");
        trainer.setFullName("Plan coach");
        trainer.setUserId(coach.getId());
        trainer.setSessionRate(180000L);
        em.persist(trainer);
        Booking booked = ptSession(trainer, false);
        String month = booked.getSchedule().getStartTime().toString().substring(0, 7);
        String url = "/pt/trainers/" + trainer.getId() + "/packages";
        String admin = "Bearer " + adminToken;
        Long five = em.createQuery("select p.id from GymPackage p where p.code='PT-05S'", Long.class).getSingleResult();
        Long ten = em.createQuery("select p.id from GymPackage p where p.code='PT-10S'", Long.class).getSingleResult();
        String custom = """
                {"allPackages":false,"packageIds":[%d]}
                """;
        mockMvc.perform(put(url).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(custom.formatted(five)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(url).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(custom.formatted(testPkg.getId())))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(url).header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(custom.formatted(five)))
                .andExpect(status().isOk());
        em.flush();
        em.clear();
        mockMvc.perform(get("/pt/my").param("month", month).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.allPackages").value(false))
                .andExpect(jsonPath("$.data.packages.length()").value(1))
                .andExpect(jsonPath("$.data.packages[0].id").value(five))
                .andExpect(jsonPath("$.data.lessons[0].attendees[0].packageName").value(testPkg.getName()));
        for (Long id : new Long[]{five, ten}) {
            int expected = id.equals(five) ? 1 : 0;
            mockMvc.perform(get("/packages/" + id).header("Authorization", "Bearer " + memberToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.accessibleTrainers[?(@.name == 'Plan coach')]",
                            org.hamcrest.Matchers.hasSize(expected)));
            mockMvc.perform(get("/schedules").header("Authorization", "Bearer " + memberToken)
                            .param("trainerId", trainer.getId().toString()).param("tier", "PT_ONLY")
                            .param("packageId", id.toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.content.length()").value(expected));
        }
        for (boolean automatic : new boolean[]{false, true}) {
            mockMvc.perform(put(url).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"allPackages":%s,"packageIds":[]}
                                    """.formatted(automatic)))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/pt/my").param("month", month).header("Authorization", bearer))
                    .andExpect(jsonPath("$.data.allPackages").value(automatic))
                    .andExpect(jsonPath("$.data.packages.length()").value(
                            automatic ? org.hamcrest.Matchers.greaterThan(1) : org.hamcrest.Matchers.is(0)));
        }
    }

    @Test
    void trainerReportsBeforeCheckoutAndStaffSettlesTheSessionAtTheBookedRate() throws Exception {
        User coach = saveUser("pt-pay@apex.gym", "0900001070", Role.TRAINER);
        String token = jwtTokenProvider.generateAccessToken(new CustomUserDetails(coach));
        Trainer trainer = new Trainer();
        trainer.setCode("PT-PAY");
        trainer.setFullName("Test trainer");
        em.persist(trainer);
        String url = "/pt/trainers/" + trainer.getId();
        String settings = """
                {"userId":%d,"sessionRate":180000}
                """.formatted(coach.getId());
        mockMvc.perform(put(url).header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON).content(settings)).andExpect(status().isForbidden());
        mockMvc.perform(put(url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(settings)).andExpect(status().isForbidden());
        mockMvc.perform(put(url).header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(settings.replace("180000", "-1")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(url).header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(settings)).andExpect(status().isOk());

        Booking b = ptSession(trainer, false);
        String month = b.getSchedule().getStartTime().toString().substring(0, 7);
        String path = "/pt/bookings/" + b.getId();
        mockMvc.perform(get("/pt/my").param("month", month).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.lessons.length()").value(1))
                .andExpect(jsonPath("$.data.demo").doesNotExist())
                .andExpect(jsonPath("$.data.sessionRate").value(180000))
                .andExpect(jsonPath("$.data.lessons[0].attendees[0].memberCode").value(testMember.getMemberCode()))
                .andExpect(jsonPath("$.data.lessons[0].attendees[0].hasCheckIn").value(false));
        mockMvc.perform(get(url).param("month", month).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        ptPost(path + "/confirm", employeeToken, "{}").andExpect(status().isConflict());
        ptPost(path + "/report", token, "{\"status\":\"COMPLETED\"}").andExpect(status().isConflict());
        ptPost(path + "/verify", adminToken, "{\"status\":\"COMPLETED\",\"reason\":\"Checked\"}")
                .andExpect(status().isConflict());
        assertThat(b.getPtReport()).isNull();
        assertThat(b.earnedSessionPay()).isNull();
        CheckIn visit = new CheckIn();
        visit.setMember(b.getMember());
        visit.setMembership(b.getPtMembership());
        visit.setBooking(b);
        visit.setCheckInTime(b.getSchedule().getStartTime());
        visit.setStatus(CheckInStatus.CHECKED_IN);
        visit.setMethod(CheckInMethod.QR);
        em.persist(visit);
        em.flush();
        patchAs("/checkin/" + visit.getId() + "/finish", employeeToken, "[" + b.getId() + "]")
                .andExpect(status().isBadRequest());
        ptPost(path + "/report", token, "{\"status\":\"COMPLETED\"}").andExpect(status().isOk());
        ptPost(path + "/report", token, "{\"status\":\"NO_SHOW\"}").andExpect(status().isConflict());
        ptPost(path + "/confirm", employeeToken, "{}").andExpect(status().isConflict());
        ptPost(path + "/verify", adminToken, "{\"status\":\"COMPLETED\",\"reason\":\"Checked\"}")
                .andExpect(status().isConflict());
        mockMvc.perform(get("/pt/my").param("month", month).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lessons[0].attendees[0].workoutConfirmed").value(false))
                .andExpect(jsonPath("$.data.lessons[0].attendees[0].hasCheckIn").value(true))
                .andExpect(jsonPath("$.data.lessons[0].attendees[0].hasCheckOut").value(false));
        mockMvc.perform(get("/activity/inbox").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].message").value(org.hamcrest.Matchers.containsString("PT đã báo hoàn thành")));
        mockMvc.perform(get("/activity/inbox").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        assertThat(b.earnedSessionPay()).isNull();
        mockMvc.perform(get("/checkin/history").param("memberId", testMember.getId().toString())
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].openPtBooking").value(true))
                .andExpect(jsonPath("$.data.content[0].pendingPtSessions[0].report").value("COMPLETED"));
        patchAs("/checkin/" + visit.getId() + "/checkout", employeeToken, "{\"exitOnly\":true}")
                .andExpect(status().isConflict());
        assertThat(visit.getStatus()).isEqualTo(CheckInStatus.CHECKED_IN);
        patchAs("/checkin/" + visit.getId() + "/checkout", employeeToken, "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pendingPtSessions[0].bookingId").value(b.getId()))
                .andExpect(jsonPath("$.data.pendingPtSessions[0].report").value("COMPLETED"));
        em.flush();
        assertThat(visit.getWorkoutConfirmedAt()).isNull();
        assertThat(b.getStatus()).isEqualTo(BookingStatus.BOOKED);
        for (String viewer : java.util.List.of(memberToken, adminToken)) {
            mockMvc.perform(get("/bookings/{id}", b.getId()).header("Authorization", "Bearer " + viewer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.workoutConfirmed").value(false))
                    .andExpect(jsonPath("$.data.hasCheckOut").value(true));
        }
        mockMvc.perform(get("/bookings").param("awaitingAttendance", "true")
                .param("scheduleId", b.getSchedule().getId().toString())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        mockMvc.perform(get("/bookings")
                .param("scheduleId", b.getSchedule().getId().toString())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].ptReport").value("COMPLETED"))
                .andExpect(jsonPath("$.data.content[0].awaitingMemberConfirmation").value(false))
                .andExpect(jsonPath("$.data.content[0].status").value("BOOKED"))
                .andExpect(jsonPath("$.data.content[0].trainerId").value(trainer.getId()));
        assertThat(b.earnedSessionPay()).isNull();
        trainer.setSessionRate(300000L);
        String outsider = jwtTokenProvider.generateAccessToken(new CustomUserDetails(
                saveUser("other.pt-pay@apex.gym", "0900001071", Role.MEMBER)));
        ptPost(path + "/confirm", outsider, "{}").andExpect(status().isForbidden());
        ptPost(path + "/confirm", memberToken, "{}").andExpect(status().isForbidden());
        ptPost(path + "/confirm", token, "{}").andExpect(status().isForbidden());
        ptPost(path + "/confirm", employeeToken, "{}").andExpect(status().isOk());
        em.flush();
        assertThat(visit.getWorkoutConfirmedAt()).isAfterOrEqualTo(visit.getCheckOutTime());
        assertThat(visit.getWorkoutConfirmedBy()).isEqualTo(b.getPtConfirmedBy());
        assertThat(b.getSchedule().getStatus()).isEqualTo(ScheduleStatus.COMPLETED);
        mockMvc.perform(get("/bookings/my").param("status", "COMPLETED")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].hasCheckIn").value(true))
                .andExpect(jsonPath("$.data.content[0].scheduleTitle").value(b.getSchedule().getTitle()))
                .andExpect(jsonPath("$.data.content[0].packageName").value(b.getPtMembership().getPackageName()))
                .andExpect(jsonPath("$.data.content[0].membershipId").value(b.getPtMembership().getId()));
        ptPost(path + "/confirm", employeeToken, "{}").andExpect(status().isConflict());
        assertThat(b.getPtCommission()).isNull();
        assertThat(b.earnedSessionPay()).isEqualTo(180000L);
        mockMvc.perform(get("/activity/inbox").header("Authorization", "Bearer " + adminToken))
                .andExpect(jsonPath("$.data[0].message").value(org.hamcrest.Matchers.containsString("Nhân viên đã xác nhận")));
        mockMvc.perform(get("/bookings").param("awaitingAttendance", "true")
                .param("scheduleId", b.getSchedule().getId().toString())
                .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(0));
        mockMvc.perform(get(url).param("month", month).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.completed").value(1))
                .andExpect(jsonPath("$.data.totalPay").value(180000));
    }

    @Test
    void gymVisitLinksOnlyTheFinishedPtSessionAndWaitsForLateTrainerReport() throws Exception {
        var coach = saveUser("pt.late@apex.gym", "0900001089", Role.TRAINER);
        String token = jwtTokenProvider.generateAccessToken(new CustomUserDetails(coach));
        Trainer trainer = new Trainer();
        trainer.setCode("PT-LATE");
        trainer.setFullName("Test trainer");
        trainer.setUserId(coach.getId());
        em.persist(trainer);
        var booking = ptSession(trainer, false);
        var visit = new CheckIn();
        visit.setMember(testMember);
        visit.setMembership(booking.getPtMembership());
        visit.setCheckInTime(booking.getSchedule().getStartTime());
        visit.setMethod(CheckInMethod.QR);
        visit.setStatus(CheckInStatus.CHECKED_IN);
        em.persist(visit);
        em.flush();

        String path = "/pt/bookings/" + booking.getId();
        String checkout = "/checkin/" + visit.getId() + "/checkout";
        patchAs(checkout, employeeToken, "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pendingPtSessions[0].bookingId").value(booking.getId()))
                .andExpect(jsonPath("$.data.pendingPtSessions[0].report").isEmpty());
        assertThat(booking.getWorkoutVisitId()).isEqualTo(visit.getId());
        ptPost(path + "/confirm", employeeToken, "{}").andExpect(status().isConflict());
        assertThat(booking.earnedSessionPay()).isNull();
        ptPost(path + "/report", token, "{\"status\":\"COMPLETED\"}").andExpect(status().isOk());
        em.flush();
        mockMvc.perform(get("/checkin/history").param("memberId", testMember.getId().toString())
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].pendingPtSessions[0].report").value("COMPLETED"));
        assertThat(visit.getWorkoutConfirmedAt()).isNull();
        ptPost(path + "/confirm", employeeToken, "{}").andExpect(status().isOk());
        em.flush();
        assertThat(booking.earnedSessionPay()).isEqualTo(180000L);
        mockMvc.perform(get("/checkin/history").param("memberId", testMember.getId().toString())
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].workoutConfirmedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.content[0].pendingPtSessions").isEmpty());
    }

    private org.springframework.test.web.servlet.ResultActions patchAs(String path, String token, String json)
            throws Exception {
        return mockMvc.perform(patch(path)
                .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void adminCanSeparateOverdueOrderWithoutErasingUnresolvedReceipt() throws Exception {
        Membership other = em.find(Membership.class, pendingMembershipId2);
        other.setStatus(MembershipStatus.CANCELLED);
        var qr = createPendingQr(pendingMembershipId1);
        qr.setStatus(PaymentStatus.EXPIRED);
        var pass = qr.getMembership();
        pass.setOrderExpiresAt(LocalDateTime.now().minusDays(1));
        PaymentWebhookLog log = new PaymentWebhookLog();
        log.setPayment(qr);
        log.setProvider("SEPAY");
        log.setProviderTransactionId("AUDIT-MISSING-TIME");
        log.setAuthenticated(true);
        log.setResult(WebhookResult.REVIEW_REQUIRED);
        log.setPayload("{}");
        em.persist(log);
        em.flush();
        em.clear();
        String endpoint = "/memberships/" + pass.getId();
        String reason = "{\"reason\":\"Bank statement review remains open\"}";
        mockMvc.perform(get("/payments/history").param("membershipId", pass.getId().toString())
                .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].needsReview").value(true));
        patchAs(endpoint + "/cancel", adminToken, reason).andExpect(status().isConflict());
        patchAs(endpoint + "/close-review", memberToken, reason).andExpect(status().isForbidden());
        patchAs(endpoint + "/close-review", employeeToken, reason).andExpect(status().isForbidden());
        patchAs(endpoint + "/close-review", adminToken, reason).andExpect(status().isOk());
        assertThat(paymentRepository.countUnsettledReceipts(pass.getId())).isOne();
        assertThat(em.find(Membership.class, pass.getId()).getStatus()).isEqualTo(MembershipStatus.CANCELLED);
        ptPost("/memberships", memberToken, "{\"packageId\":" + testPkg.getId() + "}").andExpect(status().isCreated());
        assertThat(em.find(Payment.class, qr.getId()).getStatus()).isEqualTo(PaymentStatus.EXPIRED);
    }

    @Test
    void lockingAccountStopsStaffSalesAndKeepsIncomingMoneyUnderReview() throws Exception {
        var qr = createPendingQr(pendingMembershipId1);
        patchAs("/users/" + testMember.getUser().getId() + "/status", adminToken, "{\"status\":\"LOCKED\"}")
                .andExpect(status().isOk());
        ptPost("/payments/create-qr", employeeToken, "{\"membershipId\":" + pendingMembershipId2 + "}")
                .andExpect(status().isConflict());
        ptPost("/memberships", employeeToken, "{\"memberId\":" + testMember.getId() +
                ",\"packageId\":" + testPkg.getId() + "}").andExpect(status().isBadRequest());
        ptPost("/bookings", employeeToken, "{\"memberId\":" + testMember.getId() +
                ",\"scheduleId\":9876543}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("khóa")));
        assertThat(sendSignedTransfer(buildRawSepayJson(781234L, SYNTHETIC_MB_ACC, "in", 2400000L,
                qr.getPaymentCode(), "REF-LOCKED"))).isEqualTo(WebhookResult.REVIEW_REQUIRED);
        assertThat(qr.getMembership().getStatus()).isEqualTo(MembershipStatus.PENDING);
        assertThat(qr.getReceivedAmount()).isEqualTo(2400000L);
        assertThat(paymentRepository.hasConfirmedPayment(pendingMembershipId1)).isFalse();
    }

    @Test
    void retiredOperationsHaveNoRegisteredMvcHandlers() {
        var routes = requestMappingHandlerMapping.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPatternValues().stream()).toList();
        assertThat(routes).contains("/pt/bookings/{id}/confirm", "/pt/bookings/{id}/verify",
                "/memberships/{id}/request-cancellation", "/memberships/{id}/freeze")
                .noneMatch(route -> route.contains("refund") || route.contains("return-request")
                        || route.contains("payouts") || route.contains("adjustment"))
                .doesNotContain("/pt/bookings/{id}/rating", "/pt/trainers/{id}/payouts", "/pt/my/bank-account",
                        "/pt/trainers/{id}/bank-requests/{requestId}/review", "/payments/{id}/refund/{requestId}/qr");
    }

        @Test
    void sessionPaySurvivesCancellationOnlyAfterTheSessionEnds() throws Exception {
                Trainer trainer = new Trainer();
                trainer.setCode("PT-CANCEL");
                trainer.setFullName("Test trainer");
                em.persist(trainer);
                Booking b = ptSession(trainer, true);
                recordVisit(b);
                b.getPtMembership().setStatus(com.gymmanagement.enums.membership.MembershipStatus.CANCELLED);
                var end = b.getSchedule().getEndTime();
                var path = "/pt/bookings/" + b.getId() + "/verify";
                var outcome = "{\"status\":\"COMPLETED\",\"reason\":\"Đã đối chiếu lịch\"}";
                b.getPtMembership().setCancelledAt(end.minusSeconds(1));
                ptPost(path, adminToken, outcome).andExpect(status().isConflict());
                b.getPtMembership().setCancelledAt(end.plusSeconds(1));
                ptPost(path, adminToken, outcome).andExpect(status().isOk());
        assertThat(b.earnedSessionPay()).isEqualTo(180000L);
        }

        @Test
    void cannotPayForLessonOutsidePurchasedDates() throws Exception {
                Trainer trainer = new Trainer();
                trainer.setCode("PT-DATES");
                trainer.setFullName("Test trainer");
                em.persist(trainer);
                Booking booking = ptSession(trainer, true);
                recordVisit(booking);
                booking.getPtMembership().setStartDate(LocalDate.now());
                ptPost("/pt/bookings/" + booking.getId() + "/verify", adminToken,
                        "{\"status\":\"COMPLETED\",\"reason\":\"Đã đối chiếu lịch\"}")
                        .andExpect(status().isConflict());
        assertThat(booking.earnedSessionPay()).isNull();
        }

        @Test
    void absenceWithoutRateSnapshotKeepsOriginalTerms() throws Exception {
                Trainer trainer = new Trainer();
                trainer.setCode("PT-NOSHOW");
                trainer.setFullName("Test trainer");
                em.persist(trainer);
                Booking b = ptSession(trainer, true);
                String path = "/pt/bookings/" + b.getId() + "/verify";
                ptPost(path, adminToken, "{\"status\":\"NO_SHOW\"}").andExpect(status().isBadRequest());
                String outcome = "{\"status\":\"NO_SHOW\",\"reason\":\"Đã đối chiếu lịch\"}";
                ptPost(path, employeeToken, outcome).andExpect(status().isForbidden());
                ptPost(path, adminToken, outcome).andExpect(status().isOk());
        assertThat(b.earnedSessionPay()).isNull();
        assertThat(b.getPtCommission()).isNull();
                assertThat(b.getPtOverrideReason()).isEqualTo("Đã đối chiếu lịch");
        }

        private org.springframework.test.web.servlet.ResultActions ptPost(String path, String jwt, String body)
                        throws Exception {
                return mockMvc.perform(post(path).header("Authorization", "Bearer " + jwt)
                        .contentType(MediaType.APPLICATION_JSON).content(body));
        }

    @Test
    void ptBookingsRequireLinkedTrainerAndOpenWorkProtectsBothRoles() throws Exception {
        Trainer trainer = new Trainer();
        trainer.setCode("PT-LINK");
        trainer.setFullName("Trainer");
        trainer.setSessionRate(120000L);
        em.persist(trainer);
        var pass = paidPass(true);
        var slot = availablePtSlot(trainer);
        ptPost("/bookings", memberToken, "{\"scheduleId\":" + slot.getId() + "}")
                .andExpect(status().isConflict());
        assertThat(pass.getPtSessionsRemaining()).isEqualTo(6);
        assertThat(slot.getBookedCount()).isZero();

        User coach = saveUser("pt.link@apex.gym", "0900001088", Role.TRAINER);
        trainer.setUserId(coach.getId());
        em.flush();
        em.refresh(trainer);
        var booking = reserveSlot(slot);
        for (Long userId : java.util.List.of(coach.getId(), testMember.getUser().getId())) {
            patchAs("/users/" + userId + "/role", adminToken, "{\"role\":\"EMPLOYEE\"}")
                    .andExpect(status().isConflict());
        }
        String oldName = coach.getFullName();
        mockMvc.perform(put("/users/" + coach.getId()).header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fullName":"Changed name","role":"EMPLOYEE"}
                        """)).andExpect(status().isConflict());
        assertThat(coach.getFullName()).isEqualTo(oldName);
        assertThat(testMember.getUser().getRole()).isEqualTo(Role.MEMBER);
        assertThat(coach.getRole()).isEqualTo(Role.TRAINER);
        assertThat(booking.getStatus().name()).isEqualTo("BOOKED");
        em.flush();
        em.refresh(pass);
        assertThat(pass.getPtSessionsRemaining()).isEqualTo(5);
    }

    @Test
    void mismatchedReceiptBlocksBookingAndCompletion() throws Exception {
        Trainer trainer = new Trainer();
        trainer.setCode("PT-MISMATCH");
        trainer.setFullName("Trainer");
        trainer.setSessionRate(120000L);
        trainer.setUserId(saveUser("pt.mismatch@apex.gym", "0900001087", Role.TRAINER).getId());
        em.persist(trainer);
        var pass = paidPass(true);
        var slot = availablePtSlot(trainer);
        var receipt = paymentRepository.findByPaymentCodeForUpdate("GYMPTSESSION").orElseThrow();
        receipt.setReceivedAmount(2399999L);
        ptPost("/bookings", memberToken, "{\"scheduleId\":" + slot.getId() + "}")
                .andExpect(status().isConflict());
        assertThat(pass.getPtSessionsRemaining()).isEqualTo(6);
        assertThat(slot.getBookedCount()).isZero();
        receipt.setReceivedAmount(2400000L);
        var otherPlan = em.createQuery("select p from GymPackage p where p.code='PT-05S'", GymPackage.class)
                .getSingleResult();
        receipt.setGymPackage(otherPlan);
        em.flush();
        assertThat(paymentRepository.hasConfirmedPayment(pass.getId())).isFalse();
        receipt.setGymPackage(testPkg);
        Booking booked = reserveSlot(slot);
        receipt.setReceivedAmount(2399999L);
        assertThat(booked.getPtCommission()).isNull();
        booked.getSchedule().setStartTime(LocalDateTime.now().minusHours(2));
        booked.getSchedule().setEndTime(LocalDateTime.now().minusHours(1));
        recordVisit(booked);
        ptPost("/pt/bookings/" + booked.getId() + "/verify", adminToken,
                "{\"status\":\"COMPLETED\",\"reason\":\"Checked\"}").andExpect(status().isConflict());
        assertThat(booked.earnedSessionPay()).isNull();
    }

        @Test
    void verifiedAbsenceUsesBothRatesAtBookingExactlyOnce() throws Exception {
                Trainer trainer = new Trainer();
                trainer.setCode("PT-BONUS");
                trainer.setFullName("Bonus trainer");
        trainer.setSessionRate(180000L);
        trainer.setUserId(saveUser("pt.bonus@apex.gym", "0900001088", Role.TRAINER).getId());
                em.persist(trainer);
                paidPass(false);
                Booking booked = reservePt(trainer);
        trainer.setSessionRate(350000L);
        trainer.setNoShowPercent(20);
        assertThat(booked.getPtSessionRate()).isEqualTo(180000L);
        assertThat(booked.getPtNoShowRate()).isEqualTo(50);
                Schedule slot = booked.getSchedule();
                slot.setStartTime(LocalDateTime.now().minusHours(2));
                slot.setEndTime(slot.getStartTime().plusMinutes(45));
                String path = "/pt/bookings/" + booked.getId() + "/verify";
                String absence = "{\"status\":\"NO_SHOW\",\"reason\":\"Confirmed\"}";
                ptPost(path, adminToken, absence).andExpect(status().isOk());
                ptPost(path, adminToken, absence).andExpect(status().isConflict());
        assertThat(booked.earnedSessionPay()).isEqualTo(90000L);
        mockMvc.perform(get("/statistics/operations").param("months", "2")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.trainers[?(@.id == " + trainer.getId() + ")].sessionPay",
                        org.hamcrest.Matchers.contains(90000)));
        assertThat(booked.getPtCommission()).isNull();
        }

        private Membership paidPass(boolean ptOnly) {
                var membership = membershipRepository.findById(pendingMembershipId1).orElseThrow();
                Payment paid = new Payment();
                paid.setPaymentCode("GYMPTSESSION");
                paid.setMembership(membership);
                paid.setMember(testMember);
                paid.setGymPackage(testPkg);
                paid.setAmount(2400000L);
                paid.setReceivedAmount(2400000L);
                paid.setMethod(PaymentMethod.MB_BANK);
                paid.setStatus(PaymentStatus.SUCCESS);
                paid.setPaidAt(LocalDateTime.now().minusDays(10));
                paid.setProvider("SEPAY");
                paid.setProviderTransactionId("PT-RECEIPT");
                em.persist(paid);
                PaymentWebhookLog log = new PaymentWebhookLog();
                log.setPayment(paid);
                log.setProvider(paid.getProvider());
                log.setProviderTransactionId(paid.getProviderTransactionId());
                log.setAuthenticated(true);
                log.setResult(WebhookResult.PROCESSED);
                log.setPayload("{}");
                em.persist(log);
                membership.setPtOnly(ptOnly);
                membership.setPtSessionsIncluded(6);
                membership.setStatus(MembershipStatus.ACTIVE);
                membership.setStartDate(LocalDate.now().minusDays(10));
                membership.setEndDate(LocalDate.now().plusDays(79));
                return membership;
        }

        private void recordVisit(Booking booking) {
                CheckIn visit = new CheckIn();
                visit.setMember(booking.getMember());
                visit.setBooking(booking);
                visit.setMembership(booking.getPtMembership());
                visit.setCheckInTime(booking.getSchedule().getStartTime());
                visit.setWorkoutConfirmedAt(booking.getSchedule().getEndTime());
                visit.setWorkoutConfirmedBy(userRepository.findByEmailIgnoreCase("admin.pay.test@apex.gym").orElseThrow().getId());
                visit.setCheckOutTime(booking.getSchedule().getEndTime());
                visit.setStatus(CheckInStatus.CHECKED_OUT);
                visit.setMethod(CheckInMethod.QR);
                em.persist(visit);
                booking.setWorkoutVisitId(visit.getId());
                em.flush();
        }

        private Booking ptSession(Trainer trainer, boolean ptOnly) {
                Membership membership = paidPass(ptOnly);
                Room room = new Room();
                room.setCode("R-PT-PAY");
                room.setName("PT Pay Room");
                room.setRoomType(RoomType.PT_VIP);
                room.setCapacity(1);
                em.persist(room);
                Schedule s = new Schedule();
                s.setTrainer(trainer);
                s.setPersonalTraining(true);
                s.setTitle("PT Test");
                s.setRoom(room);
                s.setStartTime(LocalDateTime.now().minusDays(1));
                s.setEndTime(s.getStartTime().plusMinutes(45));
                s.setCapacity(1);
                s.setBookedCount(1);
                em.persist(s);
        Booking b = new Booking();
        b.setPtTrainerId(trainer.getId());
        b.setPtSessionRate(trainer.getSessionRate() == null ? 180000L : trainer.getSessionRate());
                b.setSchedule(s);
                b.setBookingCode("BK-PT-PAY");
                b.setMember(testMember);
                b.setPtMembership(membership);
                em.persist(b);
                em.flush();
                return b;
        }

        private Payment createPendingQr(Long membershipId) throws Exception {
                var response = mockMvc.perform(post("/payments/create-qr")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateQrPaymentRequest(membershipId, null))))
                        .andExpect(status().isCreated()).andReturn().getResponse();
                long id = objectMapper.readTree(response.getContentAsString()).path("data").path("id").asLong();
                return paymentRepository.findById(id).orElseThrow();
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
                                .andReturn();

                JsonNode qrJson = objectMapper.readTree(qrRes.getResponse().getContentAsString()).path("data");
                long paymentId = qrJson.path("id").asLong();
                String paymentCode = qrJson.path("paymentCode").asString();
                assertThat(qrJson.path("qrImageUrl").asString())
                                .isNotEmpty()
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

                mockMvc.perform(post("/sepay/webhook")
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
                mockMvc.perform(post("/sepay/webhook")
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
                mockMvc.perform(post("/sepay/webhook")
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
                MvcResult okRes = mockMvc.perform(post("/sepay/webhook")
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
                mockMvc.perform(post("/sepay/webhook")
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
        void renewalAfterExpiryStartsTodayAndDuplicateWebhookCannotExtendItAgain() throws Exception {
                User renewUser = saveUser("renew.pay.test@apex.gym", "0900001099", Role.MEMBER);
                Member renewMember = new Member();
                renewMember.setUser(renewUser);
                renewMember.setMemberCode("APX-PAY-RNW");
                renewMember.setJoinDate(LocalDate.now());
                renewMember.setStatus(MemberStatus.ACTIVE);
                renewMember.setCheckinToken("tok-pay-rnw");
                renewMember = memberRepository.save(renewMember);
                String renewMemberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(renewUser));

                LocalDate today = LocalDate.now();
                Membership expired = savePendingMembership(renewMember, testPkg);
                expired.setStartDate(today.minusDays(96));
                expired.setEndDate(today.minusDays(7));
                expired.setStatus(MembershipStatus.EXPIRED);
                membershipRepository.saveAndFlush(expired);

                MvcResult renewRes = mockMvc.perform(put("/memberships/{id}/renew", expired.getId())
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

                mockMvc.perform(post("/sepay/webhook")
                                .header(PaymentWebhookController.HEADER_SEPAY_SIGNATURE, sig)
                                .header(PaymentWebhookController.HEADER_SEPAY_TIMESTAMP, String.valueOf(ts))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(rawJson))
                                .andExpect(status().isOk())
                                .andExpect(content().json("{\"success\":true}"));

                Membership renewedAfterPay = membershipRepository.findById(renewedMsId).orElseThrow();
                LocalDate expectedEnd = today.plusDays(89);
                assertThat(renewedAfterPay.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
                assertThat(renewedAfterPay.getStartDate()).isEqualTo(today);
                assertThat(renewedAfterPay.getEndDate()).isEqualTo(expectedEnd);

                // Gửi trùng trong cửa sổ tức thời -> trả 200 {"success":true}, DB ghi
                // DUPLICATE, không cộng ngày lần 2
                mockMvc.perform(post("/sepay/webhook")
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

                mockMvc.perform(post("/sepay/webhook")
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

                mockMvc.perform(post("/payments/create-qr").header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(
                                        new CreateQrPaymentRequest(pendingMembershipId2, null))))
                                .andExpect(status().isConflict());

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

                mockMvc.perform(post("/sepay/webhook")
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

                mockMvc.perform(get("/statistics/dashboard").header("Authorization", "Bearer " + memberToken))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.member.paymentNeedsReview").value(true));

                // Dữ liệu lịch sử vẫn đọc được sau khi bỏ chức năng hoàn tiền.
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

        }

        @Test
        void retiredRefundDebitCannotChangePaymentOrMembership() {
                assertThat(sendSignedTransfer(buildRawSepayJson(997715L, SYNTHETIC_MB_ACC, "out", 500000L,
                        "RF0123456789ABCDEF01", "FT997715"))).isEqualTo(WebhookResult.IGNORED);
                assertThat(membershipRepository.findById(pendingMembershipId1).orElseThrow().getStatus())
                        .isEqualTo(MembershipStatus.PENDING);
        }

        private WebhookResult sendSignedTransfer(String json) {
                long timestamp = Instant.now().getEpochSecond();
                String signature = PaymentWebhookService.computeSepaySignature(HMAC_SECRET, timestamp, json);
                return paymentWebhookService.handleSepayWebhook(json, signature, Long.toString(timestamp)).result();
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
                                        mockMvc.perform(post("/sepay/webhook")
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
                                {"id":%d,"gateway":"MBBank","transactionDate":"%s","accountNumber":"%s","subAccount":"","code":null,"content":"%s","transferType":"%s","description":"%s","transferAmount":%d,"accumulated":50000000,"referenceCode":"%s"}"""
                                .formatted(id, LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                                                accountNumber, content, transferType, content, transferAmount,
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
