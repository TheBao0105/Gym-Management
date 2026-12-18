package com.gymmanagement;

import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.MemberStatus;
import com.gymmanagement.enums.MembershipStatus;
import com.gymmanagement.enums.PackageStatus;
import com.gymmanagement.enums.PaymentMethod;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.PackageRepository;
import com.gymmanagement.repository.PaymentRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.JwtTokenProvider;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
    void dashboardAggregatesBeyondFirstPageAndExcludesCancelledRecords() throws Exception {
        LocalDate month = LocalDate.now(com.gymmanagement.service.CheckInService.DEFAULT_APP_ZONE).withDayOfMonth(1);
        long baseline = jdbc.queryForObject("""
                SELECT COUNT(*) FROM memberships WHERE status <> 'CANCELLED'
                AND COALESCE(activated_at, start_date, created_at) >= ?
                AND COALESCE(activated_at, start_date, created_at) < ?
                """, Long.class, month, month.plusMonths(1));
        jdbc.update("""
                WITH seq AS (SELECT 1 n UNION ALL SELECT n + 1 FROM seq WHERE n < 102)
                INSERT INTO memberships(member_id, package_id, package_name, duration_months, duration_days,
                                        price_at_purchase, status, created_at)
                SELECT ?, (SELECT MIN(id) FROM gym_packages), 'Stats', 1, 30, 100000,
                       CASE WHEN n = 102 THEN 'CANCELLED' ELSE 'PENDING' END, ?
                FROM seq OPTION (MAXRECURSION 102)
                """, testMember.getId(), month);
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
    void netRevenueCorrectlyHandlesPartialRefundFullRefundAndFailedPayments() throws Exception {
        // Baseline revenue before adding test transactions
        BigDecimal baseTotalRev = fetchRevenueField("totalRevenue");
        BigDecimal baseCurrentMonthRev = fetchRevenueField("currentMonthRevenue");
        BigDecimal baseAdminTotalRev = fetchAdminDashboardRevenue("totalRevenue");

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

        // 1. Partial refund: 300,000 on 1,000,000 -> net revenue increases by 700,000
        Payment partialRefundPay = new Payment();
        partialRefundPay.setPaymentCode("GYMSTATPART01");
        partialRefundPay.setMembership(ms);
        partialRefundPay.setMember(testMember);
        partialRefundPay.setAmount(1000000L);
        partialRefundPay.setReceivedAmount(1000000L);
        partialRefundPay.setRefundAmount(300000L);
        partialRefundPay.setMethod(PaymentMethod.CASH);
        partialRefundPay.setStatus(PaymentStatus.REFUNDED);
        partialRefundPay.setPaidAt(LocalDateTime.now());
        partialRefundPay.setRefundedAt(LocalDateTime.now());
        partialRefundPay.setRefundReason("Hoàn tiền một phần 300k");
        paymentRepository.saveAndFlush(partialRefundPay);

        BigDecimal afterPartialTotal = fetchRevenueField("totalRevenue");
        BigDecimal afterPartialMonth = fetchRevenueField("currentMonthRevenue");
        BigDecimal afterPartialAdmin = fetchAdminDashboardRevenue("totalRevenue");
        BigDecimal memberPaidAfterPartial = fetchMemberDashboardPaidAmount();

        assertThat(afterPartialTotal.subtract(baseTotalRev)).isEqualByComparingTo("700000");
        assertThat(afterPartialMonth.subtract(baseCurrentMonthRev)).isEqualByComparingTo("700000");
        assertThat(afterPartialAdmin.subtract(baseAdminTotalRev)).isEqualByComparingTo("700000");
        assertThat(memberPaidAfterPartial).isEqualByComparingTo("700000");

        // 2. Full refund: 1,000,000 refunded on 1,000,000 -> net revenue contribution = 0
        Payment fullRefundPay = new Payment();
        fullRefundPay.setPaymentCode("GYMSTATFULL02");
        fullRefundPay.setMembership(ms);
        fullRefundPay.setMember(testMember);
        fullRefundPay.setAmount(1000000L);
        fullRefundPay.setReceivedAmount(1000000L);
        fullRefundPay.setRefundAmount(1000000L);
        fullRefundPay.setMethod(PaymentMethod.CASH);
        fullRefundPay.setStatus(PaymentStatus.REFUNDED);
        fullRefundPay.setPaidAt(LocalDateTime.now());
        fullRefundPay.setRefundedAt(LocalDateTime.now());
        fullRefundPay.setRefundReason("Hoàn tiền toàn phần");
        paymentRepository.saveAndFlush(fullRefundPay);

        assertThat(fetchRevenueField("totalRevenue").subtract(baseTotalRev)).isEqualByComparingTo("700000");
        assertThat(fetchMemberDashboardPaidAmount()).isEqualByComparingTo("700000");

        // 3. FAILED transaction -> not counted in revenue (contribution = 0)
        Payment failedPay = new Payment();
        failedPay.setPaymentCode("GYMSTATFAIL03");
        failedPay.setMembership(ms);
        failedPay.setMember(testMember);
        failedPay.setAmount(1000000L);
        failedPay.setMethod(PaymentMethod.VIETQR);
        failedPay.setStatus(PaymentStatus.FAILED);
        failedPay.setFailureReason("Khách hủy giao dịch");
        paymentRepository.saveAndFlush(failedPay);

        assertThat(fetchRevenueField("totalRevenue").subtract(baseTotalRev)).isEqualByComparingTo("700000");
        assertThat(fetchAdminDashboardRevenue("totalRevenue").subtract(baseAdminTotalRev)).isEqualByComparingTo("700000");
        assertThat(fetchMemberDashboardPaidAmount()).isEqualByComparingTo("700000");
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
