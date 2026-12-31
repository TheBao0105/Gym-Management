package com.gymmanagement.integration.training;

import com.gymmanagement.dto.request.training.CreateRoomRequest;
import com.gymmanagement.dto.request.training.UpdateRoomRequest;
import com.gymmanagement.dto.request.training.UpdateRoomStatusRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.RoomType;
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
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomIntegrationTest {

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
        adminToken = tokenFor("admin.room.test@apex.gym", "0900000501", Role.ADMIN);
        employeeToken = tokenFor("emp.room.test@apex.gym", "0900000502", Role.EMPLOYEE);
        memberToken = tokenFor("mem.room.test@apex.gym", "0900000503", Role.MEMBER);
    }

    @Test
    void adminAndEmployeeCrudAndSoftDeleteRoom() throws Exception {
        CreateRoomRequest createReq = new CreateRoomRequest(
                "R-PT-VIP",
                "Phòng PT VIP Test",
                RoomType.PT_VIP,
                "Phòng tập 1-1 riêng tư",
                4,
                10,
                List.of("Rack", "Dumbbell")
        );

        MvcResult createRes = mockMvc.perform(post("/rooms")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").value("R-PT-VIP"))
                .andReturn();

        long roomId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(get("/rooms")
                        .header("Authorization", "Bearer " + memberToken)
                        .param("keyword", "R-PT-VIP")
                        .param("roomType", "PT_VIP"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(put("/rooms/{id}", roomId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateRoomRequest(
                                "Phòng PT VIP Updated", RoomType.PT_VIP, "Updated", 6, 12, List.of("Rack")
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.capacity").value(6));

        mockMvc.perform(patch("/rooms/{id}/status", roomId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateRoomStatusRequest(RoomStatus.MAINTENANCE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("MAINTENANCE"));

        // Employee cannot soft delete (ADMIN only)
        mockMvc.perform(delete("/rooms/{id}", roomId)
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/rooms/{id}", roomId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
    }

    @Test
    void memberForbiddenOnWriteAndValidation() throws Exception {
        CreateRoomRequest valid = new CreateRoomRequest(
                "R-M", "Room M", RoomType.OTHER, null, 10, 0, null
        );
        mockMvc.perform(post("/rooms")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(valid)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/rooms"))
                .andExpect(status().isUnauthorized());

        CreateRoomRequest invalid = new CreateRoomRequest(
                "R-INV", "Invalid Cap", RoomType.OTHER, null, 0, 0, null
        );
        mockMvc.perform(post("/rooms")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());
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
