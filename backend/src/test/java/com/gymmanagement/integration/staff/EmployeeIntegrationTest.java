package com.gymmanagement.integration.staff;

import com.gymmanagement.dto.request.staff.CreateEmployeeRequest;
import com.gymmanagement.dto.request.staff.UpdateEmployeeRequest;
import com.gymmanagement.dto.request.staff.UpdateEmployeeStatusRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.enums.account.Gender;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.staff.EmployeeShift;
import com.gymmanagement.enums.staff.EmployeeStatus;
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

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EmployeeIntegrationTest {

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
        User admin = saveUser("admin.emp.test@apex.gym", "0900000101", Role.ADMIN);
        User employee = saveUser("emp.emp.test@apex.gym", "0900000102", Role.EMPLOYEE);
        User member = saveUser("mem.emp.test@apex.gym", "0900000103", Role.MEMBER);

        adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
        employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(employee));
        memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(member));
    }

    @Test
    void adminCrudSearchAndTerminateEmployeeFlow() throws Exception {
        CreateEmployeeRequest createReq = new CreateEmployeeRequest(
                null,
                "Phạm Hồng Phúc",
                "phuc.nv@apex.gym",
                "0944112233",
                "Staff@123",
                "NV-TEST-01",
                Gender.MALE,
                LocalDate.of(1996, 8, 15),
                "Quận 1, TP.HCM",
                "Kế toán vận hành",
                EmployeeShift.FULL_TIME,
                new BigDecimal("16000000"),
                LocalDate.of(2025, 2, 1),
                "Nhân viên toàn thời gian"
        );

        MvcResult createRes = mockMvc.perform(post("/employees")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.employeeCode").value("NV-TEST-01"))
                .andExpect(jsonPath("$.data.email").value("phuc.nv@apex.gym"))
                .andExpect(jsonPath("$.data.account.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        long empId = created.path("data").path("id").asLong();

        mockMvc.perform(get("/employees")
                        .header("Authorization", "Bearer " + adminToken)
                        .param("keyword", "NV-TEST-01")
                        .param("position", "Kế toán")
                        .param("status", "ACTIVE")
                        .param("sortBy", "hireDate")
                        .param("sortDir", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(get("/employees/{id}", empId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.address").value("Quận 1, TP.HCM"));

        mockMvc.perform(put("/employees/{id}", empId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateEmployeeRequest(
                                "Phạm Hồng Phúc Updated",
                                "0944112299",
                                Gender.MALE,
                                LocalDate.of(1996, 8, 15),
                                "Quận 3, TP.HCM",
                                "Kế toán trưởng",
                                EmployeeShift.MORNING,
                                new BigDecimal("20000000"),
                                LocalDate.of(2025, 2, 1),
                                "Đã thăng chức"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.position").value("Kế toán trưởng"));

        mockMvc.perform(patch("/employees/{id}/status", empId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateEmployeeStatusRequest(
                                EmployeeStatus.TERMINATED, true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TERMINATED"))
                .andExpect(jsonPath("$.data.account.status").value("LOCKED"));

        // Duplicate employeeCode rollback verification
        CreateEmployeeRequest dupReq = new CreateEmployeeRequest(
                null, "Dup", "dup.emp@apex.gym", "0909555666", "Staff@123",
                "NV-TEST-01", null, null, null, "Lễ tân", null, null, null, null
        );
        mockMvc.perform(post("/employees")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dupReq)))
                .andExpect(status().isConflict());

        assertThat(userRepository.existsByEmailIgnoreCase("dup.emp@apex.gym")).isFalse();
    }

    @Test
    void nonAdminCannotAccessEmployeeEndpoints() throws Exception {
        mockMvc.perform(get("/employees")
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/employees")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/employees"))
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
