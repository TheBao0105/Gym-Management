package com.gymmanagement.integration.training;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.training.ScheduleRequest;
import com.gymmanagement.dto.request.training.WeeklyScheduleRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.staff.TrainerStatus;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.RoomType;
import com.gymmanagement.enums.training.ScheduleIntensity;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.RoomRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtTokenProvider;
import jakarta.persistence.EntityManager;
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
import java.time.format.DateTimeFormatter;
import java.util.Set;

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
    private EntityManager entityManager;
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
    void rejectLongSlotsAndFilterPtByTierBeforePagination() throws Exception {
        var start = LocalDateTime.now().plusDays(4).toLocalDate().atTime(8, 0);
        var invalid = new ScheduleRequest("Bad span", null, null, null, room1Id, trainer1Id,
                start, start.plusDays(82), 1, true);
        mockMvc.perform(post("/schedules").header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest());
        trainerRepository.findById(trainer1Id).orElseThrow()
                .setTrainerLevel(com.gymmanagement.enums.staff.TrainerLevel.ADVANCED);
        for (var coach : java.util.List.of(trainer1Id, trainer2Id)) {
            var time = coach.equals(trainer1Id) ? start : start.plusDays(1);
            var slot = new ScheduleRequest("Tier check", null, null, null, room1Id, coach, time, time.plusHours(1), 1, true);
            mockMvc.perform(post("/schedules").header("Authorization", "Bearer " + employeeToken)
                    .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(slot)))
                    .andExpect(status().isCreated());
        }
        for (var tier : java.util.List.of("SELF","BASIC","SILVER","GOLD","DIAMOND","PT_ONLY")) {
            int count = switch (tier) { case "SELF" -> 0; case "BASIC", "SILVER" -> 1; default -> 2; };
            var result = mockMvc.perform(get("/schedules").header("Authorization", "Bearer " + memberToken)
                    .param("keyword","Tier check").param("tier",tier).param("size","1")
                    .param("personalTraining","true").param("availableOnly","true"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(count));
            if (count == 1) result.andExpect(jsonPath("$.data.content[0].trainerId").value(trainer2Id));
        }
    }

    @Test
    void staffAndMemberCanSearchVietnameseScheduleNames() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(2).toLocalDate().atTime(8, 0);
        var request = new ScheduleRequest("Yoga buổi sáng", "Yoga", null, null, room1Id, trainer1Id,
                start, start.plusHours(1), 10);
        mockMvc.perform(post("/schedules").header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
        entityManager.flush();
        entityManager.clear();
        var storedTime = entityManager.createNativeQuery("""
                SELECT CONVERT(varchar(19),start_time,126) FROM schedules WHERE room_id=:room AND title=:title
                """, String.class).setParameter("room", room1Id).setParameter("title", request.title()).getSingleResult();
        String expectedTime = start.format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        org.assertj.core.api.Assertions.assertThat(storedTime).isEqualTo(expectedTime);
        for (String token : new String[] { employeeToken, memberToken }) {
            mockMvc.perform(get("/schedules").header("Authorization", "Bearer " + token)
                            .param("keyword", "buổi").param("roomId", room1Id.toString()).param("status", "SCHEDULED"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.content[0].startTime").value(expectedTime))
                    .andExpect(jsonPath("$.data.content[0].title").value("Yoga buổi sáng"));
        }
    }

    @Test
    void availablePtFilterAppliesBeforePaginationAndExcludesFullCancelledAndPastSlots() throws Exception {
        var start = LocalDateTime.now().plusDays(3).toLocalDate().atTime(9, 0);
        for (int i = 0; i < 6; i++) {
            var time = start.plusDays(i);
            var request = new ScheduleRequest("Slot " + i, null, null, null, room1Id, trainer1Id,
                    time, time.plusHours(1), 1, i != 0);
            mockMvc.perform(post("/schedules").header("Authorization", "Bearer " + employeeToken)
                            .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated());
        }
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE schedules SET booked_count=1 WHERE room_id=?1 AND title='Slot 1'")
                .setParameter(1, room1Id).executeUpdate();
        entityManager.createNativeQuery("UPDATE schedules SET status='CANCELLED' WHERE room_id=?1 AND title='Slot 2'")
                .setParameter(1, room1Id).executeUpdate();
        entityManager.createNativeQuery("""
                UPDATE schedules SET start_time=DATEADD(day,-2,SYSDATETIME()), end_time=DATEADD(day,-1,SYSDATETIME())
                WHERE room_id=?1 AND title='Slot 3'
                """).setParameter(1, room1Id).executeUpdate();
        entityManager.clear();
        for (String token : new String[]{employeeToken, memberToken}) {
            mockMvc.perform(get("/schedules").header("Authorization", "Bearer " + token)
                            .param("roomId", room1Id.toString()).param("personalTraining", "true")
                            .param("availableOnly", "true").param("size", "1").param("page", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(2))
                    .andExpect(jsonPath("$.data.totalPages").value(2))
                    .andExpect(jsonPath("$.data.content[0].title").value("Slot 5"));
            mockMvc.perform(get("/schedules").header("Authorization", "Bearer " + token)
                            .param("roomId", room1Id.toString()).param("personalTraining", "false"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.content[0].title").value("Slot 0"));
        }
    }

    @Test
    void memberCalendarUsesStartTimeEvenWhenClassEndsOutsideTheWeek() throws Exception {
        LocalDateTime from = LocalDateTime.now().plusDays(1).toLocalDate().atTime(10, 0);
        LocalDateTime until = from.plusDays(7);
        for (LocalDateTime start : new LocalDateTime[] {from, until.minusMinutes(30), until}) {
            boolean outside = start.equals(until);
            var request = new ScheduleRequest("Calendar boundary", "Yoga", null, null,
                    outside ? room2Id : room1Id, null, start, start.plusHours(1), 10);
            mockMvc.perform(post("/schedules").header("Authorization", "Bearer " + employeeToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(get("/schedules").header("Authorization", "Bearer " + memberToken)
                        .param("keyword", "Calendar boundary").param("status", "SCHEDULED")
                        .param("fromTime", from.toString()).param("toTime", until.toString())
                        .param("sortBy", "startTime").param("sortDir", "asc")
                        .param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.content[0].roomId").value(room1Id))
                .andExpect(jsonPath("$.data.content[0].startTime").value(until.minusMinutes(30) + ":00"));
    }

    @Test
    void scheduleMustFitWithinTheSameOpeningDay() throws Exception {
        var day = LocalDateTime.now().plusDays(2).toLocalDate();
        for (var start : new LocalDateTime[]{day.atTime(5, 59), day.atTime(21, 1), day.atTime(23, 30),
                day.atTime(6, 0), day.atTime(21, 0)}) {
            var request = new ScheduleRequest("Opening hours", "Yoga", null, null, room1Id, null,
                    start, start.plusHours(1), 10);
            var result = mockMvc.perform(post("/schedules").header("Authorization", "Bearer " + employeeToken)
                    .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)));
            if (start.equals(day.atTime(6, 0)) || start.equals(day.atTime(21, 0))) {
                result.andExpect(status().isCreated());
            } else {
                result.andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("06:00–22:00")));
            }
        }
    }

    @Test
    void scheduleCrudOverlapAndCancelFlow() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(2).withHour(18).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);

        ScheduleRequest req = new ScheduleRequest(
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
                        .content(objectMapper.writeValueAsString(new ScheduleRequest(
                                "Trùng phòng", "YOGA", null, null,
                                room1Id, trainer2Id, start.plusMinutes(30), end.plusMinutes(30), 10
                        ))))
                .andExpect(status().isConflict());

        // Overlapping trainer in different room -> 409 Conflict
        mockMvc.perform(post("/schedules")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ScheduleRequest(
                                "Trùng HLV", "YOGA", null, null,
                                room2Id, trainer1Id, start.plusMinutes(15), end.plusMinutes(15), 10
                        ))))
                .andExpect(status().isConflict());

        // A different trainer in a different area can teach at the exact same time.
        mockMvc.perform(post("/schedules")
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ScheduleRequest(
                                "Parallel class", "YOGA", null, null, room2Id, trainer2Id, start, end, 10))))
                .andExpect(status().isCreated());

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
                        .content(objectMapper.writeValueAsString(new ScheduleRequest(
                                "HIIT Burn Pro", "HIIT", ScheduleIntensity.EXTREME, "Nâng cao",
                                room1Id, trainer1Id, start, end, 18
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.capacity").value(18));

        // Cancel schedule
        mockMvc.perform(delete("/schedules/{id}", scheduleId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CancelRequest("Bảo trì điện"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
    }

    @Test
    void memberForbiddenOnWriteAndUnauthenticated401() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(2).toLocalDate().atTime(8, 0);
        ScheduleRequest req = new ScheduleRequest(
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

    @Test
    void weeklyPtIsInclusiveAndRestrictedToStaffWithAnAssignedTrainer() throws Exception {
        var start = LocalDateTime.now().plusDays(2).toLocalDate().atTime(9, 0);
        var slot = new ScheduleRequest("PT Weekly", "Strength", null, null, room1Id, trainer1Id,
                start, start.plusHours(1), 1, true);
        var days = Set.of(start.getDayOfWeek(), start.plusDays(2).getDayOfWeek());
        var series = new WeeklyScheduleRequest(slot, days, start.plusDays(7).toLocalDate());
        weekly(memberToken, series).andExpect(status().isForbidden());
        weekly(employeeToken, new WeeklyScheduleRequest(slot, Set.of(), series.repeatUntil()))
                .andExpect(status().isBadRequest());
        weekly(employeeToken, new WeeklyScheduleRequest(slot, days, start.minusDays(1).toLocalDate()))
                .andExpect(status().isBadRequest());
        for (var invalid : new ScheduleRequest[] {
                new ScheduleRequest("PT", null, null, null, room1Id, null, start, start.plusHours(1), 1, true),
                new ScheduleRequest("PT", null, null, null, room1Id, trainer1Id, start, start.plusHours(1), 2, true),
                new ScheduleRequest("PT", null, null, null, room1Id, trainer1Id, start, start.plusDays(1), 1, true) }) {
            weekly(employeeToken, new WeeklyScheduleRequest(invalid, days, series.repeatUntil()))
                    .andExpect(status().isBadRequest());
        }
        weekly(employeeToken, series).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].personalTraining").value(true))
                .andExpect(jsonPath("$.data[1].startTime").value(start.plusDays(2) + ":00"))
                .andExpect(jsonPath("$.data[2].endTime").value(start.plusDays(7).plusHours(1) + ":00"));
        mockMvc.perform(get("/trainers/{id}/schedules", trainer1Id)
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].personalTraining").value(true));
    }

    @Test
    void seriesScopeAndTrainerTimeOffAreEnforced() throws Exception {
        String admin = tokenFor("admin.series@apex.gym", "0900000708", Role.ADMIN);
        var start = java.time.LocalDate.now().plusDays(5).atTime(9, 0);
        var request = new ScheduleRequest("Series", "Yoga", null, null, room1Id, trainer1Id,
                start, start.plusHours(1), 6, false);
        var weekly = new WeeklyScheduleRequest(request, Set.of(start.getDayOfWeek()), start.plusDays(14).toLocalDate());
        var result = weekly(employeeToken, weekly).andExpect(status().isCreated()).andReturn();
        var lessons = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        String key = lessons.get(0).path("seriesId").asText();
        org.assertj.core.api.Assertions.assertThat(key).hasSize(36);
        var change = new ScheduleRequest("Updated", "Yoga", null, null, room1Id, trainer1Id,
                start.plusDays(7).plusHours(1), start.plusDays(7).plusHours(2), 6, false);
        mockMvc.perform(put("/schedules/{id}", lessons.get(1).path("id").asLong()).param("scope","FOLLOWING")
                        .header("Authorization","Bearer " + employeeToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(change)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.seriesId").value(key));
        entityManager.flush();
        entityManager.clear();
        var stored = entityManager.createQuery("select s.title from Schedule s where s.seriesId=:id order by s.startTime",
                String.class).setParameter("id",key).getResultList();
        org.assertj.core.api.Assertions.assertThat(stored).containsExactly("Series","Updated","Updated");
        String url = "/pt/trainers/" + trainer1Id + "/hours";
        mockMvc.perform(get(url).header("Authorization","Bearer " + employeeToken)).andExpect(status().isForbidden());
        var leave = start.plusDays(21);
        var window = java.util.Map.of("start",leave, "end",leave.plusHours(1));
        mockMvc.perform(post(url).header("Authorization","Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(window)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
        weekly(employeeToken, new WeeklyScheduleRequest(request, Set.of(start.getDayOfWeek()),leave.toLocalDate()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString(leave.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")))));
    }

    @Test
    void weeklyConflictsListBothDatesAndLeaveFreeDatesUnchanged() throws Exception {
        var start = LocalDateTime.now().plusDays(3).toLocalDate().atTime(9, 0);
        for (int offset : new int[] {7, 14}) {
            var existing = new ScheduleRequest("Existing", null, null, null,
                    offset == 7 ? room1Id : room2Id, offset == 7 ? trainer2Id : trainer1Id,
                    start.plusDays(offset), start.plusDays(offset).plusHours(1), 1);
            mockMvc.perform(post("/schedules").header("Authorization", "Bearer " + employeeToken)
                    .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(existing)))
                    .andExpect(status().isCreated());
        }
        var slot = new ScheduleRequest("Conflict series", null, null, null, room1Id, trainer1Id,
                start, start.plusHours(1), 1);
        var dates = Set.of(start.getDayOfWeek());
        var format = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        weekly(employeeToken, new WeeklyScheduleRequest(slot, dates, start.plusDays(14).toLocalDate()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(
                        start.plusDays(7).format(format) + " (phòng)")))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(
                        start.plusDays(14).format(format) + " (HLV)")));
        weekly(employeeToken, new WeeklyScheduleRequest(slot, dates, start.toLocalDate()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.length()").value(1));
    }

    private org.springframework.test.web.servlet.ResultActions weekly(String token, WeeklyScheduleRequest request)
            throws Exception {
        return mockMvc.perform(post("/schedules/weekly").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)));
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
        t.setSessionRate(200000L);
        String phone = "090000071" + code.charAt(code.length() - 1);
        t.setUserId(saveUser(code + "@apex.gym", phone, Role.TRAINER).getId());
        trainerRepository.saveAndFlush(t);
        entityManager.refresh(t);
        return t.getId();
    }

    private String tokenFor(String email, String phone, Role role) {
        return jwtTokenProvider.generateAccessToken(new CustomUserDetails(saveUser(email, phone, role)));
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
