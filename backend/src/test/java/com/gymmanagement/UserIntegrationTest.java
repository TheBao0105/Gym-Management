package com.gymmanagement;

import com.gymmanagement.dto.request.CreateUserRequest;
import com.gymmanagement.dto.request.UpdateUserRequest;
import com.gymmanagement.dto.request.UpdateUserRoleRequest;
import com.gymmanagement.dto.request.UpdateUserStatusRequest;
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
