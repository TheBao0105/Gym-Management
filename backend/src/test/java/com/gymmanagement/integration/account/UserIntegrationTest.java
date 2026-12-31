package com.gymmanagement.integration.account;

import com.gymmanagement.dto.request.account.CreateUserRequest;
import com.gymmanagement.dto.request.account.UpdateUserRequest;
import com.gymmanagement.dto.request.account.UpdateUserRoleRequest;
import com.gymmanagement.dto.request.account.UpdateUserStatusRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.repository.account.UserRepository;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UserIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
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
        User admin = saveUser("admin.usr.test@apex.gym", "0900000001", Role.ADMIN);
        User employee = saveUser("emp.usr.test@apex.gym", "0900000002", Role.EMPLOYEE);
        User member = saveUser("mem.usr.test@apex.gym", "0900000003", Role.MEMBER);

        adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
        employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(employee));
        memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(member));
    }

    @Test
    void adminCanCreateSearchUpdateLockAndChangeRole() throws Exception {
        CreateUserRequest createReq = new CreateUserRequest(
                "Trần Văn Quản Lý",
                "new.staff.usr@apex.gym",
                "0912000111",
                "Staff@123",
                Role.EMPLOYEE
        );

        MvcResult createRes = mockMvc.perform(post("/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.email").value("new.staff.usr@apex.gym"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        long userId = created.path("data").path("id").asLong();

        mockMvc.perform(get("/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("keyword", "new.staff.usr")
                        .param("role", "EMPLOYEE")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(get("/users/{id}", userId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Trần Văn Quản Lý"));

        mockMvc.perform(put("/users/{id}", userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserRequest(
                                "Trần Văn Đã Sửa", "0912000222", null
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Trần Văn Đã Sửa"));

        mockMvc.perform(patch("/users/{id}/status", userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserStatusRequest(UserStatus.LOCKED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("LOCKED"));

        mockMvc.perform(patch("/users/{id}/role", userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserRoleRequest(Role.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("ADMIN"));
    }

    @Test
    void adminCreatedMemberHasProfileAndKeepsQrWhenRoleIsRestored() throws Exception {
        String email = "profile.usr.test@apex.gym";
        mockMvc.perform(post("/users").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateUserRequest(
                                "Hội viên mới", email, null, "Test@1234", Role.MEMBER))))
                .andExpect(status().isCreated());
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        String token = jwtTokenProvider.generateAccessToken(new CustomUserDetails(user));
        mockMvc.perform(get("/members/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(email))
                .andExpect(jsonPath("$.data.memberCode").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
        MvcResult qr = mockMvc.perform(get("/checkin/my-qr").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.qrPayload").isNotEmpty()).andReturn();
        String payload = objectMapper.readTree(qr.getResponse().getContentAsByteArray()).at("/data/qrPayload").asString();
        changeRole(user.getId(), Role.EMPLOYEE);
        changeRole(user.getId(), Role.MEMBER);
        mockMvc.perform(get("/checkin/my-qr").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.qrPayload").value(payload));
    }

    @Test
    void assigningMemberRoleCreatesMissingProfile() throws Exception {
        User user = userRepository.findByEmailIgnoreCase("emp.usr.test@apex.gym").orElseThrow();
        changeRole(user.getId(), Role.MEMBER);
        String token = jwtTokenProvider.generateAccessToken(new CustomUserDetails(user));
        mockMvc.perform(get("/members/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(user.getEmail()))
                .andExpect(jsonPath("$.data.memberCode").isNotEmpty());
    }

    private void changeRole(Long id, Role role) throws Exception {
        mockMvc.perform(patch("/users/{id}/role", id).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateUserRoleRequest(role))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value(role.name()));
    }

    @Test
    void malformedFiltersAndMissingPayrollMonthAreClientErrors() throws Exception {
        for (String path : java.util.List.of("/users?role=invalid", "/members/bad-id", "/payments/history?status=invalid",
                "/pt/trainers/1", "/pt/trainers/1?month=2026-13")) {
            mockMvc.perform(get(path).header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void employeeAndMemberAreForbiddenOnUserEndpoints() throws Exception {
        mockMvc.perform(get("/users")
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/users")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/users"))
                .andExpect(status().isUnauthorized());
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
