package com.gymmanagement;

import com.gymmanagement.dto.request.CreateTrainerRequest;
import com.gymmanagement.dto.request.UpdateTrainerRequest;
import com.gymmanagement.dto.request.UpdateTrainerStatusRequest;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.TrainerStatus;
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
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TrainerIntegrationTest {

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
        adminToken = tokenFor("admin.trn.test@apex.gym", "0900000601", Role.ADMIN);
        employeeToken = tokenFor("emp.trn.test@apex.gym", "0900000602", Role.EMPLOYEE);
        memberToken = tokenFor("mem.trn.test@apex.gym", "0900000603", Role.MEMBER);
    }

    @Test
    void adminAndEmployeeCrudSchedulesAndSoftDeleteTrainer() throws Exception {
        CreateTrainerRequest createReq = new CreateTrainerRequest(
                "PT-TEST-01",
                "Nguyễn Văn HLV",
                "Coach Max",
                "0909333444",
                "coach.max@apex.gym",
                List.of("Boxing", "Cardio"),
                List.of("ACE CPT"),
                "HLV chuyên nghiệp",
                4,
                new BigDecimal("420000"),
                null
        );

        MvcResult createRes = mockMvc.perform(post("/trainers")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("PT-TEST-01"))
                .andReturn();

        long trainerId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(get("/trainers")
                        .header("Authorization", "Bearer " + memberToken)
                        .param("keyword", "Coach Max")
                        .param("specialty", "Boxing"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(get("/trainers/{id}/schedules", trainerId)
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());

        mockMvc.perform(put("/trainers/{id}", trainerId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTrainerRequest(
                                "Nguyễn Văn HLV Updated", "Coach Max", "0909333444", "coach.max@apex.gym",
                                List.of("Boxing"), List.of("ACE"), "Bio", 5, new BigDecimal("450000"), null
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.experienceYears").value(5));

        mockMvc.perform(patch("/trainers/{id}/status", trainerId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateTrainerStatusRequest(TrainerStatus.ON_LEAVE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ON_LEAVE"));

        mockMvc.perform(delete("/trainers/{id}", trainerId)
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/trainers/{id}", trainerId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void memberForbiddenOnWriteAndUnauthenticated401() throws Exception {
        CreateTrainerRequest req = new CreateTrainerRequest(
                "PT-M", "Trainer M", null, null, null, null, null, null, 1, null, null
        );
        mockMvc.perform(post("/trainers")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/trainers"))
                .andExpect(status().isUnauthorized());
    }

    private String tokenFor(String email, String phone, Role role) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode("Test@1234"));
        u.setFullName("User " + role.name());
        u.setPhone(phone);
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        return jwtTokenProvider.generateAccessToken(new CustomUserDetails(userRepository.save(u)));
    }
}
