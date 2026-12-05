package com.gymmanagement;

import com.gymmanagement.dto.request.CreatePackageRequest;
import com.gymmanagement.dto.request.UpdatePackageRequest;
import com.gymmanagement.dto.request.UpdatePackageStatusRequest;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.MemberStatus;
import com.gymmanagement.enums.PackageCategory;
import com.gymmanagement.enums.PackageStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PackageIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String adminToken;
    private String employeeToken;
    private String memberToken;
    private Long testMemberId;

    @BeforeEach
    void setUp() {
        User admin = saveUser("admin.pkg.test@apex.gym", "0900000301", Role.ADMIN);
        User employee = saveUser("emp.pkg.test@apex.gym", "0900000302", Role.EMPLOYEE);
        User memberUser = saveUser("mem.pkg.test@apex.gym", "0900000303", Role.MEMBER);

        Member member = new Member();
        member.setUser(memberUser);
        member.setMemberCode("APX-PKG-01");
        member.setJoinDate(LocalDate.now());
        member.setStatus(MemberStatus.ACTIVE);
        member.setCheckinToken("pkg-test-checkin-token");
        testMemberId = memberRepository.save(member).getId();

        adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
        employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(employee));
        memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(memberUser));
    }

    @Test
    void adminCrudSearchStatusAndSoftDeletePackage() throws Exception {
        CreatePackageRequest createReq = new CreatePackageRequest(
                "TEST-01M",
                "Gói Tập Test 1 Tháng",
                "Gói dùng thử 30 ngày",
                List.of("Full máy tập", "Tủ đồ"),
                new BigDecimal("950000"),
                new BigDecimal("1200000"),
                30,
                1,
                PackageCategory.BASIC,
                1,
                false,
                false,
                false
        );

        MvcResult createRes = mockMvc.perform(post("/packages")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.code").value("TEST-01M"))
                .andExpect(jsonPath("$.data.durationDays").value(30))
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        long pkgId = created.path("data").path("id").asLong();

        mockMvc.perform(get("/packages")
                        .header("Authorization", "Bearer " + employeeToken)
                        .param("keyword", "TEST-01M")
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(patch("/packages/{id}/status", pkgId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdatePackageStatusRequest(PackageStatus.INACTIVE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("INACTIVE"));

        // MEMBER cannot see INACTIVE package
        mockMvc.perform(get("/packages/{id}", pkgId)
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isNotFound());

        // Delete package without memberships succeeds
        mockMvc.perform(delete("/packages/{id}", pkgId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/packages/{id}", pkgId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void updatingPackagePriceDoesNotAffectExistingMembershipAndBlocksDelete() throws Exception {
        CreatePackageRequest createReq = new CreatePackageRequest(
                "HIST-01M",
                "Gói Lưu Lịch Sử",
                "Mô tả",
                List.of("Tập tự do"),
                new BigDecimal("1000000.00"),
                null,
                30,
                1,
                PackageCategory.BASIC,
                0,
                false,
                false,
                false
        );

        MvcResult createRes = mockMvc.perform(post("/packages")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn();

        long pkgId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Insert a historical Membership snapshot referencing this package
        jdbcTemplate.update(
                "INSERT INTO memberships (member_id, package_id, package_name, duration_months, duration_days, price_at_purchase, start_date, end_date, status) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                testMemberId, pkgId, "Gói Lưu Lịch Sử", 1, 30, new BigDecimal("1000000.00"),
                LocalDate.now(), LocalDate.now().plusDays(30), "ACTIVE"
        );

        // Update package price to 1,500,000
        mockMvc.perform(put("/packages/{id}", pkgId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdatePackageRequest(
                                "Gói Lưu Lịch Sử Mới", "Mới", List.of("Tập tự do"),
                                new BigDecimal("1500000.00"), null, 30, 1,
                                PackageCategory.BASIC, 0, false, false, false
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.price").value(1500000.00));

        // Verify historical Membership price_at_purchase remains 1,000,000
        BigDecimal recordedPrice = jdbcTemplate.queryForObject(
                "SELECT price_at_purchase FROM memberships WHERE package_id = ?",
                BigDecimal.class,
                pkgId
        );
        assertThat(recordedPrice).isEqualByComparingTo("1000000.00");

        // Deleting package with Membership must fail with 409 Conflict
        mockMvc.perform(delete("/packages/{id}", pkgId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
    }

    @Test
    void roleAccessAndValidationChecks() throws Exception {
        // EMPLOYEE & MEMBER cannot create/update/delete
        CreatePackageRequest validReq = new CreatePackageRequest(
                "FORB-01", "Forbidden Pkg", null, null,
                new BigDecimal("500000"), null, 30, 1, null, 0, false, false, false
        );

        mockMvc.perform(post("/packages")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReq)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/packages")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReq)))
                .andExpect(status().isForbidden());

        // Unauthenticated gets 401
        mockMvc.perform(get("/packages"))
                .andExpect(status().isUnauthorized());

        // Invalid price <= 0 returns 400
        CreatePackageRequest invalidReq = new CreatePackageRequest(
                "INV-01", "Invalid Pkg", null, null,
                BigDecimal.ZERO, null, 0, 1, null, 0, false, false, false
        );
        mockMvc.perform(post("/packages")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidReq)))
                .andExpect(status().isBadRequest());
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
