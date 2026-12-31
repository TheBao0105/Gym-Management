package com.gymmanagement.integration.membership;

import com.gymmanagement.dto.request.membership.CreateMemberRequest;
import com.gymmanagement.dto.request.membership.UpdateMemberRequest;
import com.gymmanagement.dto.request.membership.UpdateMemberStatusRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.enums.account.Gender;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.membership.PackageRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberIntegrationTest {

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
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String adminToken;
    private String employeeToken;
    private String memberToken;

    @BeforeEach
    void setUp() {
        User admin = saveUser("admin.mem.test@apex.gym", "0900000201", Role.ADMIN);
        User employee = saveUser("emp.mem.test@apex.gym", "0900000202", Role.EMPLOYEE);
        User memberUser = saveUser("mem.mem.test@apex.gym", "0900000203", Role.MEMBER);

        Member m = new Member();
        m.setUser(memberUser);
        m.setMemberCode("APX-SELF-01");
        m.setGender(Gender.FEMALE);
        m.setJoinDate(LocalDate.now());
        m.setStatus(MemberStatus.ACTIVE);
        m.setCheckinToken("self-checkin-token-test");
        memberRepository.save(m);

        adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
        employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(employee));
        memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(memberUser));
    }

    @Test
    void adminAndEmployeeMemberFlowsAndRollback() throws Exception {
        CreateMemberRequest createReq = new CreateMemberRequest(
                null,
                "Lê Thu Thảo",
                "thuthao.mem@apex.gym",
                "0938445566",
                "Mem@1234",
                "APX-TEST-7744",
                Gender.FEMALE,
                LocalDate.of(1999, 7, 20),
                "Quận 1, TP.HCM",
                "Anh Tuấn",
                "0909111333",
                new BigDecimal("162.5"),
                new BigDecimal("52.0"),
                LocalDate.of(2025, 4, 1),
                "Hội viên Yoga"
        );

        MvcResult createRes = mockMvc.perform(post("/members")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.memberCode").value("APX-TEST-7744"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.checkinToken").doesNotExist())
                .andExpect(jsonPath("$.data.qrPayload").doesNotExist())
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        long memberId = created.path("data").path("id").asLong();

        mockMvc.perform(get("/members")
                        .header("Authorization", "Bearer " + employeeToken)
                        .param("keyword", "APX-TEST-7744")
                        .param("status", "ACTIVE")
                        .param("gender", "FEMALE")
                        .param("sortBy", "joinDate")
                        .param("sortDir", "desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].checkinToken").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].qrPayload").doesNotExist());

        mockMvc.perform(get("/members/{id}", memberId)
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkinToken").doesNotExist())
                .andExpect(jsonPath("$.data.qrPayload").doesNotExist())
                .andExpect(jsonPath("$.data.emergencyContactName").value("Anh Tuấn"));

        mockMvc.perform(put("/members/{id}", memberId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateMemberRequest(
                                "Lê Thu Thảo Updated", "0938445599", Gender.FEMALE,
                                LocalDate.of(1999, 7, 20), "Quận 3, TP.HCM",
                                "Anh Tuấn", "0909111333",
                                new BigDecimal("163.0"), new BigDecimal("51.5"), "Cập nhật"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Lê Thu Thảo Updated"));

        // EMPLOYEE cannot suspend member
        mockMvc.perform(patch("/members/{id}/status", memberId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateMemberStatusRequest(
                                MemberStatus.SUSPENDED, true
                        ))))
                .andExpect(status().isForbidden());

        // ADMIN can suspend member and lock linked user
        mockMvc.perform(patch("/members/{id}/status", memberId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateMemberStatusRequest(
                                MemberStatus.SUSPENDED, true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.data.account.status").value("LOCKED"));

        // Transaction rollback on duplicate memberCode
        CreateMemberRequest dupReq = new CreateMemberRequest(
                null, "Dup", "dup.mem@apex.gym", "0909777888", "Mem@1234",
                "APX-TEST-7744", null, null, null, null, null, null, null, null, null
        );
        mockMvc.perform(post("/members")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dupReq)))
                .andExpect(status().isConflict());

        assertThat(userRepository.existsByEmailIgnoreCase("dup.mem@apex.gym")).isFalse();
    }

    @Test
    void memberCanViewOwnProfileButCannotManageOtherMembers() throws Exception {
        mockMvc.perform(get("/members/me")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.memberCode").value("APX-SELF-01"));

        mockMvc.perform(get("/members")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/members"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getMembersAggregatesCurrentActiveAndTotalMembershipsAccurately() throws Exception {
        long initialCount = memberRepository.searchMembers(null, null, null,
                org.springframework.data.domain.PageRequest.of(0, 1)).getTotalElements();
        GymPackage pkg = new GymPackage();
        pkg.setCode("MEM-AGG-PKG");
        pkg.setName("Gói Kiểm Tra Tổng Hợp");
        pkg.setPrice(new BigDecimal("1500000"));
        pkg.setDurationDays(30);
        pkg.setDurationMonths(1);
        pkg.setStatus(PackageStatus.ACTIVE);
        pkg = packageRepository.save(pkg);

        // Member 1: has 1 currently ACTIVE membership (startDate <= today <= endDate) + 1 EXPIRED membership
        User u1 = saveUser("agg.active@apex.gym", "0900000291", Role.MEMBER);
        u1.setFullName("Phan Gia Bảo An");
        Member m1 = new Member();
        m1.setUser(u1);
        m1.setMemberCode("APX-AGG-ACT");
        m1.setJoinDate(LocalDate.now());
        m1.setStatus(MemberStatus.ACTIVE);
        m1.setCheckinToken("tok-agg-act");
        m1 = memberRepository.save(m1);

        Membership activeNow = new Membership();
        activeNow.setMember(m1);
        activeNow.setGymPackage(pkg);
        activeNow.setPackageName(pkg.getName());
        activeNow.setDurationDays(30);
        activeNow.setDurationMonths(1);
        activeNow.setPriceAtPurchase(pkg.getPrice());
        activeNow.setStartDate(LocalDate.now().minusDays(5));
        activeNow.setEndDate(LocalDate.now().plusDays(24));
        activeNow.setStatus(MembershipStatus.ACTIVE);
        membershipRepository.save(activeNow);

        Membership oldExpired = new Membership();
        oldExpired.setMember(m1);
        oldExpired.setGymPackage(pkg);
        oldExpired.setPackageName(pkg.getName());
        oldExpired.setDurationDays(30);
        oldExpired.setDurationMonths(1);
        oldExpired.setPriceAtPurchase(pkg.getPrice());
        oldExpired.setStartDate(LocalDate.now().minusDays(40));
        oldExpired.setEndDate(LocalDate.now().minusDays(10));
        oldExpired.setStatus(MembershipStatus.EXPIRED);
        membershipRepository.save(oldExpired);

        // Member 2: has 1 future ACTIVE membership (startDate > today) -> NOT active today, but totalMemberships = 1
        User u2 = saveUser("agg.future@apex.gym", "0900000292", Role.MEMBER);
        Member m2 = new Member();
        m2.setUser(u2);
        m2.setMemberCode("APX-AGG-FUT");
        m2.setJoinDate(LocalDate.now());
        m2.setStatus(MemberStatus.ACTIVE);
        m2.setCheckinToken("tok-agg-fut");
        m2 = memberRepository.save(m2);

        Membership futureActive = new Membership();
        futureActive.setMember(m2);
        futureActive.setGymPackage(pkg);
        futureActive.setPackageName(pkg.getName());
        futureActive.setDurationDays(30);
        futureActive.setDurationMonths(1);
        futureActive.setPriceAtPurchase(pkg.getPrice());
        futureActive.setStartDate(LocalDate.now().plusDays(5));
        futureActive.setEndDate(LocalDate.now().plusDays(34));
        futureActive.setStatus(MembershipStatus.ACTIVE);
        membershipRepository.save(futureActive);

        String ownerToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(u1));
        mockMvc.perform(get("/members/me").header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(m1.getId()))
                .andExpect(jsonPath("$.data.fullName").value("Phan Gia Bảo An"))
                .andExpect(jsonPath("$.data.hasActiveMembership").value(true));

        mockMvc.perform(get("/members").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(initialCount + 2));
        for (String keyword : new String[]{"phan gia bảo an", "Phan Gia Bao An", "  PHAN   GIA  BA\u0309O AN "}) {
            mockMvc.perform(get("/members")
                            .header("Authorization", "Bearer " + adminToken)
                            .param("keyword", keyword).param("size", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.content[0].id").value(m1.getId()))
                    .andExpect(jsonPath("$.data.content[0].hasActiveMembership").value(true));
        }

        mockMvc.perform(get("/memberships").header("Authorization", "Bearer " + employeeToken)
                        .param("keyword", "phan gia bao an").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].memberId").value(m1.getId()));
        mockMvc.perform(get("/users").header("Authorization", "Bearer " + adminToken)
                        .param("keyword", "phan gia bao an"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(u1.getId()));

        mockMvc.perform(get("/members")
                        .header("Authorization", "Bearer " + employeeToken)
                        .param("keyword", "APX-AGG-ACT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].memberCode").value("APX-AGG-ACT"))
                .andExpect(jsonPath("$.data.content[0].hasActiveMembership").value(true))
                .andExpect(jsonPath("$.data.content[0].totalMemberships").value(2));

        mockMvc.perform(get("/members")
                        .header("Authorization", "Bearer " + employeeToken)
                        .param("keyword", "APX-AGG-FUT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].memberCode").value("APX-AGG-FUT"))
                .andExpect(jsonPath("$.data.content[0].hasActiveMembership").value(false))
                .andExpect(jsonPath("$.data.content[0].totalMemberships").value(1));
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
