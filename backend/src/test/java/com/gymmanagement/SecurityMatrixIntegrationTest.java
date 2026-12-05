package com.gymmanagement;

import com.gymmanagement.entity.User;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.JwtTokenProvider;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SecurityMatrixIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String adminToken;
    private String employeeToken;
    private String memberToken;

    @BeforeEach
    void setUp() {
        adminToken = tokenFor("sec.admin@apex.gym", "0900001401", Role.ADMIN);
        employeeToken = tokenFor("sec.emp@apex.gym", "0900001402", Role.EMPLOYEE);
        memberToken = tokenFor("sec.mem@apex.gym", "0900001403", Role.MEMBER);
    }

    @Test
    void unauthenticatedRequestsAreRejectedAcrossProtectedModules() throws Exception {
        for (String path : new String[]{
                "/auth/me", "/users", "/employees", "/members", "/packages",
                "/memberships", "/rooms", "/trainers", "/schedules",
                "/bookings", "/payments/history", "/checkin/history",
                "/ai-coach/history", "/statistics/dashboard"
        }) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void roleBoundariesEnforcedAcrossAdminEmployeeMember() throws Exception {
        // Admin-only endpoints reject EMPLOYEE and MEMBER
        for (String adminOnlyPath : new String[]{"/users", "/employees", "/statistics/revenue"}) {
            mockMvc.perform(get(adminOnlyPath).header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
            mockMvc.perform(get(adminOnlyPath).header("Authorization", "Bearer " + employeeToken))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get(adminOnlyPath).header("Authorization", "Bearer " + memberToken))
                    .andExpect(status().isForbidden());
        }

        // Staff+Admin endpoints reject MEMBER
        for (String staffPath : new String[]{
                "/members", "/memberships", "/bookings", "/statistics/members", "/statistics/checkins"
        }) {
            mockMvc.perform(get(staffPath).header("Authorization", "Bearer " + employeeToken))
                    .andExpect(status().isOk());
            mockMvc.perform(get(staffPath).header("Authorization", "Bearer " + memberToken))
                    .andExpect(status().isForbidden());
        }

        // SePay webhook rejects missing/invalid Apikey with 401
        mockMvc.perform(post("/payments/webhook/sepay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":1,\"transferType\":\"in\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void swaggerOpenApiDocsContainAllModules() throws Exception {
        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();

        String json = result.getResponse().getContentAsString();
        assertThat(json).contains("/auth/login");
        assertThat(json).contains("/users");
        assertThat(json).contains("/employees");
        assertThat(json).contains("/members");
        assertThat(json).contains("/packages");
        assertThat(json).contains("/memberships");
        assertThat(json).contains("/rooms");
        assertThat(json).contains("/trainers");
        assertThat(json).contains("/schedules");
        assertThat(json).contains("/bookings");
        assertThat(json).contains("/payments/create-qr");
        assertThat(json).contains("/payments/webhook/sepay");
        assertThat(json).contains("/checkin/scan");
        assertThat(json).contains("/ai-coach/chat");
        assertThat(json).contains("/statistics/dashboard");
    }

    private String tokenFor(String email, String phone, Role role) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode("Test@1234"));
        u.setFullName("Sec " + role.name());
        u.setPhone(phone);
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        return jwtTokenProvider.generateAccessToken(new CustomUserDetails(userRepository.save(u)));
    }
}
