package com.gymmanagement.integration.statistics;

import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.payment.Payment;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.membership.PackageRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class StatisticsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbc;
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
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String adminToken;
    private String employeeToken;
    private String memberToken;
    private Member testMember;

    @Test
    void operationsAndAuditAreAdminOnly() throws Exception {
        for (String route : java.util.List.of("/statistics/operations", "/activity/history")) {
            mockMvc.perform(get(route).header("Authorization", "Bearer " + employeeToken))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get(route).header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data").exists());
        }
    }

    @Test
    void counterResetRequiresAdminAndCanOnlyBeUsedOnce() throws Exception {
        var user = testMember.getUser();
        String issue = "/auth/reset-code/" + user.getId();
        mockMvc.perform(post(issue).header("Authorization", "Bearer " + employeeToken)).andExpect(status().isForbidden());
        var response = mockMvc.perform(post(issue).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn();
        String code = objectMapper.readTree(response.getResponse().getContentAsString()).path("data").asText();
        String body = objectMapper.writeValueAsString(java.util.Map.of("email",user.getEmail(),"code",code,
                "password",java.util.UUID.randomUUID().toString()));
        mockMvc.perform(post("/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mockMvc.perform(post("/auth/reset-password").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @BeforeEach
    void setUp() {
        User admin = saveUser("admin.stat.test@apex.gym", "0900001301", Role.ADMIN);
        User employee = saveUser("emp.stat.test@apex.gym", "0900001302", Role.EMPLOYEE);
        User memberUser = saveUser("mem.stat.test@apex.gym", "0900001303", Role.MEMBER);

        Member m = new Member();
        m.setUser(memberUser);
        m.setMemberCode("APX-STAT-01");
        m.setJoinDate(LocalDate.now());
        m.setStatus(MemberStatus.ACTIVE);
        m.setCheckinToken("stat-checkin-token");
        testMember = memberRepository.save(m);

        adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
        employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(employee));
        memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(memberUser));
    }

    @Test
    void dashboardsReturnRoleSpecificMetricsAndEnforcePermissions() throws Exception {
        mockMvc.perform(get("/statistics/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("ADMIN"))
                .andExpect(jsonPath("$.data.admin.totalMembers").isNumber());

        mockMvc.perform(get("/statistics/dashboard")
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.data.employee.todaySchedules").isArray());

        mockMvc.perform(get("/statistics/dashboard")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("MEMBER"))
                .andExpect(jsonPath("$.data.member.memberCode").value("APX-STAT-01"))
                .andExpect(jsonPath("$.data.membershipGrowth").doesNotExist())
                .andExpect(jsonPath("$.data.topTrainers").doesNotExist());

        // Revenue is ADMIN only
        mockMvc.perform(get("/statistics/revenue")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.monthlyBreakdown").isArray());

        mockMvc.perform(get("/statistics/revenue")
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/statistics/revenue")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());

        // Members & Check-ins for ADMIN & EMPLOYEE
        mockMvc.perform(get("/statistics/members")
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalMembers").isNumber());

        mockMvc.perform(get("/statistics/checkins")
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dailyBreakdown").isArray());

        mockMvc.perform(get("/statistics/members")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/statistics/dashboard"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void dashboardAndReportCountOnlyMembershipsValidTodayIncludingBoundaries() throws Exception {
        LocalDate today = LocalDate.now(DEFAULT_APP_ZONE);
        long baseline = jdbc.queryForObject("""
                SELECT COUNT(*) FROM memberships
                WHERE status = 'ACTIVE' AND start_date <= ? AND end_date >= ?
                """, Long.class, today, today);
        for (int offset : new int[] { -1, 0, 1 }) {
            LocalDate day = today.plusDays(offset);
            jdbc.update("""
                    INSERT INTO memberships(member_id, package_id, package_name, duration_months, duration_days,
                                            price_at_purchase, status, start_date, end_date)
                    VALUES (?, (SELECT MIN(id) FROM gym_packages), 'Stats', 1, 1, 100000, 'ACTIVE', ?, ?)
                    """, testMember.getId(), day, day);
        }
        mockMvc.perform(get("/statistics/dashboard").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.admin.activeMemberships").value(baseline + 1));
        mockMvc.perform(get("/statistics/members").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeMemberships").value(baseline + 1));
    }

    @Test
    void expiredOrdersDoNotInflateExpiredPassesOrRenewalCounts() throws Exception {
        Long before = jdbc.queryForObject("SELECT count(*) FROM memberships WHERE status='EXPIRED' AND start_date IS NOT NULL", Long.class);
        Long orders = jdbc.queryForObject("SELECT count(*) FROM memberships WHERE status='EXPIRED' AND start_date IS NULL", Long.class);
        jdbc.update("""
                INSERT INTO memberships(member_id,package_id,package_name,duration_months,duration_days,price_at_purchase,status)
                VALUES (?,(SELECT MIN(id) FROM gym_packages),'Unpaid',1,30,500000,'EXPIRED')
                """, testMember.getId());
        mockMvc.perform(get("/statistics/members").header("Authorization","Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expiredMemberships").value(before))
                .andExpect(jsonPath("$.data.expiredOrders").value(orders+1));
        mockMvc.perform(get("/statistics/dashboard").header("Authorization", "Bearer " + memberToken))
                .andExpect(jsonPath("$.data.member.hasExpiredPass").value(false))
                .andExpect(jsonPath("$.data.member.paymentNeedsReview").value(false));
        jdbc.update("""
                UPDATE memberships SET start_date=DATEADD(day,-31,GETDATE()), end_date=DATEADD(day,-2,GETDATE())
                WHERE member_id=? AND status='EXPIRED'
                """, testMember.getId());
        mockMvc.perform(get("/statistics/dashboard").header("Authorization", "Bearer " + memberToken))
                .andExpect(jsonPath("$.data.member.hasExpiredPass").value(true));
    }

    @Test
    void dashboardAggregatesBeyondFirstPageAndExcludesCancelledRecords() throws Exception {
        LocalDate month = LocalDate.now(DEFAULT_APP_ZONE).withDayOfMonth(1);
        long baseline = jdbc.queryForObject("""
                SELECT COUNT(*) FROM memberships WHERE status IN ('ACTIVE','EXPIRED') AND start_date IS NOT NULL
                AND COALESCE(activated_at, start_date, created_at) >= ?
                AND COALESCE(activated_at, start_date, created_at) < ?
                """, Long.class, month, month.plusMonths(1));
        jdbc.update("""
                WITH seq AS (SELECT 1 n UNION ALL SELECT n + 1 FROM seq WHERE n < 104)
                INSERT INTO memberships(member_id, package_id, package_name, duration_months, duration_days,
                                        price_at_purchase, status, created_at, start_date, end_date)
                SELECT ?, (SELECT MIN(id) FROM gym_packages), 'Stats', 1, 30, 100000,
                       CASE n WHEN 102 THEN 'CANCELLED' WHEN 103 THEN 'PENDING' WHEN 104 THEN 'EXPIRED' ELSE 'ACTIVE' END,
                       ?, CASE WHEN n<=102 THEN ? END, CASE WHEN n<=102 THEN ? END
                FROM seq OPTION (MAXRECURSION 104)
                """, testMember.getId(), month, month, month.plusDays(29));
        jdbc.update("INSERT INTO trainers(code, full_name) VALUES ('STAT-COACH', 'Ranking test')");
        jdbc.update("""
                WITH seq AS (SELECT 1 n UNION ALL SELECT n + 1 FROM seq WHERE n < 32)
                INSERT INTO schedules(title, room_id, trainer_id, start_time, end_time, capacity, booked_count, status)
                SELECT 'Stats', (SELECT MIN(id) FROM rooms), (SELECT id FROM trainers WHERE code = 'STAT-COACH'),
                       DATEADD(day, n, SYSDATETIME()), DATEADD(hour, 1, DATEADD(day, n, SYSDATETIME())), 10, 5,
                       CASE WHEN n = 32 THEN 'CANCELLED' ELSE 'SCHEDULED' END FROM seq
                """);
        for (String token : java.util.List.of(adminToken, employeeToken)) {
            mockMvc.perform(get("/statistics/dashboard").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.membershipGrowth[-1].month").value(month.toString().substring(0, 7)))
                    .andExpect(jsonPath("$.data.membershipGrowth[-1].count").value(baseline + 101))
                    .andExpect(jsonPath("$.data.topTrainers[0].fullName").value("Ranking test"))
                    .andExpect(jsonPath("$.data.topTrainers[0].classCount").value(31))
                    .andExpect(jsonPath("$.data.topTrainers[0].bookedTotal").value(155));
        }
    }

    @Test
    void returnWindowCountsDayThirtyButNotDayThirtyOne() throws Exception {
        var pkg = new GymPackage();
        pkg.setCode("STAT-RETURN");
        pkg.setName("Return window");
        pkg.setPrice(BigDecimal.valueOf(900000));
        pkg.setDurationDays(30);
        pkg.setDurationMonths(1);
        pkg.setStatus(PackageStatus.ACTIVE);
        packageRepository.saveAndFlush(pkg);
        LocalDate end = LocalDate.now().minusDays(45);
        var baseline = operations();
        var expired = reportPass(pkg, end.minusDays(29), end, MembershipStatus.EXPIRED);
        var next = reportPass(pkg, end.plusDays(31), end.plusDays(60), MembershipStatus.ACTIVE);
        var outside = operations();
        assertThat(outside.path("eligibleForReturn").asLong()).isEqualTo(baseline.path("eligibleForReturn").asLong() + 1);
        assertThat(outside.path("returned").asLong()).isEqualTo(baseline.path("returned").asLong());
        next.setStartDate(expired.getEndDate().plusDays(30));
        next.setEndDate(next.getStartDate().plusDays(29));
        membershipRepository.flush();
        assertThat(operations().path("returned").asLong()).isEqualTo(baseline.path("returned").asLong() + 1);

        // A longer break before this cycle must neither hide the return nor count this member twice.
        reportPass(pkg, end.minusDays(99), end.minusDays(70), MembershipStatus.EXPIRED);
        var multipleCycles = operations();
        assertThat(multipleCycles.path("eligibleForReturn").asLong()).isEqualTo(baseline.path("eligibleForReturn").asLong() + 1);
        assertThat(multipleCycles.path("returned").asLong()).isEqualTo(baseline.path("returned").asLong() + 1);
    }

    private Membership reportPass(GymPackage pkg, LocalDate start, LocalDate end, MembershipStatus status) {
        var pass = new Membership();
        pass.setMember(testMember);
        pass.setGymPackage(pkg);
        pass.setPackageName(pkg.getName());
        pass.setPriceAtPurchase(pkg.getPrice());
        pass.setDurationDays(30);
        pass.setDurationMonths(1);
        pass.setStatus(status);
        pass.setStartDate(start);
        pass.setEndDate(end);
        return membershipRepository.saveAndFlush(pass);
    }

    private JsonNode operations() throws Exception {
        var response = mockMvc.perform(get("/statistics/operations").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk()).andReturn().getResponse();
        return objectMapper.readTree(response.getContentAsString()).path("data");
    }

    @Test
    void onlyVerifiedIncomingReceiptsCountAcrossReportsAndDashboards() throws Exception {
        // Baseline revenue before adding test transactions
        BigDecimal baseTotalRev = fetchRevenueField("totalRevenue");
        BigDecimal baseCurrentMonthRev = fetchRevenueField("currentMonthRevenue");
        BigDecimal baseAdminTotalRev = fetchAdminDashboardRevenue("totalRevenue");
        BigDecimal baseReceived = fetchRevenueField("totalReceived");
        BigDecimal baseMonthReceived = fetchAdminDashboardRevenue("monthlyReceived");

        GymPackage pkg = new GymPackage();
        pkg.setCode("STAT-REV-PKG");
        pkg.setName("Revenue Test Package");
        pkg.setPrice(new BigDecimal("1000000"));
        pkg.setDurationDays(30);
        pkg.setDurationMonths(1);
        pkg.setStatus(PackageStatus.ACTIVE);
        pkg = packageRepository.save(pkg);

        Membership ms = new Membership();
        ms.setMember(testMember);
        ms.setGymPackage(pkg);
        ms.setPackageName(pkg.getName());
        ms.setDurationDays(30);
        ms.setDurationMonths(1);
        ms.setPriceAtPurchase(pkg.getPrice());
        ms.setStartDate(LocalDate.now());
        ms.setEndDate(LocalDate.now().plusDays(29));
        ms.setStatus(MembershipStatus.ACTIVE);
        ms = membershipRepository.save(ms);

        BigDecimal baseCount = fetchRevenueField("totalSuccessfulTransactions");
        Payment payment = new Payment();
        payment.setPaymentCode("GYMSTATPART01");
        payment.setMembership(ms);
        payment.setMember(testMember);
        payment.setAmount(1000000L);
        payment.setReceivedAmount(1000000L);
        payment.setMethod(PaymentMethod.MB_BANK);
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setProvider("SEPAY");
        payment.setProviderTransactionId("STAT-IN-1");
        payment.setPaidAt(LocalDateTime.now());
        paymentRepository.saveAndFlush(payment);
        assertThat(fetchRevenueField("totalRevenue")).isEqualByComparingTo(baseTotalRev);

        jdbc.update("""
                INSERT INTO payment_webhook_logs(payment_id,provider,provider_transaction_id,payload,authenticated,result,received_at)
                VALUES (?, 'SEPAY','STAT-IN-1','{}',0,'PROCESSED',SYSDATETIME())
                """, payment.getId());
        assertThat(fetchRevenueField("totalRevenue")).isEqualByComparingTo(baseTotalRev);
        jdbc.update("UPDATE payment_webhook_logs SET authenticated=1 WHERE payment_id=?", payment.getId());
        payment.setProvider("DEMO");
        paymentRepository.flush();
        assertThat(fetchRevenueField("totalRevenue")).isEqualByComparingTo(baseTotalRev);
        assertThat(fetchMemberDashboardPaidAmount()).isZero();
        payment.setProvider("SEPAY");
        payment.setReceivedAmount(999999L);
        paymentRepository.flush();
        assertThat(fetchRevenueField("totalRevenue")).isEqualByComparingTo(baseTotalRev);
        assertThat(fetchMemberDashboardPaidAmount()).isZero();
        payment.setReceivedAmount(1000000L);
        paymentRepository.flush();
        assertThat(fetchRevenueField("totalRevenue").subtract(baseTotalRev)).isEqualByComparingTo("1000000");
        assertThat(fetchRevenueField("currentMonthRevenue").subtract(baseCurrentMonthRev)).isEqualByComparingTo("1000000");
        assertThat(fetchAdminDashboardRevenue("totalRevenue").subtract(baseAdminTotalRev)).isEqualByComparingTo("1000000");
        assertThat(fetchMemberDashboardPaidAmount()).isEqualByComparingTo("1000000");
        assertThat(fetchRevenueField("totalSuccessfulTransactions").subtract(baseCount)).isEqualByComparingTo("1");
        ms.setStatus(MembershipStatus.CANCELLED);
        ms.setCancelledAt(LocalDateTime.now());
        membershipRepository.flush();
        assertThat(fetchRevenueField("totalReceived").subtract(baseReceived)).isEqualByComparingTo("1000000");
        assertThat(fetchRevenueField("totalRevenue").subtract(baseTotalRev)).isEqualByComparingTo("1000000");
        assertThat(fetchAdminDashboardRevenue("monthlyReceived").subtract(baseMonthReceived)).isEqualByComparingTo("1000000");
        payment.setStatus(PaymentStatus.FAILED);
        paymentRepository.flush();
        assertThat(fetchRevenueField("totalRevenue")).isEqualByComparingTo(baseTotalRev);
        payment.setRefundAmount(300000L);
        payment.setRefundRequestId("pending-stats");
        payment.setRefundCancelMembership(false);
        payment.setRefundReason("Legacy");
        payment.setStatus(PaymentStatus.REFUND_PENDING);
        paymentRepository.flush();
        assertThat(fetchRevenueField("totalReceived").subtract(baseReceived)).isEqualByComparingTo("1000000");
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setRefundReference("STAT-RECEIPT");
        payment.setRefundConfirmedBy(testMember.getUser().getId());
        payment.setRefundedAt(LocalDateTime.now());
        paymentRepository.flush();
        assertThat(fetchRevenueField("totalRevenue").subtract(baseTotalRev)).isEqualByComparingTo("1000000");
        assertThat(fetchAdminDashboardRevenue("totalRevenue").subtract(baseAdminTotalRev)).isEqualByComparingTo("1000000");
        assertThat(fetchRevenueField("totalSuccessfulTransactions").subtract(baseCount)).isEqualByComparingTo("1");
        assertThat(fetchRevenueField("totalReceived").subtract(baseReceived)).isEqualByComparingTo("700000");
        assertThat(fetchAdminDashboardRevenue("monthlyReceived").subtract(baseMonthReceived)).isEqualByComparingTo("700000");

        payment.setSimulatedRefund(true);
        paymentRepository.flush();
        assertThat(fetchRevenueField("totalReceived").subtract(baseReceived)).isEqualByComparingTo("1000000");
        assertThat(fetchAdminDashboardRevenue("monthlyReceived").subtract(baseMonthReceived)).isEqualByComparingTo("1000000");
        assertThat(fetchMemberDashboardPaidAmount()).isEqualByComparingTo("1000000");

        // Legacy debits are read-only in the application and still belong to the cash ledger.
        var admin = userRepository.findByEmailIgnoreCase("admin.stat.test@apex.gym").orElseThrow();
        jdbc.update("""
                UPDATE payments SET adjustment_amount=100000, adjustment_note=N'Legacy debit',
                    adjusted_by=?, adjusted_at=SYSDATETIME() WHERE id=?
                """, admin.getId(), payment.getId());
        assertThat(fetchRevenueField("totalReceived").subtract(baseReceived)).isEqualByComparingTo("900000");
        assertThat(fetchAdminDashboardRevenue("monthlyReceived").subtract(baseMonthReceived)).isEqualByComparingTo("900000");
        assertThat(fetchRevenueField("totalRevenue").subtract(baseTotalRev)).isEqualByComparingTo("1000000");
        assertThat(fetchAdminDashboardRevenue("totalRevenue").subtract(baseAdminTotalRev)).isEqualByComparingTo("1000000");
    }

    private BigDecimal fetchRevenueField(String field) throws Exception {
        MvcResult res = mockMvc.perform(get("/statistics/revenue")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
        return new BigDecimal(data.path(field).asString());
    }

    private BigDecimal fetchAdminDashboardRevenue(String field) throws Exception {
        MvcResult res = mockMvc.perform(get("/statistics/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode admin = objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("admin");
        return new BigDecimal(admin.path(field).asString());
    }

    private BigDecimal fetchMemberDashboardPaidAmount() throws Exception {
        MvcResult res = mockMvc.perform(get("/statistics/dashboard")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode member = objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("member");
        return new BigDecimal(member.path("totalPaidAmount").asString());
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
}
