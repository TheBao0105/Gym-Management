package com.gymmanagement;

import com.gymmanagement.dto.request.CheckInScanRequest;
import com.gymmanagement.entity.CheckIn;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.*;
import com.gymmanagement.repository.*;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.JwtTokenProvider;
import com.gymmanagement.service.CheckInService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CheckInIntegrationTest {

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
    private CheckInRepository checkInRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String employeeToken;
    private String memberToken;
    private String expiredMemberToken;

    private final String fixtureId = java.util.UUID.randomUUID().toString().substring(0, 8);
    private int phoneSequence = java.util.concurrent.ThreadLocalRandom.current().nextInt(10000000, 99000000);

    private void createMemberFixtures() {
        User employee = saveUser("emp.ci.test." + fixtureId + "@apex.gym", "09" + phoneSequence++, Role.EMPLOYEE);
        User memberUser = saveUser("mem.ci.test." + fixtureId + "@apex.gym", "09" + phoneSequence++, Role.MEMBER);
        User expiredUser = saveUser("exp.ci.test." + fixtureId + "@apex.gym", "09" + phoneSequence++, Role.MEMBER);

        Member activeMember = saveMember(memberUser, "APX-CI-01" + fixtureId, "ci-token-active" + fixtureId);
        saveMember(expiredUser, "APX-CI-02" + fixtureId, "ci-token-expired" + fixtureId);

        GymPackage pkg = new GymPackage();
        pkg.setCode("CI-PKG-01" + fixtureId);
        pkg.setName("CheckIn Pkg");
        pkg.setPrice(new BigDecimal("900000"));
        pkg.setDurationDays(30);
        pkg.setDurationMonths(1);
        pkg.setStatus(PackageStatus.ACTIVE);
        pkg = packageRepository.save(pkg);

        Membership ms = new Membership();
        ms.setMember(activeMember);
        ms.setGymPackage(pkg);
        ms.setPackageName(pkg.getName());
        ms.setDurationMonths(1);
        ms.setDurationDays(30);
        ms.setPriceAtPurchase(pkg.getPrice());
        ms.setStartDate(LocalDate.now());
        ms.setEndDate(LocalDate.now().plusDays(29));
        ms.setStatus(MembershipStatus.ACTIVE);
        membershipRepository.save(ms);

        employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(employee));
        memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(memberUser));
        expiredMemberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(expiredUser));
    }

    @Test
    void qrCheckInScanDuplicateCheckOutAndRotateFlow() throws Exception {
        createMemberFixtures();

        // 1. Member gets personal QR (JSON + PNG image)
        MvcResult qrRes = mockMvc.perform(get("/checkin/my-qr")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberCode").value("APX-CI-01" + fixtureId))
                .andExpect(jsonPath("$.data.qrPayload").value("GYM_QR:ci-token-active" + fixtureId))
                .andExpect(jsonPath("$.data.qrImageBase64").isNotEmpty())
                .andReturn();

        String qrPayload = objectMapper.readTree(qrRes.getResponse().getContentAsString())
                .path("data").path("qrPayload").asString();

        byte[] png = mockMvc.perform(get("/checkin/my-qr/image")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(png.length).isGreaterThan(100);
        var source = new BufferedImageLuminanceSource(ImageIO.read(new ByteArrayInputStream(png)));
        String scannedPayload = new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
        assertThat(scannedPayload).isEqualTo(qrPayload);

        // 2. Staff scans QR -> CHECKED_IN
        MvcResult scanRes = mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest(scannedPayload, CheckInMethod.QR, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(true))
                .andExpect(jsonPath("$.data.status").value("CHECKED_IN"))
                .andReturn();

        long checkInId = objectMapper.readTree(scanRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // 3. Duplicate scan before checkout -> DENIED
        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest(qrPayload, CheckInMethod.QR, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.status").value("DENIED"));

        // 4. Staff checks member out
        mockMvc.perform(patch("/checkin/{id}/checkout", checkInId)
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));

        // 4b. Re-scan immediately after checkout within 5-minute window -> DENIED (anti-duplicate 5m rule)
        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest(qrPayload, CheckInMethod.QR, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.status").value("DENIED"))
                .andExpect(jsonPath("$.data.denialReason").value(org.hamcrest.Matchers.containsString("5 phút")));

        // 5. Member rotates QR -> old QR no longer valid
        mockMvc.perform(post("/checkin/my-qr/rotate")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.qrPayload").value(org.hamcrest.Matchers.not("GYM_QR:ci-token-active" + fixtureId)));

        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest(qrPayload, CheckInMethod.QR, null))))
                .andExpect(status().isNotFound());

        // 6. Member views own history
        mockMvc.perform(get("/checkin/history")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3));
    }

    @Test
    void memberWorkoutHistoryPaginatesSuccessfulVisitsForCurrentMember() throws Exception {
        createMemberFixtures();

        Member member = memberRepository.findByMemberCodeWithUser("APX-CI-01" + fixtureId).orElseThrow();
        Member otherMember = memberRepository.findByMemberCodeWithUser("APX-CI-02" + fixtureId).orElseThrow();
        LocalDateTime firstVisit = LocalDateTime.of(2026, 1, 10, 8, 0);
        saveHistoryCheckIn(member, CheckInStatus.CHECKED_OUT, firstVisit);
        saveHistoryCheckIn(member, CheckInStatus.CHECKED_IN, firstVisit.plusDays(1));
        saveHistoryCheckIn(member, CheckInStatus.DENIED, firstVisit.plusDays(2));
        saveHistoryCheckIn(otherMember, CheckInStatus.CHECKED_OUT, firstVisit.plusDays(3));

        mockMvc.perform(get("/checkin/history")
                        .header("Authorization", "Bearer " + memberToken)
                        .param("memberId", otherMember.getId().toString())
                        .param("successfulOnly", "true")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.content[0].memberCode").value("APX-CI-01" + fixtureId))
                .andExpect(jsonPath("$.data.content[0].status").value("CHECKED_IN"));

        mockMvc.perform(get("/checkin/history")
                        .header("Authorization", "Bearer " + memberToken)
                        .param("successfulOnly", "true")
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].status").value("CHECKED_OUT"))
                .andExpect(jsonPath("$.data.content[0].checkOutTime").isNotEmpty());

        mockMvc.perform(get("/checkin/history")
                        .header("Authorization", "Bearer " + memberToken)
                        .param("status", "DENIED")
                        .param("successfulOnly", "true")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0))
                .andExpect(jsonPath("$.data.content").isEmpty());
    }

    @Test
    void expiredMemberDeniedAndRoleAccessChecks() throws Exception {
        createMemberFixtures();

        // Expired member gets QR and scans -> DENIED
        mockMvc.perform(get("/checkin/my-qr")
                        .header("Authorization", "Bearer " + expiredMemberToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest("GYM_QR:ci-token-expired" + fixtureId, CheckInMethod.QR, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.status").value("DENIED"));

        // Member cannot call /scan -> 403
        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest("GYM_QR:ci-token-active" + fixtureId, CheckInMethod.QR, null))))
                .andExpect(status().isForbidden());

        // Unauthenticated -> 401
        mockMvc.perform(get("/checkin/my-qr"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void scanBoundaryStatesLockedUserSuspendedMemberExpiredFutureAndCancelledMembership() throws Exception {
        createMemberFixtures();

        LocalDate today = LocalDate.now(CheckInService.DEFAULT_APP_ZONE);
        GymPackage pkg = packageRepository.findAll().stream()
                .filter(p -> ("CI-PKG-01" + fixtureId).equals(p.getCode()))
                .findFirst()
                .orElseThrow();

        // 1. QR giả / không tồn tại -> 404 Not Found
        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest("GYM_QR:forged-nonexistent-token", CheckInMethod.QR, null))))
                .andExpect(status().isNotFound());

        // 2. User không hoạt động (LOCKED) -> DENIED
        User lockedU = saveUser("locked.u.ci." + fixtureId + "@apex.gym", "09" + phoneSequence++, Role.MEMBER);
        lockedU.setStatus(UserStatus.LOCKED);
        userRepository.saveAndFlush(lockedU);
        saveMember(lockedU, "APX-CI-LOCKU" + fixtureId, "ci-token-locku" + fixtureId);

        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest("GYM_QR:ci-token-locku" + fixtureId, CheckInMethod.QR, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.status").value("DENIED"))
                .andExpect(jsonPath("$.data.denialReason").value(org.hamcrest.Matchers.containsString("bị khóa")));

        // 3. Member bị khóa (SUSPENDED) -> DENIED
        User suspU = saveUser("susp.m.ci." + fixtureId + "@apex.gym", "09" + phoneSequence++, Role.MEMBER);
        Member suspM = saveMember(suspU, "APX-CI-SUSPM" + fixtureId, "ci-token-suspm" + fixtureId);
        suspM.setStatus(MemberStatus.SUSPENDED);
        memberRepository.saveAndFlush(suspM);

        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest("GYM_QR:ci-token-suspm" + fixtureId, CheckInMethod.QR, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.status").value("DENIED"))
                .andExpect(jsonPath("$.data.denialReason").value(org.hamcrest.Matchers.containsString("SUSPENDED")));

        // 4. Membership hết hạn (endDate < today) -> DENIED
        User expMsU = saveUser("expms.ci." + fixtureId + "@apex.gym", "09" + phoneSequence++, Role.MEMBER);
        Member expMsM = saveMember(expMsU, "APX-CI-EXPMS" + fixtureId, "ci-token-expms" + fixtureId);
        Membership expMs = new Membership();
        expMs.setMember(expMsM);
        expMs.setGymPackage(pkg);
        expMs.setPackageName(pkg.getName());
        expMs.setDurationDays(30);
        expMs.setDurationMonths(1);
        expMs.setPriceAtPurchase(pkg.getPrice());
        expMs.setStartDate(today.minusDays(35));
        expMs.setEndDate(today.minusDays(1));
        expMs.setStatus(MembershipStatus.ACTIVE);
        membershipRepository.saveAndFlush(expMs);

        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest("GYM_QR:ci-token-expms" + fixtureId, CheckInMethod.QR, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.status").value("DENIED"));

        // 5. Membership chưa đến ngày hiệu lực (startDate > today) -> DENIED rõ lý do
        User futMsU = saveUser("futms.ci." + fixtureId + "@apex.gym", "09" + phoneSequence++, Role.MEMBER);
        Member futMsM = saveMember(futMsU, "APX-CI-FUTMS" + fixtureId, "ci-token-futms" + fixtureId);
        Membership futMs = new Membership();
        futMs.setMember(futMsM);
        futMs.setGymPackage(pkg);
        futMs.setPackageName(pkg.getName());
        futMs.setDurationDays(30);
        futMs.setDurationMonths(1);
        futMs.setPriceAtPurchase(pkg.getPrice());
        futMs.setStartDate(today.plusDays(7));
        futMs.setEndDate(today.plusDays(36));
        futMs.setStatus(MembershipStatus.ACTIVE);
        membershipRepository.saveAndFlush(futMs);

        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest("GYM_QR:ci-token-futms" + fixtureId, CheckInMethod.QR, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.status").value("DENIED"))
                .andExpect(jsonPath("$.data.denialReason").value(org.hamcrest.Matchers.containsString("chưa đến ngày bắt đầu hiệu lực")));

        // 6. Membership bị hủy (CANCELLED) -> DENIED
        User canMsU = saveUser("canms.ci." + fixtureId + "@apex.gym", "09" + phoneSequence++, Role.MEMBER);
        Member canMsM = saveMember(canMsU, "APX-CI-CANMS" + fixtureId, "ci-token-canms" + fixtureId);
        Membership canMs = new Membership();
        canMs.setMember(canMsM);
        canMs.setGymPackage(pkg);
        canMs.setPackageName(pkg.getName());
        canMs.setDurationDays(30);
        canMs.setDurationMonths(1);
        canMs.setPriceAtPurchase(pkg.getPrice());
        canMs.setStartDate(today);
        canMs.setEndDate(today.plusDays(29));
        canMs.setStatus(MembershipStatus.CANCELLED);
        membershipRepository.saveAndFlush(canMs);

        mockMvc.perform(post("/checkin/scan")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CheckInScanRequest("GYM_QR:ci-token-canms" + fixtureId, CheckInMethod.QR, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allowed").value(false))
                .andExpect(jsonPath("$.data.status").value("DENIED"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentQrScansOnSqlServerAllowExactlyOneCheckedInAndDenyDuplicate() throws Exception {
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        int rounds = 3;

        for (int round = 0; round < rounds; round++) {
            final int roundIdx = round;
            String suffix = System.nanoTime() + "_" + roundIdx;

            Object[] fixture = txTemplate.execute(status -> {
                User staff = saveUser("conc.ci.staff." + suffix + "@apex.gym",
                        "096" + String.format("%07d", (int) (Math.abs(System.nanoTime()) % 10_000_000L)), Role.EMPLOYEE);
                User memU = saveUser("conc.ci.mem." + suffix + "@apex.gym",
                        "095" + String.format("%07d", (int) (Math.abs(System.nanoTime() + 17) % 10_000_000L)), Role.MEMBER);
                String qrTok = "conc-ci-tok-" + suffix;
                Member mem = saveMember(memU, "APX-CIC-" + roundIdx + "-" + fixtureId, qrTok);

                GymPackage pkg = new GymPackage();
                pkg.setCode("CIC-PKG-" + roundIdx + "-" + fixtureId);
                pkg.setName("Concurrent CheckIn Pkg");
                pkg.setPrice(new BigDecimal("900000"));
                pkg.setDurationDays(30);
                pkg.setDurationMonths(1);
                pkg.setStatus(PackageStatus.ACTIVE);
                pkg = packageRepository.save(pkg);

                LocalDate today = LocalDate.now(CheckInService.DEFAULT_APP_ZONE);
                Membership ms = new Membership();
                ms.setMember(mem);
                ms.setGymPackage(pkg);
                ms.setPackageName(pkg.getName());
                ms.setDurationDays(30);
                ms.setDurationMonths(1);
                ms.setPriceAtPurchase(pkg.getPrice());
                ms.setStartDate(today);
                ms.setEndDate(today.plusDays(29));
                ms.setStatus(MembershipStatus.ACTIVE);
                ms = membershipRepository.save(ms);

                String staffJwt = jwtTokenProvider.generateAccessToken(new CustomUserDetails(staff));
                return new Object[]{staff.getId(), memU.getId(), mem.getId(), pkg.getId(), ms.getId(), qrTok, staffJwt};
            });

            Long staffId = (Long) fixture[0];
            Long memUserId = (Long) fixture[1];
            Long memId = (Long) fixture[2];
            Long pkgId = (Long) fixture[3];
            Long msId = (Long) fixture[4];
            String qrTok = (String) fixture[5];
            String staffJwt = (String) fixture[6];

            try {
                ExecutorService pool = Executors.newFixedThreadPool(2);
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);
                String bodyJson = objectMapper.writeValueAsString(
                        new CheckInScanRequest("GYM_QR:" + qrTok, CheckInMethod.QR, null));

                List<Future<Boolean>> futures = new ArrayList<>();
                for (int t = 0; t < 2; t++) {
                    futures.add(pool.submit(() -> {
                        ready.countDown();
                        start.await(5, TimeUnit.SECONDS);
                        MvcResult mvcRes = mockMvc.perform(post("/checkin/scan")
                                        .header("Authorization", "Bearer " + staffJwt)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(bodyJson))
                                .andExpect(status().isOk())
                                .andReturn();
                        JsonNode data = objectMapper.readTree(mvcRes.getResponse().getContentAsString()).path("data");
                        return data.path("allowed").asBoolean();
                    }));
                }

                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                start.countDown();

                List<Boolean> outcomes = List.of(
                        futures.get(0).get(15, TimeUnit.SECONDS),
                        futures.get(1).get(15, TimeUnit.SECONDS)
                );
                pool.shutdownNow();

                // Chỉ ĐÚNG 1 request được CHECKED_IN (true), request song song còn lại bị DENIED (false)
                assertThat(outcomes).containsExactlyInAnyOrder(true, false);

                txTemplate.executeWithoutResult(status -> {
                    List<CheckIn> openRows = checkInRepository.findOpenCheckInsByMemberId(memId);
                    assertThat(openRows).hasSize(1);
                });
            } finally {
                txTemplate.executeWithoutResult(status -> {
                    checkInRepository.findAll().stream()
                            .filter(c -> c.getMember().getId().equals(memId))
                            .forEach(checkInRepository::delete);
                    membershipRepository.deleteById(msId);
                    packageRepository.deleteById(pkgId);
                    memberRepository.deleteById(memId);
                    userRepository.deleteById(memUserId);
                    userRepository.deleteById(staffId);
                });
            }
        }
    }

    private void saveHistoryCheckIn(Member member, CheckInStatus status, LocalDateTime checkInTime) {
        CheckIn checkIn = new CheckIn();
        checkIn.setMember(member);
        checkIn.setMethod(CheckInMethod.MANUAL);
        checkIn.setStatus(status);
        checkIn.setCheckInTime(checkInTime);
        if (status == CheckInStatus.CHECKED_OUT) {
            checkIn.setCheckOutTime(checkInTime.plusHours(1));
        }
        checkInRepository.save(checkIn);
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
