package com.gymmanagement.integration.training;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.training.CheckInScanRequest;
import com.gymmanagement.dto.request.training.CreateBookingRequest;
import com.gymmanagement.dto.request.training.ScheduleRequest;
import com.gymmanagement.dto.request.training.UpdateRoomRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.payment.Payment;
import com.gymmanagement.entity.payment.PaymentWebhookLog;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.CheckIn;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
import com.gymmanagement.enums.payment.WebhookResult;
import com.gymmanagement.enums.staff.TrainerStatus;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.CheckInMethod;
import com.gymmanagement.enums.training.CheckInStatus;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.RoomType;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.membership.PackageRepository;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.RoomRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtTokenProvider;
import com.gymmanagement.service.training.CheckInService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BookingIntegrationTest {
    @TestBean
    private Clock appClock;

    static Clock appClock() {
        var zone = DEFAULT_APP_ZONE;
        return Clock.fixed(LocalDate.now(zone).atTime(12, 0).atZone(zone).toInstant(), zone);
    }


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
    private Long scheduleId;
    @Autowired
    private TrainerRepository trainerRepository;
    @Autowired
    private CheckInService checkInService;
    @Autowired
    private jakarta.persistence.EntityManager entityManager;
    private Long membershipId;

    @BeforeEach
    void setUp() {
        User emp = saveUser("emp.bk.test@apex.gym", "0900000801", Role.EMPLOYEE);
        User u1 = saveUser("mem1.bk.test@apex.gym", "0900000802", Role.MEMBER);
        User u2 = saveUser("mem2.bk.test@apex.gym", "0900000803", Role.MEMBER);

        Member m1 = saveMember(u1, "APX-BK-01", "tok-bk-1");
        saveMember(u2, "APX-BK-02", "tok-bk-2");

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
        ms1.setStartDate(LocalDate.now(appClock).minusDays(1));
        ms1.setEndDate(LocalDate.now(appClock).plusDays(29));
        ms1.setStatus(MembershipStatus.ACTIVE);
        membershipId = membershipRepository.save(ms1).getId();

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
        schedule.setStartTime(LocalDate.now(appClock).plusDays(1).atTime(10, 0));
        schedule.setEndTime(schedule.getStartTime().plusHours(1));
        schedule.setCapacity(5);
        schedule.setBookedCount(0);
        schedule.setStatus(ScheduleStatus.SCHEDULED);
        scheduleId = scheduleRepository.save(schedule).getId();

        employeeToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(emp));
        member1Token = jwtTokenProvider.generateAccessToken(new CustomUserDetails(u1));
        member2Token = jwtTokenProvider.generateAccessToken(new CustomUserDetails(u2));
    }

    @Test
    void rosterUsesThePackageOfTheBookedPass() throws Exception {
        Long packageId = membershipRepository.findById(membershipId).orElseThrow().getGymPackage().getId();
        book(scheduleId);
        mockMvc.perform(get("/memberships").param("packageId", packageId.toString()).param("status", "ACTIVE")
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(membershipId))
                .andExpect(jsonPath("$.data.totalElements").value(1));
        mockMvc.perform(get("/memberships").param("packageId", "-1")
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mockMvc.perform(get("/bookings").param("scheduleId", scheduleId.toString())
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].packageId").value(packageId))
                .andExpect(jsonPath("$.data.content[0].memberCode").value("APX-BK-01"));
    }

    @Test
    void moveClassChecksBookedMembersAndAcceptsAdjacentClassOnLastValidDay() throws Exception {
        Schedule original = scheduleRepository.findById(scheduleId).orElseThrow();
        LocalDateTime lastDay = LocalDate.now(appClock).plusDays(29).atTime(9, 0);
        Room otherRoom = new Room();
        otherRoom.setCode("R-BK-02");
        otherRoom.setName("Phòng Booking Test 2");
        otherRoom.setRoomType(RoomType.YOGA);
        otherRoom.setCapacity(10);
        otherRoom.setStatus(RoomStatus.ACTIVE);
        Schedule other = new Schedule();
        other.setTitle("Yoga sáng");
        other.setRoom(roomRepository.save(otherRoom));
        other.setStartTime(lastDay);
        other.setEndTime(lastDay.plusHours(1));
        other.setCapacity(5);
        other.setBookedCount(0);
        other.setStatus(ScheduleStatus.SCHEDULED);
        book(scheduleId);
        book(scheduleRepository.save(other).getId());
        mockMvc.perform(get("/statistics/dashboard").header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.member.upcomingBookingsCount").value(2))
                .andExpect(jsonPath("$.data.member.upcomingBookings[0].scheduleId").value(scheduleId))
                .andExpect(jsonPath("$.data.member.upcomingBookings[1].scheduleId").value(other.getId()));

        LocalDateTime previousStart = original.getStartTime();
        moveClass(original, lastDay.plusDays(1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Có hội viên đã đặt lớp nhưng gói tập không còn hiệu lực vào ngày mới."));
        moveClass(original, lastDay.plusMinutes(30)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Có hội viên đã đặt lớp khác trùng với khung giờ mới."));
        assertThat(original.getStartTime()).isEqualTo(previousStart);
        moveClass(original, lastDay.plusHours(1)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bookedCount").value(1));
    }

    @Test
    void movingClassCannotUseAnotherContractOutsideTheBookedPassDates() throws Exception {
        var slot = scheduleRepository.findById(scheduleId).orElseThrow();
        var pass = membershipRepository.findById(membershipId).orElseThrow();
        var next = anotherGymPass(pass, pass.getEndDate().plusDays(1));
        book(scheduleId);
        var original = slot.getStartTime();
        moveClass(slot, next.getStartDate().atTime(9, 0)).andExpect(status().isConflict());
        entityManager.flush();
        entityManager.clear();
        assertThat(scheduleRepository.findById(scheduleId).orElseThrow().getStartTime()).isEqualTo(original);
    }

    private Membership anotherGymPass(Membership source, LocalDate start) {
        Membership other = new Membership();
        other.setMember(source.getMember());
        other.setGymPackage(source.getGymPackage());
        other.setPackageName(source.getPackageName());
        other.setDurationMonths(1);
        other.setDurationDays(30);
        other.setPriceAtPurchase(source.getPriceAtPurchase());
        other.setStartDate(start);
        other.setEndDate(start.plusDays(29));
        other.setStatus(MembershipStatus.ACTIVE);
        return membershipRepository.saveAndFlush(other);
    }

    @ParameterizedTest(name = "Lớp có 5 chỗ, sửa sức chứa phòng thành {0}")
    @ValueSource(ints = {2, 4, 5, 6})
    void roomCapacityRespectsScheduledClassEvenWithNoBookings(int capacity) throws Exception {
        Room room = scheduleRepository.findById(scheduleId).orElseThrow().getRoom();

        ResultActions response = resizeRoom(room, capacity);

        if (capacity < 5) {
            response.andExpect(status().isConflict());
            assertThat(room.getCapacity()).isEqualTo(10);
        } else {
            response.andExpect(status().isOk()).andExpect(jsonPath("$.data.capacity").value(capacity));
            assertThat(room.getCapacity()).isEqualTo(capacity);
        }
    }

    private ResultActions resizeRoom(Room room, int capacity) throws Exception {
        var request = new UpdateRoomRequest(room.getName(), RoomType.YOGA, null, capacity, 0, null);
        return mockMvc.perform(put("/rooms/{id}", room.getId()).header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)));
    }

    @Test
    void enforceTierEvenWhenCallingBookingApiDirectly() throws Exception {
        var pass = membershipRepository.findById(membershipId).orElseThrow();
        var group = scheduleRepository.findById(scheduleId).orElseThrow();
        Trainer trainer = new Trainer();
        trainer.setCode("PT-LEVEL");
        trainer.setFullName("Advanced trainer");
        trainer.setTrainerLevel(com.gymmanagement.enums.staff.TrainerLevel.ADVANCED);
        trainer.setSessionRate(150000L);
        preparePersonalTraining(trainer);
        var pt = privateSlot(group, trainer, 1);
        pass.setAccessCategory(com.gymmanagement.enums.membership.PackageCategory.SELF);
        tryBooking(scheduleId).andExpect(status().isBadRequest());
        tryBooking(pt).andExpect(status().isBadRequest());
        pass.setAccessCategory(com.gymmanagement.enums.membership.PackageCategory.BASIC);
        pass.setPtSessionsIncluded(2);
        tryBooking(scheduleId).andExpect(status().isBadRequest());
        pass.setAccessCategory(com.gymmanagement.enums.membership.PackageCategory.SILVER);
        tryBooking(pt).andExpect(status().isBadRequest());
        pass.setAccessCategory(com.gymmanagement.enums.membership.PackageCategory.GOLD);
        tryBooking(pt).andExpect(status().isCreated());
    }

    @Test
    void selectedPtContractMustBelongToTheMemberAndCannotSilentlyUseAnotherCredit() throws Exception {
        var gym = membershipRepository.findById(membershipId).orElseThrow();
        gym.setPtSessionsIncluded(1);
        var pack = new Membership();
        pack.setMember(gym.getMember());
        pack.setGymPackage(gym.getGymPackage());
        pack.setPackageName("PT riêng");
        pack.setDurationMonths(2);
        pack.setDurationDays(60);
        pack.setPriceAtPurchase(gym.getPriceAtPurchase());
        pack.setStartDate(gym.getStartDate());
        pack.setEndDate(gym.getEndDate().plusDays(30));
        pack.setStatus(MembershipStatus.ACTIVE);
        pack.setPtOnly(true);
        pack.setPtSessionsIncluded(1);
        Long packId = membershipRepository.saveAndFlush(pack).getId();
        confirmReceipt(pack);
        Trainer trainer = new Trainer();
        trainer.setCode("PT-SELECT");
        trainer.setFullName("Selected trainer");
        trainer.setSessionRate(150000L);
        preparePersonalTraining(trainer);
        var group = scheduleRepository.findById(scheduleId).orElseThrow();
        Long first = privateSlot(group, trainer, 1);
        Long second = privateSlot(group, trainer, 2);

        tryBooking(first, Long.MAX_VALUE).andExpect(status().isBadRequest());
        tryBooking(scheduleId, packId).andExpect(status().isBadRequest());
        tryBooking(first, packId).andExpect(status().isCreated());
        entityManager.flush();
        entityManager.clear();
        assertThat(membershipRepository.findById(packId).orElseThrow().getPtSessionsRemaining()).isZero();
        assertThat(membershipRepository.findById(membershipId).orElseThrow().getPtSessionsRemaining()).isOne();
        tryBooking(second, packId).andExpect(status().isBadRequest());
        tryBooking(second, membershipId).andExpect(status().isCreated());
    }

    @Test
    void privateSlotsRequireAvailableCreditsAndRestoreThemOnEitherCancellation() throws Exception {
        Trainer trainer = new Trainer();
        trainer.setCode("PT-BK-01");
        trainer.setFullName("Private Trainer");
        trainer.setStatus(TrainerStatus.ACTIVE);
        trainer.setSessionRate(150000L);
        preparePersonalTraining(trainer);
        Schedule group = scheduleRepository.findById(scheduleId).orElseThrow();
        Long first = privateSlot(group, trainer, 1);
        Long second = privateSlot(group, trainer, 2);
        tryBooking(first).andExpect(status().isBadRequest());
        var pass = membershipRepository.findById(membershipId).orElseThrow();
        pass.setPtSessionsIncluded(1);
        pass.setPtOnly(true);
        checkBalance(1);
        tryBooking(scheduleId).andExpect(status().isBadRequest());
        var result = tryBooking(first).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.personalTraining").value(true)).andReturn();
        long id = objectMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asLong();
        assertThat(entityManager.find(Booking.class, id).getPtCommission()).isNull();
        checkBalance(0);
        tryBooking(second).andExpect(status().isBadRequest());
        var moved = new ScheduleRequest("Private session", null, null, null, group.getRoom().getId(),
                trainer.getId(), group.getStartTime().plusDays(31), group.getEndTime().plusDays(31), 1, true);
        mockMvc.perform(put("/schedules/{id}", first).header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(moved)))
                .andExpect(status().isConflict());
        mockMvc.perform(patch("/bookings/{id}/cancel", id).header("Authorization", "Bearer " + member1Token)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        checkBalance(1);
        book(second);
        checkBalance(0);
        mockMvc.perform(delete("/schedules/{id}", second).header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk());
        checkBalance(1);
        var rebooked = tryBooking(first).andExpect(status().isCreated()).andReturn().getResponse();
        long rebookedId = objectMapper.readTree(rebooked.getContentAsString()).path("data").path("id").asLong();
        mockMvc.perform(patch("/bookings/{id}/status", rebookedId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"NO_SHOW\"}"))
                .andExpect(status().isBadRequest());
        String admin = jwtTokenProvider.generateAccessToken(new CustomUserDetails(
                saveUser("pt.admin@apex.gym", "0900000804", Role.ADMIN)));
        var past = scheduleRepository.findById(first).orElseThrow();
        past.setStartTime(LocalDateTime.now(appClock).minusHours(2));
        past.setEndTime(LocalDateTime.now(appClock).minusHours(1));
        mockMvc.perform(post("/pt/bookings/{id}/verify", rebookedId).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"NO_SHOW\",\"reason\":\"Đã kiểm tra\"}"))
                .andExpect(status().isOk());
        checkBalance(0);
    }

    @Autowired
    private com.gymmanagement.service.training.ActivityService activity;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void waitlistNotifiesOnceAndDoesNotReserveTheNewSeat() throws Exception {
        Schedule slot = scheduleRepository.findById(scheduleId).orElseThrow();
        slot.setCapacity(1);
        slot.setBookedCount(1);
        scheduleRepository.flush();
        String body = objectMapper.writeValueAsString(new CreateBookingRequest(null, scheduleId, null));
        mockMvc.perform(post("/bookings/waitlist").header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mockMvc.perform(post("/bookings/waitlist").header("Authorization", "Bearer " + member2Token)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        for (int repeat = 0; repeat < 2; repeat++) {
            mockMvc.perform(post("/bookings/waitlist").header("Authorization", "Bearer " + member1Token)
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        }
        mockMvc.perform(get("/bookings/waitlist").header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(get("/bookings/waitlist").header("Authorization", "Bearer " + member2Token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        slot.setCapacity(2);
        moveClass(slot, slot.getStartTime()).andExpect(status().isOk());
        mockMvc.perform(get("/bookings/waitlist").header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        mockMvc.perform(get("/activity/inbox").header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].message").value(org.hamcrest.Matchers.containsString("tự đặt")));
        assertThat(slot.getBookedCount()).isOne();
        book(scheduleId);
        assertThat(slot.getBookedCount()).isEqualTo(2);
    }

    @Test
    void lessonReminderIsSentOnceInTheLastHour() throws Exception {
        book(scheduleId);
        var slot = scheduleRepository.findById(scheduleId).orElseThrow();
        var userId = membershipRepository.findById(membershipId).orElseThrow().getMember().getUser().getId();
        String count = "SELECT COUNT(*) FROM gym_notices WHERE user_id=? AND message LIKE N'Nhắc lịch%'";
        activity.remindBookings();
        assertThat(jdbc.queryForObject(count, Integer.class, userId)).isZero();
        slot.setStartTime(LocalDateTime.now(appClock).plusMinutes(59));
        slot.setEndTime(slot.getStartTime().plusHours(1));
        scheduleRepository.flush();
        activity.remindBookings();
        activity.remindBookings();
        assertThat(jdbc.queryForObject(count, Integer.class, userId)).isOne();
    }

    @Test
    void ptReportsAwaitStaffImmediatelyWithoutAskingMembersOrSettlingTheLesson() throws Exception {
        var admin = saveUser("pt.reminder@apex.gym", "0900000804", Role.ADMIN);
        String adminToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(admin));
        var trainer = new Trainer();
        trainer.setCode("PT-REMIND");
        trainer.setFullName("Trainer");
        trainer.setStatus(TrainerStatus.ACTIVE);
        trainer.setSessionRate(150000L);
        preparePersonalTraining(trainer);
        var pass = membershipRepository.findById(membershipId).orElseThrow();
        pass.setPtSessionsIncluded(1);
        pass.setPtOnly(true);
        pass.setStartDate(LocalDate.now(appClock).minusDays(3));
        var slot = privateSlot(scheduleRepository.findById(scheduleId).orElseThrow(), trainer, 1);
        book(slot);
        var lesson = reserved(slot);
        var now = LocalDateTime.now(appClock);
        lesson.getSchedule().setStartTime(now.minusDays(3));
        lesson.getSchedule().setEndTime(now.minusDays(3).plusHours(1));
        lesson.setPtReport(BookingStatus.COMPLETED);
        String count = "SELECT COUNT(*) FROM gym_notices WHERE user_id=? AND message LIKE ?";
        Long memberUserId = lesson.getMember().getUser().getId();
        String memberNotice = "Vui lòng xác nhận buổi PT " + lesson.getBookingCode() + "%";
        String adminNotice = "PT chưa được xác nhận sau 48 giờ · " + lesson.getBookingCode() + "%";
        for (int hours : new int[]{23, 24, 47, 48}) {
            lesson.setPtReportedAt(now.minusHours(hours));
            entityManager.flush();
            activity.remindBookings();
            activity.remindBookings();
            assertThat(jdbc.queryForObject(count, Integer.class, memberUserId, memberNotice)).isEqualTo(0);
            assertThat(jdbc.queryForObject(count, Integer.class, admin.getId(), adminNotice)).isEqualTo(0);
            mockMvc.perform(get("/bookings").param("awaitingAttendance", "true")
                            .param("scheduleId", slot.toString())
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1));
        }
        entityManager.refresh(lesson);
        assertThat(lesson.getStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(lesson.earnedSessionPay()).isNull();
    }

    @Test
    void lateCancellationUsesTheCreditButTrainerAbsenceRestoresIt() throws Exception {
        var trainer = new Trainer();
        trainer.setCode("PT-CREDIT");
        trainer.setFullName("Trainer");
        trainer.setStatus(TrainerStatus.ACTIVE);
        trainer.setSessionRate(150000L);
        preparePersonalTraining(trainer);
        var pass = membershipRepository.findById(membershipId).orElseThrow();
        pass.setPtSessionsIncluded(2);
        pass.setPtOnly(true);
        Schedule group = scheduleRepository.findById(scheduleId).orElseThrow();
        Long first = privateSlot(group, trainer, 1);
        Long second = privateSlot(group, trainer, 2);
        book(first);
        book(second);
        checkBalance(0);
        Booking late = reserved(first);
        late.getSchedule().setStartTime(LocalDateTime.now(appClock).plusHours(1));
        late.getSchedule().setEndTime(late.getSchedule().getStartTime().plusHours(1));
        entityManager.flush();
        mockMvc.perform(patch("/bookings/{id}/cancel", late.getId()).header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.latePtCancellation").value(true));
        checkBalance(0);

        Booking absent = reserved(second);
        absent.getSchedule().setStartTime(LocalDate.now(appClock).minusDays(1).atTime(10, 0));
        absent.getSchedule().setEndTime(absent.getSchedule().getStartTime().plusHours(1));
        entityManager.flush();
        String admin = jwtTokenProvider.generateAccessToken(new CustomUserDetails(
                saveUser("pt.absent@apex.gym", "0900000804", Role.ADMIN)));
        String route = "/pt/bookings/" + absent.getId() + "/trainer-absent";
        String reason = objectMapper.writeValueAsString(new CancelRequest("HLV nghỉ đột xuất"));
        mockMvc.perform(post(route).header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON).content(reason)).andExpect(status().isForbidden());
        mockMvc.perform(post(route).header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON).content(reason)).andExpect(status().isOk());
        checkBalance(1);
        assertThat(entityManager.find(Booking.class, absent.getId()).earnedSessionPay()).isNull();
    }

    private Booking reserved(Long slot) {
        return entityManager.createQuery("SELECT b FROM Booking b WHERE b.schedule.id=:slot AND b.status=:status", Booking.class)
                .setParameter("slot", slot).setParameter("status", BookingStatus.BOOKED).getSingleResult();
    }

    @Test
    void closesPastClassWithoutAssumingAttendance() throws Exception {
        book(scheduleId);
        var ended = scheduleRepository.findById(scheduleId).orElseThrow();
        ended.setStartTime(LocalDateTime.now(appClock).minusHours(2));
        ended.setEndTime(LocalDateTime.now(appClock).minusHours(1));
        entityManager.flush();
        entityManager.clear();
        activity.closeClasses();
        activity.closeClasses();
        assertThat(scheduleRepository.findById(scheduleId).orElseThrow().getStatus()).isEqualTo(ScheduleStatus.COMPLETED);
        mockMvc.perform(get("/statistics/dashboard").header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.member.upcomingBookingsCount").value(0))
                .andExpect(jsonPath("$.data.member.upcomingBookings").isEmpty())
                .andExpect(jsonPath("$.data.member.totalBookingsCount").value(1));
        mockMvc.perform(get("/bookings").param("awaitingAttendance", "true").param("scheduleId",String.valueOf(scheduleId))
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].status").value("BOOKED"));
    }

    @Test
    void freezeRequiresAdminAndAClearPeriodThenExtendsThePassExactlyOnce() throws Exception {
        var today = LocalDate.now(appClock);
        var pass = membershipRepository.findById(membershipId).orElseThrow();
        pass.setDurationDays(90);
        pass.setDurationMonths(3);
        var originalEnd = pass.getStartDate().plusDays(89);
        pass.setEndDate(originalEnd);
        var admin = jwtTokenProvider.generateAccessToken(new CustomUserDetails(
                saveUser("admin.freeze@apex.gym", "0900000804", Role.ADMIN)));
        String route = "/memberships/" + membershipId + "/freeze";
        for (String token : java.util.List.of(member1Token, employeeToken)) {
            mockMvc.perform(patch(route).param("days", "30").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        book(scheduleId);
        mockMvc.perform(patch(route).param("days", "30").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());
        assertThat(pass.getEndDate()).isEqualTo(originalEnd);
        mockMvc.perform(patch("/bookings/{id}/cancel", reserved(scheduleId).getId())
                .header("Authorization", "Bearer " + member1Token)).andExpect(status().isOk());
        mockMvc.perform(patch(route).param("days", "30").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.validForUse").value(false))
                .andExpect(jsonPath("$.data.frozenUntil").value(today.plusDays(29).toString()))
                .andExpect(jsonPath("$.data.endDate").value(originalEnd.plusDays(30).toString()));
        entityManager.flush();
        entityManager.clear();
        mockMvc.perform(patch(route).param("days", "1").header("Authorization", "Bearer " + admin))
                .andExpect(status().isConflict());
        var scan = new CheckInScanRequest("APX-BK-01", CheckInMethod.MANUAL, null, pass.getMember().getId());
        mockMvc.perform(post("/checkin/scan").header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(scan)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DENIED"))
                .andExpect(jsonPath("$.data.denialReason").value("Gói tập đang bảo lưu."));
        var slot = scheduleRepository.findById(scheduleId).orElseThrow();
        moveClass(slot, today.plusDays(29).atTime(10, 0)).andExpect(status().isOk());
        tryBooking(scheduleId, membershipId).andExpect(status().isBadRequest());
        moveClass(slot, today.plusDays(30).atTime(10, 0)).andExpect(status().isOk());
        book(scheduleId);
        assertThat(membershipRepository.findById(membershipId).orElseThrow().getEndDate())
                .isEqualTo(originalEnd.plusDays(30));
    }

    @Test
    void cancellingPassKeepsFutureClassLinkedToTheRemainingEligibleContract() throws Exception {
        tryBooking(scheduleId, membershipId).andExpect(status().isCreated());
        var current = membershipRepository.findById(membershipId).orElseThrow();
        var remaining = anotherGymPass(current, LocalDate.now(appClock).plusDays(1));
        cancelCurrentPass();
        assertThat(scheduleRepository.findById(scheduleId).orElseThrow().getBookedCount()).isOne();
        assertThat(reserved(scheduleId).getGroupMembership().getId()).isEqualTo(remaining.getId());
    }

    @Test
    void cancellingGymPassFreesFutureSeatAndNotifiesOwner() throws Exception {
        book(scheduleId);
        cancelCurrentPass();
        assertThat(scheduleRepository.findById(scheduleId).orElseThrow().getBookedCount()).isZero();
        mockMvc.perform(get("/activity/inbox").header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].unread").value(true));
    }

    private void cancelCurrentPass() throws Exception {
        String admin = jwtTokenProvider.generateAccessToken(new CustomUserDetails(
                saveUser("admin.cancel@apex.gym", "0900000804", Role.ADMIN)));
        mockMvc.perform(patch("/memberships/{id}/request-cancellation", membershipId)
                .header("Authorization", "Bearer " + member1Token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Đã chuyển nhà\"}")).andExpect(status().isOk());
        mockMvc.perform(patch("/memberships/{id}/cancel", membershipId)
                .header("Authorization", "Bearer " + admin).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isOk());
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void ptOnlyCheckInNeedsTodayReservation() throws Exception {
        var pass = membershipRepository.findById(membershipId).orElseThrow();
        pass.setPtSessionsIncluded(1);
        pass.setPtOnly(true);
        var trainer = new Trainer();
        trainer.setCode("PT-DAY");
        trainer.setFullName("Trainer");
        trainer.setStatus(TrainerStatus.ACTIVE);
        trainer.setSessionRate(150000L);
        preparePersonalTraining(trainer);
        var slot = privateSlot(scheduleRepository.findById(scheduleId).orElseThrow(), trainer, 1);
        book(slot);
        var scan = new CheckInScanRequest("APX-BK-01", CheckInMethod.MANUAL, null, pass.getMember().getId());
        for (String expected : java.util.List.of("DENIED","CHECKED_IN")) {
            if (expected.equals("CHECKED_IN")) {
                var today = scheduleRepository.findById(slot).orElseThrow();
                today.setStartTime(LocalDateTime.now(appClock).plusMinutes(30));
                today.setEndTime(today.getStartTime().plusHours(1));
                scheduleRepository.saveAndFlush(today);
            }
            mockMvc.perform(post("/checkin/scan").header("Authorization","Bearer " + employeeToken)
                    .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(scan)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value(expected));
        }
    }

    private void preparePersonalTraining(Trainer trainer) {
        trainer.setUserId(saveUser("coach.booking.test@apex.gym", "0900000805", Role.TRAINER).getId());
        trainerRepository.saveAndFlush(trainer);
        entityManager.refresh(trainer);
        confirmReceipt(entityManager.find(Membership.class, membershipId));
    }

    private void confirmReceipt(Membership pass) {
        Payment payment = new Payment();
        payment.setPaymentCode("GYMBOOKING" + pass.getId());
        payment.setMembership(pass);
        payment.setMember(pass.getMember());
        payment.setGymPackage(pass.getGymPackage());
        payment.setAmount(pass.getPriceAtPurchase().longValueExact());
        payment.setReceivedAmount(payment.getAmount());
        payment.setMethod(PaymentMethod.MB_BANK);
        payment.setProvider("SEPAY");
        payment.setProviderTransactionId("BK-TX-" + pass.getId());
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setPaidAt(LocalDateTime.now(appClock));
        entityManager.persist(payment);
        PaymentWebhookLog receipt = new PaymentWebhookLog();
        receipt.setPayment(payment);
        receipt.setAuthenticated(true);
        receipt.setProvider(payment.getProvider());
        receipt.setProviderTransactionId(payment.getProviderTransactionId());
        receipt.setResult(WebhookResult.PROCESSED);
        receipt.setPayload("{}");
        entityManager.persist(receipt);
    }

    private Long privateSlot(Schedule group, Trainer trainer, int offset) {
        Schedule pt = new Schedule();
        pt.setTitle("Private session");
        pt.setPersonalTraining(true);
        pt.setTrainer(trainer);
        pt.setRoom(group.getRoom());
        pt.setCapacity(1);
        pt.setStartTime(group.getStartTime().plusDays(offset));
        pt.setEndTime(group.getEndTime().plusDays(offset));
        return scheduleRepository.save(pt).getId();
    }

    private void checkBalance(int expected) throws Exception {
        entityManager.flush();
        entityManager.clear();
        mockMvc.perform(get("/memberships/my").header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].ptSessionsRemaining").value(expected));
    }

    private ResultActions tryBooking(Long id) throws Exception {
        return tryBooking(id, null);
    }

    private ResultActions tryBooking(Long id, Long passId) throws Exception {
        return mockMvc.perform(post("/bookings").header("Authorization", "Bearer " + member1Token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new CreateBookingRequest(null, id, null, passId))));
    }

    private void book(Long id) throws Exception {
        tryBooking(id).andExpect(status().isCreated());
    }

    private ResultActions moveClass(Schedule schedule, LocalDateTime start) throws Exception {
        var request = new ScheduleRequest(schedule.getTitle(), null, null, null, schedule.getRoom().getId(),
                null, start, start.plusHours(1), schedule.getCapacity());
        return mockMvc.perform(put("/schedules/{id}", schedule.getId()).header("Authorization", "Bearer " + employeeToken)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)));
    }

    private CheckIn visit(Member member, Booking booking, LocalDateTime in, LocalDateTime out, CheckInStatus status) {
        CheckIn visit = new CheckIn();
        visit.setMember(member);
        visit.setBooking(booking);
        visit.setMethod(CheckInMethod.MANUAL);
        visit.setStatus(status);
        visit.setCheckInTime(in);
        visit.setCheckOutTime(out);
        entityManager.persist(visit);
        return visit;
    }

    @Test
    void missedExitDoesNotCompleteAConfirmedClassUntilStaffRecordsTheActualTime() throws Exception {
        book(scheduleId);
        var booking = reserved(scheduleId);
        var start = LocalDate.now(appClock).minusDays(1).atTime(20, 0);
        booking.getSchedule().setStartTime(start);
        booking.getSchedule().setEndTime(start.plusHours(1));
        var visit = visit(booking.getMember(), booking, start, null, CheckInStatus.CHECKED_IN);
        visit.setWorkoutConfirmedAt(start.plusHours(1));
        visit.setWorkoutConfirmedBy(userRepository.findByEmailIgnoreCase("emp.bk.test@apex.gym").orElseThrow().getId());
        booking.setWorkoutVisitId(visit.getId());
        checkInService.closeMissedCheckouts();
        var id = booking.getId();
        var checkout = "/checkin/" + visit.getId() + "/checkout";
        var staff = "Bearer " + employeeToken;
        mockMvc.perform(get("/bookings/{id}", id).header("Authorization", staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.hasCheckOut").value(false))
                .andExpect(jsonPath("$.data.status").value("BOOKED"));
        mockMvc.perform(patch(checkout).header("Authorization", staff)).andExpect(status().isBadRequest());
        mockMvc.perform(patch(checkout).header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"missedExitTime\":\"20:30\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(patch(checkout).header("Authorization", staff)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"missedExitTime\":\"21:15\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));
        assertThat(entityManager.find(CheckIn.class, visit.getId()).getCheckOutTime()).isEqualTo(start.plusMinutes(75));
        assertThat(entityManager.find(Booking.class, id).getStatus()).isEqualTo(BookingStatus.COMPLETED);
    }

    @Test
    void onlyASuccessfulVisitDuringTheBookedClassAllowsCompletion() throws Exception {
        var response = tryBooking(scheduleId).andExpect(status().isCreated()).andReturn();
        long id = objectMapper.readTree(response.getResponse().getContentAsString()).path("data").path("id").asLong();
        var booking = entityManager.find(Booking.class, id);
        var member = booking.getMember();
        var start = LocalDate.now(appClock).minusDays(1).atTime(9, 0);
        var end = start.plusHours(1);
        booking.getSchedule().setStartTime(start);
        booking.getSchedule().setEndTime(end);
        visit(member, booking, start, null, CheckInStatus.DENIED);
        visit(member, null, start.minusDays(1), null, CheckInStatus.CHECKED_IN);
        visit(member, null, start.minusMinutes(15), start, CheckInStatus.CHECKED_OUT);
        visit(member, null, end, null, CheckInStatus.CHECKED_IN);
        visit(memberRepository.findByMemberCodeWithUser("APX-BK-02").orElseThrow(),
                null, start, end, CheckInStatus.CHECKED_OUT);
        entityManager.flush();
        mockMvc.perform(get("/bookings/{id}", id).header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.hasCheckIn").value(false));
        mockMvc.perform(patch("/bookings/{id}/status", id).header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isConflict());
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.BOOKED);
        mockMvc.perform(patch("/bookings/{id}/status", id).header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"NO_SHOW\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("NO_SHOW"));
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
        LocalDateTime beforeBooking = LocalDateTime.now(appClock).minusSeconds(1);
        MvcResult createRes = mockMvc.perform(post("/bookings")
                        .header("Authorization", "Bearer " + member1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateBookingRequest(null, scheduleId, "Đặt chỗ"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("BOOKED"))
                .andExpect(jsonPath("$.data.hasCheckIn").value(false))
                .andExpect(jsonPath("$.data.membershipId").value(membershipId))
                .andExpect(jsonPath("$.data.packageName").value("Booking Pkg"))
                .andReturn();

        long bookingId = objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();
        LocalDateTime createdAt = LocalDateTime.parse(objectMapper.readTree(createRes.getResponse().getContentAsString())
                .path("data").path("createdAt").asText());
        assertThat(createdAt).isBetween(beforeBooking, LocalDateTime.now(appClock).plusSeconds(1));
        entityManager.flush();
        entityManager.clear();
        assertThat(entityManager.find(Booking.class, bookingId).getPtMembership()).isNull();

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
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].membershipId").value(membershipId))
                .andExpect(jsonPath("$.data.content[0].packageName").value("Booking Pkg"));

        // Member2 cannot view Member1's booking
        mockMvc.perform(get("/bookings/{id}", bookingId)
                        .header("Authorization", "Bearer " + member2Token))
                .andExpect(status().isForbidden());

        // Member1 cancels -> bookedCount returns to 0
        mockMvc.perform(patch("/bookings/{id}/cancel", bookingId)
                        .header("Authorization", "Bearer " + member1Token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CancelRequest("Đổi lịch"))))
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

        var ended = scheduleRepository.findById(scheduleId).orElseThrow();
        ended.setStartTime(LocalDateTime.now(appClock).minusHours(2));
        ended.setEndTime(LocalDateTime.now(appClock).minusHours(1));
        scheduleRepository.saveAndFlush(ended);
        mockMvc.perform(get("/bookings").param("awaitingAttendance", "true")
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[?(@.id == " + rebookId + ")]").isNotEmpty());

        // Attendance needs a staff confirmation and a separate checkout.
        var member = entityManager.find(Booking.class, rebookId).getMember();
        visit(member, entityManager.find(Booking.class, bookingId), ended.getStartTime(), ended.getEndTime(),
                CheckInStatus.CHECKED_OUT);
        entityManager.flush();
        mockMvc.perform(patch("/bookings/{id}/status", rebookId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isConflict());
        var openVisit = visit(member, null, ended.getStartTime(), null, CheckInStatus.CHECKED_IN);
        entityManager.flush();
        mockMvc.perform(get("/bookings/{id}", rebookId).header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.hasCheckIn").value(true))
                .andExpect(jsonPath("$.data.hasCheckOut").value(false));
        mockMvc.perform(patch("/bookings/{id}/status", rebookId)
                        .header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isConflict());
        String finish = "/checkin/" + openVisit.getId() + "/finish";
        String booked = "[" + rebookId + "]";
        mockMvc.perform(get("/checkin/{id}/sessions", openVisit.getId())
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(rebookId));
        mockMvc.perform(patch(finish).header("Authorization", "Bearer " + member1Token)
                        .contentType(MediaType.APPLICATION_JSON).content(booked))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch(finish).header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content("[" + bookingId + "]"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch(finish).header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(booked))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.workoutConfirmedAt").isNotEmpty());
        mockMvc.perform(patch(finish).header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON).content(booked))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/bookings/{id}", rebookId).header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("BOOKED"))
                .andExpect(jsonPath("$.data.workoutConfirmed").value(true))
                .andExpect(jsonPath("$.data.hasCheckOut").value(false));
        mockMvc.perform(patch("/checkin/{id}/checkout", openVisit.getId())
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("CHECKED_OUT"));
        mockMvc.perform(get("/bookings/{id}", rebookId).header("Authorization", "Bearer " + member1Token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.hasCheckIn").value(true))
                .andExpect(jsonPath("$.data.hasCheckOut").value(true));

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
        m.setJoinDate(LocalDate.now(appClock));
        m.setStatus(MemberStatus.ACTIVE);
        m.setCheckinToken(token);
        return memberRepository.save(m);
    }
}
