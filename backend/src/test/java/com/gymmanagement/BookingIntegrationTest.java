package com.gymmanagement;

import com.gymmanagement.dto.request.CancelBookingRequest;
import com.gymmanagement.dto.request.CreateBookingRequest;
import com.gymmanagement.dto.request.UpdateBookingStatusRequest;
import com.gymmanagement.entity.*;
import com.gymmanagement.enums.*;
import com.gymmanagement.repository.*;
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
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BookingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private PackageRepository packageRepository;
    @Autowired
    private MembershipRepository membershipRepository;
    @Autowired
    private RoomRepository roomRepository;
    @Autowired
    private ScheduleRepository scheduleRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String employeeToken;
    private String member1Token;
    private String member2Token;
    private Long member1Id;
    private Long scheduleId;

    @BeforeEach
    void setUp() {
        User emp = saveUser("emp.bk.test@apex.gym", "0900000801", Role.EMPLOYEE);
        User u1 = saveUser("mem1.bk.test@apex.gym", "0900000802", Role.MEMBER);
        User u2 = saveUser("mem2.bk.test@apex.gym", "0900000803", Role.MEMBER);

        Member m1 = saveMember(u1, "APX-BK-01", "tok-bk-1");
        Member m2 = saveMember(u2, "APX-BK-02", "tok-bk-2");
        member1Id = m1.getId();

        GymPackage pkg = new GymPackage();
        pkg.setCode("BK-PKG-01");
        pkg.setName("Booking Pkg");
        pkg.setPrice(new BigDecimal("1000000"));
        pkg.setDurationDays(30);
        pkg.setDurationMonths(1);
        pkg.setStatus(PackageStatus.ACTIVE);
        pkg = packageRepository.save(pkg);

        // Only member1 has an ACTIVE membership
        Membership ms1 = new Membership();
        ms1.setMember(m1);
        ms1.setGymPackage(pkg);
        ms1.setPackageName(pkg.getName());
        ms1.setDurationMonths(1);
        ms1.setDurationDays(30);
        ms1.setPriceAtPurchase(pkg.getPrice());
        ms1.setStartDate(LocalDate.now().minusDays(1));
        ms1.setEndDate(LocalDate.now().plusDays(29));
        ms1.setStatus(MembershipStatus.ACTIVE);
        membershipRepository.save(ms1);

        Room room = new Room();
        room.setCode("R-BK-01");
        room.setName("Phòng Booking Test");
        room.setRoomType(RoomType.YOGA);
        room.setCapacity(10);
        room.setStatus(RoomStatus.ACTIVE);
        room = roomRepository.save(room);

        Schedule schedule = new Schedule();
        schedule.setTitle("Yoga Chiều Test");
        schedule.setRoom(room);
        schedule.setStartTime(LocalDateTime.now().plusDays(1));
        schedule.setEndTime(LocalDateTime.now().plusDays(1).plusHours(1));
        schedule.setCapacity(5);
        schedule.setBookedCount(0);
        schedule.setStatus(ScheduleStatus.SCHEDULED);
        scheduleId = scheduleRepository.save(schedule).getId();

        employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(emp));
        member1Token = jwtTokenProvider.generateAccessToken(new CustomUserDetails(u1));
        member2Token = jwtTokenProvider.generateAccessToken(new CustomUserDetails(u2));
    }

    @Test
    void memberBookingCancelRebookAndCompleteFlow() throws Exception {
        // Member2 without active membership -> 400
        mockMvc.perform(post("/bookings")
                        .header("Authorization", "Bearer " + member2Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateBookingRequest(null, scheduleId, null))))
                .andExpect(status().isBadRequest());

        // Member1 books -> 201
        MvcResult createRes = mockMvc.perform(post("/bookings")
                        .header("Authorization", "Bearer " + member1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateBookingRequest(null, scheduleId, "Đặt chỗ"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("BOOKED"))
                .andReturn();

        long bookingId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        assertThat(scheduleRepository.findById(scheduleId).orElseThrow().getBookedCount()).isEqualTo(1);

        // Duplicate booking -> 409 Conflict
        mockMvc.perform(post("/bookings")
                        .header("Authorization", "Bearer " + member1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateBookingRequest(null, scheduleId, null))))
                .andExpect(status().isConflict());

        // Member1 views own bookings
        mockMvc.perform(get("/bookings/my")
                        .header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));

        // Member2 cannot view Member1's booking
        mockMvc.perform(get("/bookings/{id}", bookingId)
                        .header("Authorization", "Bearer " + member2Token))
                .andExpect(status().isForbidden());

        // Member1 cancels -> bookedCount returns to 0
        mockMvc.perform(patch("/bookings/{id}/cancel", bookingId)
                        .header("Authorization", "Bearer " + member1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CancelBookingRequest("Đổi lịch"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        assertThat(scheduleRepository.findById(scheduleId).orElseThrow().getBookedCount()).isEqualTo(0);

        // Member1 re-books -> succeeds
        MvcResult rebookRes = mockMvc.perform(post("/bookings")
                        .header("Authorization", "Bearer " + member1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateBookingRequest(null, scheduleId, "Đặt lại"))))
                .andExpect(status().isCreated())
                .andReturn();
        long rebookId = objectMapper.readTree(rebookRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        // Employee marks COMPLETED
        mockMvc.perform(patch("/bookings/{id}/status", rebookId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateBookingStatusRequest(BookingStatus.COMPLETED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // Member cannot list all bookings -> 403, unauthenticated -> 401
        mockMvc.perform(get("/bookings")
                        .header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/bookings"))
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

    private Member saveMember(User user, String code, String token) {
        Member m = new Member();
        m.setUser(user);
        m.setMemberCode(code);
        m.setJoinDate(LocalDate.now());
        m.setStatus(MemberStatus.ACTIVE);
        m.setCheckinToken(token);
        return memberRepository.save(m);
    }
}
