package com.gymmanagement;

import com.gymmanagement.dto.request.CancelMembershipRequest;
import com.gymmanagement.dto.request.CheckInScanRequest;
import com.gymmanagement.dto.request.CreateBookingRequest;
import com.gymmanagement.dto.request.CreateMembershipRequest;
import com.gymmanagement.dto.request.CreateQrPaymentRequest;
import com.gymmanagement.dto.request.RenewMembershipRequest;
import com.gymmanagement.dto.request.SepayWebhookRequest;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.entity.PaymentWebhookLog;
import com.gymmanagement.entity.Room;
import com.gymmanagement.entity.Schedule;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.CheckInMethod;
import com.gymmanagement.enums.MemberStatus;
import com.gymmanagement.enums.MembershipStatus;
import com.gymmanagement.enums.PackageStatus;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.RoomStatus;
import com.gymmanagement.enums.RoomType;
import com.gymmanagement.enums.ScheduleStatus;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.enums.WebhookResult;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.PackageRepository;
import com.gymmanagement.repository.PaymentRepository;
import com.gymmanagement.repository.PaymentWebhookLogRepository;
import com.gymmanagement.repository.RoomRepository;
import com.gymmanagement.repository.ScheduleRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.scheduler.MembershipExpiryScheduler;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.JwtTokenProvider;
import com.gymmanagement.service.MembershipService;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
                "app.payment.mb-bank.bank-code=MBBank",
                "app.payment.mb-bank.account-number=000000000123",
                "app.payment.mb-bank.account-name=SYNTHETIC TEST HOLDER",
                "app.sepay.webhook-api-key=test-sepay-webhook-secret"
})
class MembershipIntegrationTest {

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
        private RoomRepository roomRepository;
        @Autowired
        private ScheduleRepository scheduleRepository;
        @Autowired
        private PlatformTransactionManager transactionManager;
        @Autowired
        private MembershipService membershipService;
        @Autowired
        private MembershipExpiryScheduler membershipExpiryScheduler;
        @Autowired
        private PasswordEncoder passwordEncoder;
        @Autowired
        private JwtTokenProvider jwtTokenProvider;

        private String adminToken;
        private String employeeToken;
        private String memberToken;
        private Long member1Id;
        private Long member2Id;
        private Long activePackageId;

