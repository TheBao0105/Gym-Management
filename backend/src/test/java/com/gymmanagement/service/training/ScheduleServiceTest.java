package com.gymmanagement.service.training;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.training.ScheduleRequest;
import com.gymmanagement.dto.response.training.ScheduleResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.staff.TrainerStatus;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.ScheduleIntensity;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.repository.training.RoomRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.service.staff.TrainerHoursService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduleServiceTest {

    @Mock
    private ScheduleRepository scheduleRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private RoomRepository roomRepository;
    @Mock
    private TrainerRepository trainerRepository;
    @Mock
    private UserRepository userRepository;

    @Mock private ActivityService activity;
    @Mock private TrainerHoursService hours;
    @Spy private Clock clock = Clock.system(DEFAULT_APP_ZONE);
    @InjectMocks
    private ScheduleService scheduleService;

    private User adminUser;
    private Room room;
    private Trainer trainer;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setEmail("admin@apex.gym");
        adminUser.setPasswordHash("h");
        adminUser.setFullName("Admin");
        adminUser.setRole(Role.ADMIN);
        adminUser.setStatus(UserStatus.ACTIVE);

        room = new Room();
        room.setId(10L);
        room.setCode("R-YOGA");
        room.setName("Studio Yoga");
        room.setCapacity(25);
        room.setStatus(RoomStatus.ACTIVE);

        trainer = new Trainer();
        trainer.setId(20L);
        trainer.setCode("PT-01");
        trainer.setFullName("Master Hương");
        trainer.setStatus(TrainerStatus.ACTIVE);

        CustomUserDetails details = new CustomUserDetails(adminUser);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void onlySameDayLessonsFromSixToTwentyTwoAreAllowed() {
        var start = LocalDateTime.now().plusDays(1).withHour(6).withMinute(0).withSecond(0).withNano(0);
        var end = start.withHour(22);
        assertThat(Schedule.withinHours(start, start.plusHours(1))).isTrue();
        assertThat(Schedule.withinHours(end.minusHours(1), end)).isTrue();
        assertThat(Schedule.withinHours(start.minusSeconds(1), start.plusHours(1))).isFalse();
        assertThat(Schedule.withinHours(end.minusHours(1), end.plusSeconds(1))).isFalse();
        assertThat(Schedule.withinHours(end.minusHours(1), start.plusDays(1))).isFalse();
    }

    @Test
    void createScheduleSuccess() {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(18).withMinute(0);
        LocalDateTime end = start.plusHours(1);

        when(roomRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(room));
        when(trainerRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(trainer));
        when(scheduleRepository.existsOverlappingRoomSchedule(10L, start, end, null)).thenReturn(false);
        when(scheduleRepository.existsOverlappingTrainerSchedule(20L, start, end, null)).thenReturn(false);
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminUser));
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> {
            Schedule s = inv.getArgument(0);
            s.setId(100L);
            return s;
        });

        ScheduleResponse res = scheduleService.createSchedule(new ScheduleRequest(
                "Yoga Buổi Tối", "YOGA", ScheduleIntensity.MEDIUM, "Thư giãn",
                10L, 20L, start, end, 20
        ));

        assertThat(res.id()).isEqualTo(100L);
        assertThat(res.availableSpots()).isEqualTo(20);
    }

    @Test
    void createScheduleRejectsPastTime() {
        LocalDateTime start = LocalDateTime.now().minusHours(2);
        LocalDateTime end = LocalDateTime.now().minusHours(1);

        assertThatThrownBy(() -> scheduleService.createSchedule(new ScheduleRequest(
                "Past", "YOGA", null, null, 10L, 20L, start, end, 10
        ))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void createScheduleRejectsCapacityExceedingRoomCapacity() {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(10);
        LocalDateTime end = start.plusHours(1);
        when(roomRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(room));

        assertThatThrownBy(() -> scheduleService.createSchedule(new ScheduleRequest(
                "Too Big", "YOGA", null, null, 10L, 20L, start, end, 30
        ))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void createScheduleRejectsOverlappingRoom() {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(10);
        LocalDateTime end = start.plusHours(1);
        when(roomRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(room));
        when(trainerRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(trainer));
        when(scheduleRepository.existsOverlappingRoomSchedule(10L, start, end, null)).thenReturn(true);

        assertThatThrownBy(() -> scheduleService.createSchedule(new ScheduleRequest(
                "Overlap Room", "YOGA", null, null, 10L, 20L, start, end, 15
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void createScheduleRejectsOverlappingTrainer() {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(10);
        LocalDateTime end = start.plusHours(1);
        when(roomRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(room));
        when(trainerRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(trainer));
        when(scheduleRepository.existsOverlappingRoomSchedule(10L, start, end, null)).thenReturn(false);
        when(scheduleRepository.existsOverlappingTrainerSchedule(20L, start, end, null)).thenReturn(true);

        assertThatThrownBy(() -> scheduleService.createSchedule(new ScheduleRequest(
                "Overlap Trainer", "YOGA", null, null, 10L, 20L, start, end, 15
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void updateScheduleRejectsCapacityBelowBookedCount() {
        LocalDateTime start = LocalDateTime.now().plusDays(1).withHour(10);
        LocalDateTime end = start.plusHours(1);
        Schedule existing = new Schedule();
        existing.setId(5L);
        existing.setStartTime(LocalDateTime.now().plusDays(1));
        existing.setRoom(room);
        existing.setTrainer(trainer);
        existing.setBookedCount(10);
        existing.setStatus(ScheduleStatus.SCHEDULED);

        when(scheduleRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(existing));
        when(roomRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(room));

        assertThatThrownBy(() -> scheduleService.updateSchedule(5L, new ScheduleRequest(
                "Shrink", "YOGA", null, null, 10L, 20L, start, end, 5
        ))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void workingHoursConstrainConfiguredDayAndLeaveOverridesShift() {
        var start = LocalDateTime.now().plusDays(1).withHour(9);
        var shift = new TrainerHoursService.Window(1L, start.getDayOfWeek().getValue(), start, start.plusHours(4));
        var leave = new TrainerHoursService.Window(2L, null, start.plusHours(2), start.plusHours(3));
        var windows = List.of(shift, leave);
        assertThat(TrainerHoursService.unavailable(windows,start,start.plusHours(2))).isFalse();
        assertThat(TrainerHoursService.unavailable(windows,start,start.plusHours(3))).isTrue();
        assertThat(TrainerHoursService.unavailable(windows,start.minusHours(1),start)).isTrue();
    }

    @Test
    void cancelScheduleSuccess() {
        Schedule existing = new Schedule();
        existing.setId(5L);
        existing.setStartTime(LocalDateTime.now().plusDays(1));
        existing.setRoom(room);
        existing.setTrainer(trainer);
        existing.setCapacity(20);
        existing.setBookedCount(0);
        existing.setStatus(ScheduleStatus.SCHEDULED);

        when(scheduleRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(existing));
        when(bookingRepository.findByScheduleIdAndStatus(5L, BookingStatus.BOOKED)).thenReturn(List.of());
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(inv -> inv.getArgument(0));

        ScheduleResponse res = scheduleService.cancelSchedule(5L, new CancelRequest("HLV bận"));
        assertThat(res.status()).isEqualTo(ScheduleStatus.CANCELLED);
        assertThat(res.cancelReason()).isEqualTo("HLV bận");
        verify(bookingRepository).findByScheduleIdAndStatus(5L, BookingStatus.BOOKED);
    }
}
