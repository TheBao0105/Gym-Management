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
                .andExpect(jsonPath("$.data.member.memberCode").value("APX-STAT-01"));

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