        @BeforeEach
        void setUp() {
                cleanupSetUpFixtures();
                User admin = saveUser("admin.mship.test@apex.gym", "0900000401", Role.ADMIN);
                User employee = saveUser("emp.mship.test@apex.gym", "0900000402", Role.EMPLOYEE);
                User mUser1 = saveUser("mem1.mship.test@apex.gym", "0900000403", Role.MEMBER);
                User mUser2 = saveUser("mem2.mship.test@apex.gym", "0900000404", Role.MEMBER);

                member1Id = saveMember(mUser1, "APX-MS-01", "tok-ms-1").getId();
                member2Id = saveMember(mUser2, "APX-MS-02", "tok-ms-2").getId();

                GymPackage pkg = new GymPackage();
                pkg.setCode("MS-PKG-01");
                pkg.setName("Membership Test Pkg");
                pkg.setPrice(new BigDecimal("1200000"));
                pkg.setDurationDays(30);
                pkg.setDurationMonths(1);
                pkg.setStatus(PackageStatus.ACTIVE);
                activePackageId = packageRepository.save(pkg).getId();

                adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
                employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(employee));
                memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(mUser1));
        }

        @Test
        void membershipCreateActivateRenewAndCancelFlow() throws Exception {
                // Member creates own PENDING membership
                MvcResult createRes = mockMvc.perform(post("/memberships")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateMembershipRequest(null, activePackageId, "Tự đăng ký"))))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.data.status").value("PENDING"))
                                .andExpect(jsonPath("$.data.priceAtPurchase").value(1200000))
                                .andReturn();

                long membershipId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                                .path("data").path("id").asLong();

                // Member views own list
                mockMvc.perform(get("/memberships/my")
                                .header("Authorization", "Bearer " + memberToken))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.totalElements").value(1));

                // Activate via service (simulating confirmed payment)
                Membership activated = membershipService.activateMembership(membershipId);
                assertThat(activated.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
                assertThat(membershipService.hasValidMembership(member1Id)).isTrue();

                // Renew creates PENDING child
                MvcResult renewRes = mockMvc.perform(put("/memberships/{id}/renew", membershipId)
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new RenewMembershipRequest(activePackageId, "Gia hạn"))))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.data.status").value("PENDING"))
                                .andExpect(jsonPath("$.data.renewedFromId").value(membershipId))
                                .andReturn();

                long renewedId = objectMapper.readTree(renewRes.getResponse().getContentAsString())
                                .path("data").path("id").asLong();

                // Member can cancel their own PENDING renewal
                mockMvc.perform(patch("/memberships/{id}/cancel", renewedId)
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CancelMembershipRequest("Hủy gia hạn"))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

                // Employee can list all memberships
                mockMvc.perform(get("/memberships")
                                .header("Authorization", "Bearer " + employeeToken)
                                .param("memberId", String.valueOf(member1Id)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.totalElements").value(2));
        }

        @Test
        void membershipAuthorizationAndExpiryCheck() throws Exception {
                // Admin creates membership for member2
                MvcResult res2 = mockMvc.perform(post("/memberships")
                                .header("Authorization", "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateMembershipRequest(member2Id, activePackageId, null))))
                                .andExpect(status().isCreated())
                                .andReturn();
                long member2MembershipId = objectMapper.readTree(res2.getResponse().getContentAsString())
                                .path("data").path("id").asLong();

                // Member1 cannot view member2's membership or list all memberships
                mockMvc.perform(get("/memberships/{id}", member2MembershipId)
                                .header("Authorization", "Bearer " + memberToken))
                                .andExpect(status().isForbidden());

                mockMvc.perform(get("/memberships")
                                .header("Authorization", "Bearer " + memberToken))
                                .andExpect(status().isForbidden());

                mockMvc.perform(get("/memberships"))
                                .andExpect(status().isUnauthorized());

                // Test overdue expiry
                Membership m2 = membershipRepository.findById(member2MembershipId).orElseThrow();
                m2.setStatus(MembershipStatus.ACTIVE);
                m2.setStartDate(LocalDate.now().minusDays(40));
                m2.setEndDate(LocalDate.now().minusDays(1));
                membershipRepository.saveAndFlush(m2);

                int expiredCount = membershipService.expireOverdueMemberships();
                assertThat(expiredCount).isGreaterThanOrEqualTo(1);
        }

        @Test
        void oldMembershipActiveAndRenewedStartsNextMonthHandlesCheckInAndBookingCorrectly() throws Exception {
                // 1. Member1 creates and activates current membership (today .. today+29)
                MvcResult createRes = mockMvc.perform(post("/memberships")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CreateMembershipRequest(null,
                                                activePackageId, "Gói tháng hiện tại"))))
                                .andExpect(status().isCreated())
                                .andReturn();
                long currentMsId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                                .path("data").path("id").asLong();

                Membership currentMs = membershipService.activateMembership(currentMsId);
                LocalDate today = LocalDate.now();
                assertThat(currentMs.getStartDate()).isEqualTo(today);
                assertThat(currentMs.getEndDate()).isEqualTo(today.plusDays(29));

                // Cannot create a parallel new membership while an ACTIVE membership exists
                // (ERR-07)
                mockMvc.perform(post("/memberships")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateMembershipRequest(null, activePackageId, "Mua trùng"))))
                                .andExpect(status().isConflict());

                // 2. Early renewal creates PENDING and activates for next month (today+30 ..
                // today+59)
                GymPackage nextPkg = new GymPackage();
                nextPkg.setCode("MS-PKG-NEXT");
                nextPkg.setName("Next Month VIP Pkg");
                nextPkg.setPrice(new BigDecimal("1500000"));
                nextPkg.setDurationDays(30);
                nextPkg.setDurationMonths(1);
                nextPkg.setStatus(PackageStatus.ACTIVE);
                Long nextPkgId = packageRepository.save(nextPkg).getId();

                MvcResult renewRes = mockMvc.perform(put("/memberships/{id}/renew", currentMsId)
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new RenewMembershipRequest(nextPkgId, "Gia hạn sớm tháng sau"))))
                                .andExpect(status().isCreated())
                                .andReturn();
                long renewedMsId = objectMapper.readTree(renewRes.getResponse().getContentAsString())
                                .path("data").path("id").asLong();

                Membership renewedMs = membershipService.activateMembership(renewedMsId);
                assertThat(renewedMs.getStartDate()).isEqualTo(today.plusDays(30));
                assertThat(renewedMs.getEndDate()).isEqualTo(today.plusDays(59));

                // Verify validForUse on both memberships via API
                mockMvc.perform(get("/memberships/{id}", currentMsId)
                                .header("Authorization", "Bearer " + memberToken))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.validForUse").value(true));

                mockMvc.perform(get("/memberships/{id}", renewedMsId)
                                .header("Authorization", "Bearer " + memberToken))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.validForUse").value(false));

                // 3. Check-in today uses the current active membership ("Membership Test Pkg"),
                // NOT the future one ("Next Month VIP Pkg")
                mockMvc.perform(post("/checkin/scan")
                                .header("Authorization", "Bearer " + employeeToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CheckInScanRequest("GYM_QR:tok-ms-1", CheckInMethod.QR, null))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.allowed").value(true))
                                .andExpect(jsonPath("$.data.membershipId").value(currentMsId))
                                .andExpect(jsonPath("$.data.packageName").value("Membership Test Pkg"));

                // 4. Member2 only has a future membership starting next month -> check-in today
                // is DENIED & booking tomorrow is REJECTED
                Member m2 = memberRepository.findById(member2Id).orElseThrow();
                Membership futureOnly = new Membership();
                futureOnly.setMember(m2);
                futureOnly.setGymPackage(nextPkg);
                futureOnly.setPackageName(nextPkg.getName());
                futureOnly.setDurationDays(30);
                futureOnly.setDurationMonths(1);
                futureOnly.setPriceAtPurchase(nextPkg.getPrice());
                futureOnly.setStartDate(today.plusDays(30));
                futureOnly.setEndDate(today.plusDays(59));
                futureOnly.setStatus(MembershipStatus.ACTIVE);
                membershipRepository.saveAndFlush(futureOnly);

                assertThat(membershipService.hasValidMembership(member2Id)).isFalse();

                mockMvc.perform(post("/checkin/scan")
                                .header("Authorization", "Bearer " + employeeToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CheckInScanRequest("GYM_QR:tok-ms-2", CheckInMethod.QR, null))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.allowed").value(false))
                                .andExpect(jsonPath("$.data.status").value("DENIED"));

                Room room = new Room();
                room.setCode("R-MS-01");
                room.setName("Room Validity Test");
                room.setRoomType(RoomType.YOGA);
                room.setCapacity(10);
                room.setStatus(RoomStatus.ACTIVE);
                room = roomRepository.save(room);

                Schedule tomorrowSchedule = new Schedule();
                tomorrowSchedule.setTitle("Lớp Ngày Mai");
                tomorrowSchedule.setRoom(room);
                tomorrowSchedule.setStartTime(LocalDateTime.now().plusDays(1));
                tomorrowSchedule.setEndTime(LocalDateTime.now().plusDays(1).plusHours(1));
                tomorrowSchedule.setCapacity(10);
                tomorrowSchedule.setBookedCount(0);
                tomorrowSchedule.setStatus(ScheduleStatus.SCHEDULED);
                tomorrowSchedule = scheduleRepository.save(tomorrowSchedule);

                Schedule nextMonthSchedule = new Schedule();
                nextMonthSchedule.setTitle("Lớp Tháng Sau");
                nextMonthSchedule.setRoom(room);
                nextMonthSchedule.setStartTime(today.plusDays(35).atTime(18, 0));
                nextMonthSchedule.setEndTime(today.plusDays(35).atTime(19, 0));
                nextMonthSchedule.setCapacity(10);
                nextMonthSchedule.setBookedCount(0);
                nextMonthSchedule.setStatus(ScheduleStatus.SCHEDULED);
                nextMonthSchedule = scheduleRepository.save(nextMonthSchedule);

                // Member2 cannot book tomorrow (before futureOnly.startDate)
                mockMvc.perform(post("/bookings")
                                .header("Authorization", "Bearer " + employeeToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateBookingRequest(member2Id, tomorrowSchedule.getId(), null))))
                                .andExpect(status().isBadRequest());

                // Member1 can book nextMonthSchedule because renewedMs covers today+35
                mockMvc.perform(post("/bookings")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateBookingRequest(null, nextMonthSchedule.getId(), null))))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.data.status").value("BOOKED"));
        }

        @Test
        void cancelPendingMembershipFailsQrPaymentAndLateWebhookCannotActivateIt() throws Exception {
                // 1. Member creates PENDING membership
                MvcResult createRes = mockMvc.perform(post("/memberships")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateMembershipRequest(null, activePackageId, "Đăng ký chờ QR"))))
                                .andExpect(status().isCreated())
                                .andReturn();
                long membershipId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                                .path("data").path("id").asLong();

                // 2. Member creates QR payment (PENDING)
                MvcResult qrRes = mockMvc.perform(post("/payments/create-qr")
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateQrPaymentRequest(membershipId, "QR Payment"))))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.data.status").value("PENDING"))
                                .andReturn();
                JsonNode qrData = objectMapper.readTree(qrRes.getResponse().getContentAsString()).path("data");
                long paymentId = qrData.path("id").asLong();
                String paymentCode = qrData.path("paymentCode").asString();

                // 3. Member cancels PENDING membership -> linked QR payment transitions to
                // FAILED in same transaction
                mockMvc.perform(patch("/memberships/{id}/cancel", membershipId)
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CancelMembershipRequest("Đổi gói khác"))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

                Payment cancelledPayment = paymentRepository.findById(paymentId).orElseThrow();
                assertThat(cancelledPayment.getStatus()).isEqualTo(PaymentStatus.FAILED);
                assertThat(cancelledPayment.getFailureReason()).contains("đã bị hủy");

                // 4. Late SePay webhook arrives after Membership is CANCELLED -> returns strict
                // {"success":true}, Membership stays CANCELLED, and Payment moves to
                // REVIEW_REQUIRED with full bank details
                SepayWebhookRequest lateWebhook = new SepayWebhookRequest(
                                888901L, "MBBank", "2026-11-30 10:30:00", "000000000123",
                                null, "CHUYEN KHOAN " + paymentCode, "in", new BigDecimal("1200000"),
                                new BigDecimal("1200000"), null, "REF888901", "");

                mockMvc.perform(post("/payments/webhook/sepay")
                                .header("Authorization", "Apikey test-sepay-webhook-secret")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(lateWebhook)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.success").value(true))
                                .andExpect(jsonPath("$.result").doesNotExist());

                assertThat(membershipRepository.findById(membershipId).orElseThrow().getStatus())
                                .isEqualTo(MembershipStatus.CANCELLED);
                Payment reviewPayment = paymentRepository.findById(paymentId).orElseThrow();
                assertThat(reviewPayment.getStatus()).isEqualTo(PaymentStatus.REVIEW_REQUIRED);
                assertThat(reviewPayment.getProvider()).isEqualTo("SEPAY");
                assertThat(reviewPayment.getProviderTransactionId()).isEqualTo("888901");
                assertThat(reviewPayment.getBankReferenceCode()).isEqualTo("REF888901");
                assertThat(reviewPayment.getReceivedAmount()).isEqualTo(1200000L);
                assertThat(reviewPayment.getFailureReason()).isNotBlank();

                // 5. Duplicate delivery of same SePay transaction is idempotent (DUPLICATE) and
                // does not re-process
                mockMvc.perform(post("/payments/webhook/sepay")
                                .header("Authorization", "Apikey test-sepay-webhook-secret")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(lateWebhook)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.success").value(true));

                List<WebhookResult> logResults = webhookLogRepository.findAll().stream()
                                .filter(l -> "888901".equals(l.getProviderTransactionId()))
                                .map(PaymentWebhookLog::getResult)
                                .toList();
                assertThat(logResults).containsExactly(WebhookResult.REVIEW_REQUIRED, WebhookResult.DUPLICATE);
        }

        @Test
        void startupExpiryCatchUpAndRejectCancellingOverdueActiveMembership() throws Exception {
                LocalDate today = LocalDate.now(MembershipService.DEFAULT_APP_ZONE);
                Member m1 = memberRepository.findById(member1Id).orElseThrow();
                Member m2 = memberRepository.findById(member2Id).orElseThrow();
                GymPackage pkg = packageRepository.findById(activePackageId).orElseThrow();

                Membership overdueActive = new Membership();
                overdueActive.setMember(m1);
                overdueActive.setGymPackage(pkg);
                overdueActive.setPackageName(pkg.getName());
                overdueActive.setDurationDays(30);
                overdueActive.setDurationMonths(1);
                overdueActive.setPriceAtPurchase(pkg.getPrice());
                overdueActive.setStartDate(today.minusDays(35));
                overdueActive.setEndDate(today.minusDays(1));
                overdueActive.setStatus(MembershipStatus.ACTIVE);
                overdueActive = membershipRepository.saveAndFlush(overdueActive);

                // Trước khi Scheduler chạy, cả ADMIN và EMPLOYEE đều bị từ chối hủy gói ACTIVE
                // đã quá endDate (400 Bad Request)
                mockMvc.perform(patch("/memberships/{id}/cancel", overdueActive.getId())
                                .header("Authorization", "Bearer " + adminToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper
                                                .writeValueAsString(new CancelMembershipRequest("Hủy gói quá hạn"))))
                                .andExpect(status().isBadRequest());

                mockMvc.perform(patch("/memberships/{id}/cancel", overdueActive.getId())
                                .header("Authorization", "Bearer " + employeeToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper
                                                .writeValueAsString(new CancelMembershipRequest("Hủy gói quá hạn"))))
                                .andExpect(status().isBadRequest());

                // MEMBER vẫn bị chặn 403 trên gói ACTIVE (bảo toàn phân quyền)
                mockMvc.perform(patch("/memberships/{id}/cancel", overdueActive.getId())
                                .header("Authorization", "Bearer " + memberToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new CancelMembershipRequest("Tự hủy"))))
                                .andExpect(status().isForbidden());

                // Tạo thêm 1 gói ACTIVE còn hạn để đảm bảo quét bù khi khởi động không chạm
                // nhầm gói chưa hết hạn
                Membership validActive = new Membership();
                validActive.setMember(m2);
                validActive.setGymPackage(pkg);
                validActive.setPackageName(pkg.getName());
                validActive.setDurationDays(30);
                validActive.setDurationMonths(1);
                validActive.setPriceAtPurchase(pkg.getPrice());
                validActive.setStartDate(today.minusDays(5));
                validActive.setEndDate(today.plusDays(24));
                validActive.setStatus(MembershipStatus.ACTIVE);
                validActive = membershipRepository.saveAndFlush(validActive);

                // Giả lập ứng dụng khởi động lại sau mốc 00:05
                membershipExpiryScheduler.expireOverdueMembershipsOnStartup();
                membershipRepository.flush();

                // @Modifying clearAutomatically không bật sẵn nên kiểm tra qua DB hoặc clear
                // persistence context bằng truy vấn mới
                assertThat(membershipRepository.searchMemberships(null, member1Id, MembershipStatus.EXPIRED,
                                org.springframework.data.domain.PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
                assertThat(membershipRepository.searchMemberships(null, member2Id, MembershipStatus.ACTIVE,
                                org.springframework.data.domain.PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);

                // EMPLOYEE vẫn được phép hủy gói ACTIVE còn hiệu lực bình thường
                mockMvc.perform(patch("/memberships/{id}/cancel", validActive.getId())
                                .header("Authorization", "Bearer " + employeeToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CancelMembershipRequest("Nhân viên hủy hợp lệ"))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        }

        @Test
        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        void concurrentCancelMembershipAndSepayWebhookNeverDeadlocksAndMaintainsConsistentState() throws Exception {
                TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                int rounds = 4;

                for (int round = 0; round < rounds; round++) {
                        final int roundIdx = round;
                        String suffix = System.nanoTime() + "_" + roundIdx;
                        long sepayTxId = 950000L + (System.nanoTime() % 40000L) + roundIdx;

                        Object[] fixture = txTemplate.execute(status -> {
                                User memU = saveUser("race.cw." + suffix + "@apex.gym",
                                                "097" + String.format("%07d",
                                                                (int) (Math.abs(System.nanoTime()) % 10_000_000L)),
                                                Role.MEMBER);
                                Member mem = saveMember(memU, "APX-CW-" + roundIdx + "-" + suffix.substring(0, 4),
                                                "tok-cw-" + suffix);

                                GymPackage pkg = new GymPackage();
                                pkg.setCode("CW-PKG-" + roundIdx + "-" + suffix.substring(0, 4));
                                pkg.setName("Race Cancel Webhook Pkg");
                                pkg.setPrice(new BigDecimal("1200000"));
                                pkg.setDurationDays(30);
                                pkg.setDurationMonths(1);
                                pkg.setStatus(PackageStatus.ACTIVE);
                                pkg = packageRepository.save(pkg);

                                Membership ms = new Membership();
                                ms.setMember(mem);
                                ms.setGymPackage(pkg);
                                ms.setPackageName(pkg.getName());
                                ms.setDurationDays(30);
                                ms.setDurationMonths(1);
                                ms.setPriceAtPurchase(pkg.getPrice());
                                ms.setStatus(MembershipStatus.PENDING);
                                ms = membershipRepository.save(ms);

                                String payCode = ("GYMCW" + roundIdx + suffix.replaceAll("[^0-9]", "")).substring(0,
                                                15);
                                Payment pay = new Payment();
                                pay.setPaymentCode(payCode);
                                pay.setTransferContent(payCode);
                                pay.setMembership(ms);
                                pay.setMember(mem);
                                pay.setGymPackage(pkg);
                                pay.setAmount(1200000L);
                                pay.setMethod(com.gymmanagement.enums.PaymentMethod.MB_BANK);
                                pay.setProvider("SEPAY");
                                pay.setBankCode("MBBank");
                                pay.setBankAccountNo("000000000123");
                                pay.setStatus(PaymentStatus.PENDING);
                                pay.setExpiresAt(LocalDateTime.now().plusMinutes(15));
                                pay = paymentRepository.save(pay);

                                String memJwt = jwtTokenProvider.generateAccessToken(new CustomUserDetails(memU));
                                return new Object[] { memU.getId(), mem.getId(), pkg.getId(), ms.getId(), pay.getId(),
                                                payCode, memJwt };
                        });

                        Long userId = (Long) fixture[0];
                        Long memId = (Long) fixture[1];
                        Long pkgId = (Long) fixture[2];
                        Long msId = (Long) fixture[3];
                        Long payId = (Long) fixture[4];
                        String payCode = (String) fixture[5];
                        String memJwt = (String) fixture[6];

                        try {
                                ExecutorService pool = Executors.newFixedThreadPool(2);
                                CountDownLatch ready = new CountDownLatch(2);
                                CountDownLatch start = new CountDownLatch(1);

                                SepayWebhookRequest webhookPayload = new SepayWebhookRequest(
                                                sepayTxId, "MBBank", "2026-12-04 10:30:00", "000000000123",
                                                null, "MB " + payCode, "in", new BigDecimal("1200000"),
                                                new BigDecimal("5000000"), null, "FTCW" + sepayTxId, "");
                                String webhookJson = objectMapper.writeValueAsString(webhookPayload);

                                Future<Integer> cancelFuture = pool.submit(() -> {
                                        ready.countDown();
                                        start.await(5, TimeUnit.SECONDS);
                                        return mockMvc.perform(patch("/memberships/{id}/cancel", msId)
                                                        .header("Authorization", "Bearer " + memJwt)
                                                        .contentType(MediaType.APPLICATION_JSON)
                                                        .content(objectMapper.writeValueAsString(
                                                                        new CancelMembershipRequest("Hủy đồng thời"))))
                                                        .andReturn()
                                                        .getResponse()
                                                        .getStatus();
                                });

                                Future<Integer> webhookFuture = pool.submit(() -> {
                                        ready.countDown();
                                        start.await(5, TimeUnit.SECONDS);
                                        return mockMvc.perform(post("/payments/webhook/sepay")
                                                        .header("Authorization", "Apikey test-sepay-webhook-secret")
                                                        .contentType(MediaType.APPLICATION_JSON)
                                                        .content(webhookJson))
                                                        .andReturn()
                                                        .getResponse()
                                                        .getStatus();
                                });

                                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                                start.countDown();

                                int cancelHttp = cancelFuture.get(15, TimeUnit.SECONDS);
                                int webhookHttp = webhookFuture.get(15, TimeUnit.SECONDS);
                                pool.shutdownNow();

                                // Tuyệt đối không có lỗi 500 hay deadlock
                                assertThat(webhookHttp).isEqualTo(200);
                                assertThat(cancelHttp).isIn(200, 403);

                                txTemplate.executeWithoutResult(status -> {
                                        Membership finalMs = membershipRepository.findById(msId).orElseThrow();
                                        Payment finalPay = paymentRepository.findById(payId).orElseThrow();

                                        if (cancelHttp == 403) {
                                                // Nhánh 1: Webhook thắng khóa trước -> Membership ACTIVE, Payment
                                                // SUCCESS
                                                assertThat(finalMs.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
                                                assertThat(finalPay.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
                                                assertThat(finalPay.getProviderTransactionId())
                                                                .isEqualTo(String.valueOf(sepayTxId));
                                        } else {
                                                // Nhánh 2: Hủy thắng khóa trước -> Membership CANCELLED, Payment chuyển
                                                // REVIEW_REQUIRED đầy đủ thông tin
                                                assertThat(finalMs.getStatus()).isEqualTo(MembershipStatus.CANCELLED);
                                                assertThat(finalPay.getStatus())
                                                                .isEqualTo(PaymentStatus.REVIEW_REQUIRED);
                                                assertThat(finalPay.getProvider()).isEqualTo("SEPAY");
                                                assertThat(finalPay.getProviderTransactionId())
                                                                .isEqualTo(String.valueOf(sepayTxId));
                                                assertThat(finalPay.getBankReferenceCode())
                                                                .isEqualTo("FTCW" + sepayTxId);
                                                assertThat(finalPay.getReceivedAmount()).isEqualTo(1200000L);
                                                assertThat(finalPay.getFailureReason()).isNotBlank();
                                        }
                                });
                        } finally {
                                txTemplate.executeWithoutResult(status -> {
                                        webhookLogRepository.findAll().stream()
                                                        .filter(l -> String.valueOf(sepayTxId)
                                                                        .equals(l.getProviderTransactionId())
                                                                        || (l.getPayment() != null && l.getPayment()
                                                                                        .getId().equals(payId)))
                                                        .forEach(webhookLogRepository::delete);
                                        paymentRepository.deleteById(payId);
                                        membershipRepository.deleteById(msId);
                                        packageRepository.deleteById(pkgId);
                                        memberRepository.deleteById(memId);
                                        userRepository.deleteById(userId);
                                        cleanupSetUpFixtures();
                                });
                        }
                }
        }

        @Test
        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        void concurrentCreateMembershipForSameMemberAllowsOnlyOne() throws Exception {
                TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                String uniqueSuffix = String.valueOf(System.nanoTime());

                Long[] ids = txTemplate.execute(status -> {
                        User admin = saveUser("conc.admin." + uniqueSuffix + "@apex.gym",
                                        "0991" + uniqueSuffix.substring(Math.max(0, uniqueSuffix.length() - 6)),
                                        Role.ADMIN);
                        User memU = saveUser("conc.mem." + uniqueSuffix + "@apex.gym",
                                        "0992" + uniqueSuffix.substring(Math.max(0, uniqueSuffix.length() - 6)),
                                        Role.MEMBER);
                        Member mem = saveMember(memU,
                                        "APX-CC-" + uniqueSuffix.substring(Math.max(0, uniqueSuffix.length() - 5)),
                                        "tok-cc-" + uniqueSuffix);

                        GymPackage pkg = new GymPackage();
                        pkg.setCode("CC-PKG-" + uniqueSuffix.substring(Math.max(0, uniqueSuffix.length() - 5)));
                        pkg.setName("Concurrent Pkg");
                        pkg.setPrice(new BigDecimal("1000000"));
                        pkg.setDurationDays(30);
                        pkg.setDurationMonths(1);
                        pkg.setStatus(PackageStatus.ACTIVE);
                        pkg = packageRepository.save(pkg);

                        return new Long[] { admin.getId(), mem.getId(), pkg.getId() };
                });

                Long concAdminId = ids[0];
                Long concMemberId = ids[1];
                Long concPkgId = ids[2];

                try {
                        User concAdmin = userRepository.findById(concAdminId).orElseThrow();
                        String concAdminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(concAdmin));

                        int threads = 2;
                        ExecutorService executor = Executors.newFixedThreadPool(threads);
                        CountDownLatch ready = new CountDownLatch(threads);
                        CountDownLatch start = new CountDownLatch(1);
                        AtomicInteger createdCount = new AtomicInteger(0);
                        AtomicInteger conflictCount = new AtomicInteger(0);
                        List<Future<?>> futures = new ArrayList<>();

                        for (int i = 0; i < threads; i++) {
                                futures.add(executor.submit(() -> {
                                        ready.countDown();
                                        start.await(5, TimeUnit.SECONDS);
                                        int httpStatus = mockMvc.perform(post("/memberships")
                                                        .header("Authorization", "Bearer " + concAdminToken)
                                                        .contentType(MediaType.APPLICATION_JSON)
                                                        .content(objectMapper.writeValueAsString(
                                                                        new CreateMembershipRequest(concMemberId,
                                                                                        concPkgId, "Concurrent"))))
                                                        .andReturn()
                                                        .getResponse()
                                                        .getStatus();
                                        if (httpStatus == 201) {
                                                createdCount.incrementAndGet();
                                        } else if (httpStatus == 409) {
                                                conflictCount.incrementAndGet();
                                        }
                                        return null;
                                }));
                        }

                        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                        start.countDown();
                        for (Future<?> f : futures) {
                                f.get(10, TimeUnit.SECONDS);
                        }
                        executor.shutdownNow();

                        assertThat(createdCount.get()).isEqualTo(1);
                        assertThat(conflictCount.get()).isEqualTo(1);
                } finally {
                        txTemplate.executeWithoutResult(status -> {
                                membershipRepository.findAll().stream()
                                                .filter(m -> m.getMember().getId().equals(concMemberId))
                                                .forEach(membershipRepository::delete);
                                packageRepository.deleteById(concPkgId);
                                memberRepository.deleteById(concMemberId);
                                userRepository.findAll().stream()
                                                .filter(u -> u.getEmail().contains(uniqueSuffix))
                                                .forEach(userRepository::delete);
                                cleanupSetUpFixtures();
                        });
                }
        }

        private void cleanupSetUpFixtures() {
                TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                txTemplate.executeWithoutResult(status -> {
                        List<String> fixtureCodes = List.of("APX-MS-01", "APX-MS-02");
                        List<String> fixtureEmails = List.of(
                                        "admin.mship.test@apex.gym",
                                        "emp.mship.test@apex.gym",
                                        "mem1.mship.test@apex.gym",
                                        "mem2.mship.test@apex.gym");
                        membershipRepository.findAll().stream()
                                        .filter(m -> fixtureCodes.contains(m.getMember().getMemberCode())
                                                        || "MS-PKG-01".equals(m.getGymPackage().getCode()))
                                        .forEach(membershipRepository::delete);
                        packageRepository.findAll().stream()
                                        .filter(p -> "MS-PKG-01".equals(p.getCode()))
                                        .forEach(packageRepository::delete);
                        memberRepository.findAll().stream()
                                        .filter(m -> fixtureCodes.contains(m.getMemberCode()))
                                        .forEach(memberRepository::delete);
                        userRepository.findAll().stream()
                                        .filter(u -> fixtureEmails.contains(u.getEmail()))
                                        .forEach(userRepository::delete);
                        membershipRepository.flush();
                        packageRepository.flush();
                        memberRepository.flush();
                        userRepository.flush();
                });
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

        private Member saveMember(User user, String code, String token) {
                Member m = new Member();
                m.setUser(user);
                m.setMemberCode(code);
                m.setJoinDate(LocalDate.now());
                m.setStatus(MemberStatus.ACTIVE);
                m.setCheckinToken(token);
                return memberRepository.save(m);
        }
}
