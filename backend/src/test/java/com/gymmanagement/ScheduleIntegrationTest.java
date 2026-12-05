package com.gymmanagement;

import com.gymmanagement.dto.request.CancelScheduleRequest;
import com.gymmanagement.dto.request.CreateScheduleRequest;
import com.gymmanagement.dto.request.UpdateScheduleRequest;
import com.gymmanagement.entity.Room;
import com.gymmanagement.entity.Trainer;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.*;
import com.gymmanagement.repository.RoomRepository;
import com.gymmanagement.repository.TrainerRepository;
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

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ScheduleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private RoomRepository roomRepository;
    @Autowired
    private TrainerRepository trainerRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String employeeToken;
    private String memberToken;
    private Long room1Id;
    private Long room2Id;
    private Long trainer1Id;
    private Long trainer2Id;

    @BeforeEach
    void setUp() {
        employeeToken = tokenFor("emp.sch.test@apex.gym", "0900000701", Role.EMPLOYEE);
        memberToken = tokenFor("mem.sch.test@apex.gym", "0900000702", Role.MEMBER);

        room1Id = saveRoom("R-SCH-1", "Phòng Lịch 1", 20);
        room2Id = saveRoom("R-SCH-2", "Phòng Lịch 2", 20);
        trainer1Id = saveTrainer("PT-SCH-1", "HLV Lịch 1");
        trainer2Id = saveTrainer("PT-SCH-2", "HLV Lịch 2");
    }

    @Test
    void scheduleCrudOverlapAndCancelFlow() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(2).withHour(18).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);

        CreateScheduleRequest req = new CreateScheduleRequest(
                "HIIT Burn", "HIIT", ScheduleIntensity.HIGH, "Đốt mỡ",
                room1Id, trainer1Id, start, end, 15
        );

        MvcResult createRes = mockMvc.perform(post("/schedules")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.title").value("HIIT Burn"))
                .andExpect(jsonPath("$.data.availableSpots").value(15))
                .andReturn();

        long scheduleId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Overlapping room with different trainer -> 409 Conflict
        mockMvc.perform(post("/schedules")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateScheduleRequest(
                                "Trùng phòng", "YOGA", null, null,
                                room1Id, trainer2Id, start.plusMinutes(30), end.plusMinutes(30), 10
                        ))))
                .andExpect(status().isConflict());

        // Overlapping trainer in different room -> 409 Conflict
        mockMvc.perform(post("/schedules")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateScheduleRequest(
                                "Trùng HLV", "YOGA", null, null,
                                room2Id, trainer1Id, start.plusMinutes(15), end.plusMinutes(15), 10
                        ))))
                .andExpect(status().isConflict());

        // Member can search/view schedules
        mockMvc.perform(get("/schedules")
                        .header("Authorization", "Bearer " + memberToken)
                        .param("keyword", "HIIT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        // Update schedule
        mockMvc.perform(put("/schedules/{id}", scheduleId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateScheduleRequest(
                                "HIIT Burn Pro", "HIIT", ScheduleIntensity.EXTREME, "Nâng cao",
                                room1Id, trainer1Id, start, end, 18
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.capacity").value(18));

        // Cancel schedule
        mockMvc.perform(delete("/schedules/{id}", scheduleId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CancelScheduleRequest("Bảo trì điện"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
    }

    @Test
    void memberForbiddenOnWriteAndUnauthenticated401() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(2);
        CreateScheduleRequest req = new CreateScheduleRequest(
                "No Auth", "YOGA", null, null, room1Id, trainer1Id, start, start.plusHours(1), 10
        );
        mockMvc.perform(post("/schedules")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/schedules"))
                .andExpect(status().isUnauthorized());
    }

    private Long saveRoom(String code, String name, int capacity) {
        Room r = new Room();
        r.setCode(code);
        r.setName(name);
        r.setRoomType(RoomType.GYM_FLOOR);
        r.setCapacity(capacity);
        r.setStatus(RoomStatus.ACTIVE);
        return roomRepository.save(r).getId();
    }

    private Long saveTrainer(String code, String name) {
        Trainer t = new Trainer();
        t.setCode(code);
        t.setFullName(name);
        t.setStatus(TrainerStatus.ACTIVE);
        return trainerRepository.save(t).getId();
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
