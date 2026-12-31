package com.gymmanagement.integration.membership;

import com.gymmanagement.dto.request.membership.CreatePackageRequest;
import com.gymmanagement.dto.request.membership.UpdatePackageRequest;
import com.gymmanagement.dto.request.membership.UpdatePackageStatusRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtTokenProvider;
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
import tools.jackson.databind.node.ObjectNode;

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
                PackageCategory.PREMIUM,
                1,
                false,
                false
        );

        ObjectNode payload = objectMapper.valueToTree(createReq);
        payload.put("allowGuests", true);
        MvcResult createRes = mockMvc.perform(post("/packages")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.code").value("TEST-01M"))
                .andExpect(jsonPath("$.data.allowGuests").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.durationDays").value(30))
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        long pkgId = created.path("data").path("id").asLong();
        assertThat(jdbcTemplate.queryForObject("SELECT allow_guests FROM gym_packages WHERE id=?",
                Boolean.class, pkgId)).isFalse();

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
                PackageCategory.SELF,
                0,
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
                                PackageCategory.SELF, 0, false, false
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
    void catalogueShowsAllFourTiersButPtCanOnlyBePurchasedAfterGymAccessEnds() throws Exception {
        for (String token : List.of(adminToken, employeeToken, memberToken)) {
            mockMvc.perform(get("/packages").param("size", "100").param("status", "ACTIVE")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content[*].code", org.hamcrest.Matchers.hasItems(
                            "SELF-30D", "SELF-90D", "STD-30D", "STD-90D", "VIP-30D", "VIP-90D",
                            "PT-01S", "PT-05S", "PT-10S", "PT-30S")));
        }
        jdbcTemplate.update("""
                INSERT INTO memberships(member_id, package_id, package_name, duration_months, duration_days,
                                        price_at_purchase, start_date, end_date, status, access_category)
                SELECT ?, id, name, duration_months, duration_days, price, GETDATE(), DATEADD(day,29,GETDATE()),
                       'ACTIVE', category FROM gym_packages WHERE code='SELF-30D'
                """, testMemberId);
        Long ptId = jdbcTemplate.queryForObject("SELECT id FROM gym_packages WHERE code='PT-05S'", Long.class);
        String order = "{\"packageId\":" + ptId + ",\"expectedPrice\":2000000}";
        mockMvc.perform(post("/memberships").header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON).content(order))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("đã có gói tập")));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM memberships WHERE member_id=?",
                Integer.class, testMemberId)).isOne();

        assertThat(jdbcTemplate.update("""
                UPDATE memberships SET status='EXPIRED', start_date=DATEADD(day,-30,GETDATE()),
                    end_date=DATEADD(day,-1,GETDATE()) WHERE member_id=? AND status='ACTIVE'
                """, testMemberId)).isOne();
        mockMvc.perform(post("/memberships").header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON).content(order))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.ptOnly").value(true))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.ptSessionsIncluded").value(5))
                .andExpect(jsonPath("$.data.ptSessionsRemaining").value(0));
    }

    @Test
    void guestsCanOnlyReadPublicFieldsOfAvailablePackages() throws Exception {
        jdbcTemplate.update("UPDATE gym_packages SET status='INACTIVE' WHERE code='SELF-90D'");
        jdbcTemplate.update("UPDATE gym_packages SET deleted=1 WHERE code='STD-90D'");
        var result = mockMvc.perform(get("/public/packages").param("status", "INACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isNotEmpty())
                .andReturn().getResponse();
        var offers = objectMapper.readTree(result.getContentAsString()).path("data").path("content");
        List<Long> available = jdbcTemplate.queryForList("""
                SELECT id FROM gym_packages WHERE status='ACTIVE' AND deleted=0
                AND category IN ('SELF','STANDARD','PREMIUM','PT_ONLY') ORDER BY duration_days, price, id
                """, Long.class);
        assertThat(offers).extracting(offer -> offer.path("id").asLong()).containsExactlyElementsOf(available);
        for (var offer : offers) {
            assertThat(offer.propertyNames()).containsExactlyInAnyOrder("id", "name", "description", "price",
                    "durationDays", "benefits", "category", "ptSessionsIncluded", "groupClasses", "allowSauna");
        }
        mockMvc.perform(post("/public/packages")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/packages")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/packages/{id}", available.getFirst())).andExpect(status().isUnauthorized());
    }

    @Test
    void roleAccessAndValidationChecks() throws Exception {
        // EMPLOYEE & MEMBER cannot create/update/delete
        CreatePackageRequest validReq = new CreatePackageRequest(
                "FORB-01", "Forbidden Pkg", null, null,
                new BigDecimal("500000"), null, 30, 1, null, 0, false, false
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
                BigDecimal.ZERO, null, 0, 1, null, 0, false, false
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
