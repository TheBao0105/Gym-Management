package com.gymmanagement;

import com.gymmanagement.dto.request.CreateBookingRequest;
import com.gymmanagement.entity.*;
import com.gymmanagement.enums.*;
import com.gymmanagement.repository.*;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
class BookingConcurrencyIntegrationTest {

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
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void twoUsersBookingLastSpotConcurrentlyOnlyOneSucceeds() throws Exception {
        User u1 = createUser("conc1@apex.gym", "0900000901");
        User u2 = createUser("conc2@apex.gym", "0900000902");
        Member m1 = createMember(u1, "APX-CONC-1", "conc-tok-1");
        Member m2 = createMember(u2, "APX-CONC-2", "conc-tok-2");

        GymPackage pkg = new GymPackage();
        pkg.setCode("CONC-PKG");
        pkg.setName("Concurrency Pkg");
        pkg.setPrice(new BigDecimal("500000"));
        pkg.setDurationDays(30);
        pkg.setDurationMonths(1);
        pkg.setStatus(PackageStatus.ACTIVE);
        pkg = packageRepository.save(pkg);

        Membership ms1 = createActiveMembership(m1, pkg);
        Membership ms2 = createActiveMembership(m2, pkg);

        Room room = new Room();
        room.setCode("R-CONC");
        room.setName("Phòng Concurrency");
        room.setRoomType(RoomType.PT_VIP);
        room.setCapacity(1);
        room.setStatus(RoomStatus.ACTIVE);
        room = roomRepository.save(room);

        Schedule schedule = new Schedule();
        schedule.setTitle("PT 1-1 Slot Cuối");
        schedule.setRoom(room);
        schedule.setStartTime(LocalDateTime.now().plusDays(3));
        schedule.setEndTime(LocalDateTime.now().plusDays(3).plusHours(1));
        schedule.setCapacity(1);
        schedule.setBookedCount(0);
        schedule.setStatus(ScheduleStatus.SCHEDULED);
        schedule = scheduleRepository.save(schedule);

        String token1 = jwtTokenProvider.generateAccessToken(new CustomUserDetails(u1));
        String token2 = jwtTokenProvider.generateAccessToken(new CustomUserDetails(u2));
        Long scheduleId = schedule.getId();

        try {
            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);

            Callable<Integer> task1 = () -> executeBooking(token1, scheduleId, ready, start);
            Callable<Integer> task2 = () -> executeBooking(token2, scheduleId, ready, start);

            Future<Integer> f1 = pool.submit(task1);
            Future<Integer> f2 = pool.submit(task2);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            statuses.add(f1.get(15, TimeUnit.SECONDS));
            statuses.add(f2.get(15, TimeUnit.SECONDS));
            pool.shutdown();

            assertThat(statuses).containsExactlyInAnyOrder(201, 409);

            Schedule reloaded = scheduleRepository.findById(scheduleId).orElseThrow();
            assertThat(reloaded.getBookedCount()).isEqualTo(1);
        } finally {
            jdbcTemplate.update("DELETE FROM bookings WHERE schedule_id = ?", schedule.getId());
            jdbcTemplate.update("DELETE FROM schedules WHERE id = ?", schedule.getId());
            jdbcTemplate.update("DELETE FROM rooms WHERE id = ?", room.getId());
            jdbcTemplate.update("DELETE FROM memberships WHERE id IN (?, ?)", ms1.getId(), ms2.getId());
            jdbcTemplate.update("DELETE FROM gym_packages WHERE id = ?", pkg.getId());
            jdbcTemplate.update("DELETE FROM members WHERE id IN (?, ?)", m1.getId(), m2.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", u1.getId(), u2.getId());
        }
    }

    private int executeBooking(String token, Long scheduleId, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        start.await(5, TimeUnit.SECONDS);
        return mockMvc.perform(post("/bookings")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateBookingRequest(null, scheduleId, "Race"))))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private User createUser(String email, String phone) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode("Test@1234"));
        u.setFullName("Conc User");
        u.setPhone(phone);
        u.setRole(Role.MEMBER);
        u.setStatus(UserStatus.ACTIVE);
        return userRepository.save(u);
    }

    private Member createMember(User user, String code, String token) {
        Member m = new Member();
        m.setUser(user);
        m.setMemberCode(code);
        m.setJoinDate(LocalDate.now());
        m.setStatus(MemberStatus.ACTIVE);
        m.setCheckinToken(token);
        return memberRepository.save(m);
    }

    private Membership createActiveMembership(Member m, GymPackage pkg) {
        Membership ms = new Membership();
        ms.setMember(m);
        ms.setGymPackage(pkg);
        ms.setPackageName(pkg.getName());
        ms.setDurationMonths(1);
        ms.setDurationDays(30);
        ms.setPriceAtPurchase(pkg.getPrice());
        ms.setStartDate(LocalDate.now());
        ms.setEndDate(LocalDate.now().plusDays(29));
        ms.setStatus(MembershipStatus.ACTIVE);
        return membershipRepository.save(ms);
    }
}
