package com.gymmanagement.integration.training;

import com.gymmanagement.dto.request.training.CreateBookingRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.payment.Payment;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.RoomType;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.membership.PackageRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.RoomRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtTokenProvider;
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
    private TrainerRepository trainerRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PaymentRepository payments;

    @Test
    void twoUsersBookingLastSpotConcurrentlyOnlyOneSucceeds() throws Exception {
        raceBookings(false);
    }

    @Test
    void oneMemberCannotSpendLastCreditOnTwoDifferentSlotsConcurrently() throws Exception {
        raceBookings(true);
    }

    private void raceBookings(boolean competingForCredit) throws Exception {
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
        Trainer coach = null;
        if (competingForCredit) {
            ms1.setPtSessionsIncluded(1);
            ms1.setStartDate(LocalDate.now().minusDays(1));
            membershipRepository.save(ms1);
            saveVerifiedReceipt(ms1, m1, pkg);
            User trainer = createUser("conc.pt@apex.gym", "0900000903");
            trainer.setRole(Role.TRAINER);
            userRepository.save(trainer);
            coach = new Trainer();
            coach.setUserId(trainer.getId());
            coach.setCode("PT-CONC");
            coach.setFullName("Concurrency Coach");
            coach.setSessionRate(150000L);
            coach = trainerRepository.save(coach);
        }

        Room room = new Room();
        room.setCode("R-CONC");
        room.setName("Phòng Concurrency");
        room.setRoomType(RoomType.PT_VIP);
        room.setCapacity(1);
        room.setStatus(RoomStatus.ACTIVE);
        room = roomRepository.save(room);

        Long scheduleId = createSlot(room, coach, 3);
        Long secondId = competingForCredit ? createSlot(room, coach, 4) : scheduleId;
        String token1 = jwtTokenProvider.generateAccessToken(new CustomUserDetails(u1));
        String token2 = competingForCredit ? token1 : jwtTokenProvider.generateAccessToken(new CustomUserDetails(u2));

        try {
            ExecutorService pool = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);

            Callable<Integer> task1 = () -> executeBooking(token1, scheduleId, ready, start);
            Callable<Integer> task2 = () -> executeBooking(token2, secondId, ready, start);

            Future<Integer> f1 = pool.submit(task1);
            Future<Integer> f2 = pool.submit(task2);

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            statuses.add(f1.get(15, TimeUnit.SECONDS));
            statuses.add(f2.get(15, TimeUnit.SECONDS));
            pool.shutdown();

            assertThat(statuses).containsExactlyInAnyOrder(201, competingForCredit ? 400 : 409);
            if (competingForCredit) {
                assertThat(membershipRepository.findById(ms1.getId()).orElseThrow().getPtSessionsUsed()).isOne();
                raceSessionConfirmation(ms1, u2, token1);
                assertThat(membershipRepository.findById(ms1.getId()).orElseThrow().getPtSessionsUsed()).isOne();
            } else {
                assertThat(scheduleRepository.findById(scheduleId).orElseThrow().getBookedCount()).isOne();
            }
        } finally {
            jdbcTemplate.update("UPDATE bookings SET workout_visit_id=NULL WHERE pt_membership_id=?", ms1.getId());
            jdbcTemplate.update("DELETE FROM check_ins WHERE membership_id = ? AND member_id = ?", ms1.getId(), m1.getId());
            jdbcTemplate.update("DELETE FROM bookings WHERE schedule_id IN (?, ?)", scheduleId, secondId);
            jdbcTemplate.update("DELETE FROM schedules WHERE id IN (?, ?)", scheduleId, secondId);
            if (coach != null) {
                jdbcTemplate.update("DELETE FROM trainers WHERE id = ?", coach.getId());
                jdbcTemplate.update("DELETE FROM gym_notices WHERE user_id = ?", coach.getUserId());
                jdbcTemplate.update("DELETE FROM users WHERE id = ?", coach.getUserId());
            }
            jdbcTemplate.update("DELETE FROM rooms WHERE id = ?", room.getId());
            jdbcTemplate.update("""
                    DELETE FROM payment_webhook_logs WHERE payment_id IN
                    (SELECT id FROM payments WHERE membership_id=? AND payment_code='GYMPTCONCRACE')
                    """, ms1.getId());
            jdbcTemplate.update("DELETE FROM payments WHERE membership_id = ? AND payment_code = 'GYMPTCONCRACE'", ms1.getId());
            jdbcTemplate.update("DELETE FROM memberships WHERE id IN (?, ?)", ms1.getId(), ms2.getId());
            jdbcTemplate.update("DELETE FROM gym_packages WHERE id = ?", pkg.getId());
            jdbcTemplate.update("DELETE FROM members WHERE id IN (?, ?)", m1.getId(), m2.getId());
            jdbcTemplate.update("DELETE FROM gym_notices WHERE user_id IN (?, ?)", u1.getId(), u2.getId());
            jdbcTemplate.update("DELETE FROM gym_audit WHERE actor_id IN (?, ?)", u1.getId(), u2.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", u1.getId(), u2.getId());
        }
    }

    private void saveVerifiedReceipt(Membership pass, Member member, GymPackage pkg) {
        Payment payment = new Payment();
        payment.setMembership(pass);
        payment.setMember(member);
        payment.setGymPackage(pkg);
        payment.setPaymentCode("GYMPTCONCRACE");
        payment.setMethod(PaymentMethod.MB_BANK);
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setAmount(pkg.getPrice().longValueExact());
        payment.setReceivedAmount(payment.getAmount());
        payment.setPaidAt(LocalDateTime.now().minusDays(1));
        payment.setProvider("SEPAY");
        payment.setProviderTransactionId("PT-RACE-" + pass.getId());
        payments.save(payment);
        jdbcTemplate.update("""
                INSERT INTO payment_webhook_logs(payment_id,provider,provider_transaction_id,payload,authenticated,result,received_at)
                VALUES (?, 'SEPAY', ?, '{}', 1, 'PROCESSED', SYSDATETIME())
                """, payment.getId(), payment.getProviderTransactionId());
    }

    private void raceSessionConfirmation(Membership pass, User admin,
            String memberToken) throws Exception {
        admin.setRole(Role.ADMIN);
        userRepository.save(admin);
        String adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
        Long bookingId = jdbcTemplate.queryForObject("SELECT id FROM bookings WHERE pt_membership_id=?",
                Long.class, pass.getId());
        jdbcTemplate.update("""
                UPDATE schedules SET start_time=DATEADD(hour,-2,SYSDATETIME()), end_time=DATEADD(hour,-1,SYSDATETIME())
                WHERE id=(SELECT schedule_id FROM bookings WHERE id=?)
                """, bookingId);
        jdbcTemplate.update("UPDATE bookings SET pt_report='COMPLETED', pt_reported_at=SYSDATETIME() WHERE id=?", bookingId);
        var start = new CyclicBarrier(2);
        String path = "/pt/bookings/" + bookingId;
        assertThat(mockMvc.perform(post(path + "/confirm").header("Authorization", "Bearer " + memberToken))
                .andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(mockMvc.perform(post(path + "/confirm").header("Authorization", "Bearer " + adminToken))
                .andReturn().getResponse().getStatus()).isEqualTo(409);
        jdbcTemplate.update("""
                INSERT INTO check_ins(member_id, membership_id, booking_id, check_in_time, check_out_time, method, status,
                    workout_confirmed_at, workout_confirmed_by)
                SELECT b.member_id, b.pt_membership_id, b.id, s.start_time, s.end_time, 'QR', 'CHECKED_OUT', s.end_time, ?
                FROM bookings b JOIN schedules s ON s.id = b.schedule_id WHERE b.id = ?
                """, admin.getId(), bookingId);
        jdbcTemplate.update("UPDATE bookings SET workout_visit_id=(SELECT id FROM check_ins WHERE booking_id=?) WHERE id=?",
                bookingId, bookingId);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var confirm = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post(path + "/confirm").header("Authorization", "Bearer " + adminToken))
                        .andReturn().getResponse().getStatus();
            });
            var verify = pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return mockMvc.perform(post(path + "/verify").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\",\"reason\":\"Attendance verified\"}"))
                        .andReturn().getResponse().getStatus();
            });
            assertThat(List.of(confirm.get(15, TimeUnit.SECONDS), verify.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        assertThat(jdbcTemplate.queryForObject("""
                SELECT SUM(pt_session_rate) FROM bookings WHERE pt_membership_id=? AND status='COMPLETED'
                AND pt_confirmed_at IS NOT NULL AND pt_confirmed_by IS NOT NULL AND pt_commission IS NULL
                AND payout_id IS NULL
                """, Long.class, pass.getId())).isEqualTo(150000L);
    }

    private Long createSlot(Room room, Trainer coach, int days) {
        Schedule schedule = new Schedule();
        schedule.setTitle("Slot cuối");
        schedule.setRoom(room);
        schedule.setTrainer(coach);
        schedule.setPersonalTraining(coach != null);
        schedule.setStartTime(LocalDateTime.now().plusDays(days).withHour(10));
        schedule.setEndTime(schedule.getStartTime().plusHours(1));
        schedule.setCapacity(1);
        return scheduleRepository.save(schedule).getId();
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
