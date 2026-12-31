package com.gymmanagement.service.training;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.training.CreateBookingRequest;
import com.gymmanagement.dto.request.training.UpdateBookingStatusRequest;
import com.gymmanagement.dto.response.training.BookingResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.staff.TrainerLevel;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.CheckInStatus;
import com.gymmanagement.enums.training.RoomType;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
import com.gymmanagement.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Spy;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private MembershipRepository membershipRepository;
    @Mock
    private ScheduleRepository scheduleRepository;
    @Mock
    private UserRepository userRepository;

    @Mock private ActivityService activity;
    @Mock private CheckInService checkIns;
    @Mock private PaymentRepository payments;
    @Spy private Clock clock = Clock.system(DEFAULT_APP_ZONE);
    @InjectMocks
    private BookingService bookingService;

    private User memberUser;
    private User employeeUser;
    private Member member;
    private Membership activeMembership;
    private Schedule futureSchedule;

    @BeforeEach
    void setUp() {
        memberUser = new User();
        memberUser.setId(3L);
        memberUser.setEmail("member@apex.gym");
        memberUser.setPasswordHash("h");
        memberUser.setFullName("Nguyễn Minh Tâm");
        memberUser.setRole(Role.MEMBER);
        memberUser.setStatus(UserStatus.ACTIVE);

        employeeUser = new User();
        employeeUser.setId(2L);
        employeeUser.setEmail("emp@apex.gym");
        employeeUser.setPasswordHash("h");
        employeeUser.setFullName("Employee");
        employeeUser.setRole(Role.EMPLOYEE);
        employeeUser.setStatus(UserStatus.ACTIVE);

        member = new Member();
        member.setId(10L);
        member.setUser(memberUser);
        member.setMemberCode("APX-8821");
        member.setStatus(MemberStatus.ACTIVE);

        activeMembership = new Membership();
        activeMembership.setId(50L);
        activeMembership.setPackageName("Yoga Standard");
        activeMembership.setMember(member);
        activeMembership.setStatus(MembershipStatus.ACTIVE);
        activeMembership.setStartDate(LocalDate.now(clock).minusDays(5));
        activeMembership.setEndDate(LocalDate.now(clock).plusDays(25));

        Room room = new Room();
        room.setId(1L);
        room.setName("Studio Yoga");

        futureSchedule = new Schedule();
        futureSchedule.setId(20L);
        futureSchedule.setTitle("Yoga Flow");
        futureSchedule.setRoom(room);
        futureSchedule.setStartTime(LocalDate.now(clock).plusDays(1).atTime(10, 0));
        futureSchedule.setEndTime(futureSchedule.getStartTime().plusHours(1));
        futureSchedule.setCapacity(10);
        futureSchedule.setBookedCount(2);
        futureSchedule.setStatus(ScheduleStatus.SCHEDULED);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest(name = "Đặt được một chỗ khi lớp đang có {0}/10 người")
    @ValueSource(ints = {0, 2, 8, 9})
    void createBookingSuccessIncrementsBookedCount(int booked) {
        futureSchedule.setBookedCount(booked);
        setPrincipal(memberUser);
        mockBookingMember();
        when(membershipRepository.findUnexpiredActiveByMemberId(eq(10L), any(LocalDate.class)))
                .thenReturn(List.of(activeMembership));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        when(bookingRepository.existsActiveBookingForMemberAndSchedule(10L, 20L)).thenReturn(false);
        when(bookingRepository.existsOverlappingTimeBookingForMember(eq(10L), any(), any())).thenReturn(false);
        when(bookingRepository.existsByBookingCode(anyString())).thenReturn(false);
        when(userRepository.findById(3L)).thenReturn(Optional.of(memberUser));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(100L);
            return b;
        });

        BookingResponse res = bookingService.createBooking(new CreateBookingRequest(null, 20L, "Xin chỗ đầu"));

        assertThat(res.id()).isEqualTo(100L);
        assertThat(res.membershipId()).isEqualTo(50L);
        assertThat(res.packageName()).isEqualTo("Yoga Standard");
        assertThat(res.hasCheckIn()).isFalse();
        assertThat(res.createdAt()).isBefore(futureSchedule.getStartTime());
        assertThat(res.status()).isEqualTo(BookingStatus.BOOKED);
        assertThat(futureSchedule.getBookedCount()).isEqualTo(booked + 1);
        verify(scheduleRepository).save(futureSchedule);
    }

    @Test
    void premiumSnapshotsRateWithoutPayingAtBooking() {
        setPrincipal(memberUser);
        mockBookingMember();
        Trainer trainer = new Trainer();
        trainer.setId(7L);
        futureSchedule.setTrainer(trainer);
        futureSchedule.setPersonalTraining(true);
        futureSchedule.getRoom().setRoomType(RoomType.GYM_FLOOR);
        activeMembership.setAccessCategory(PackageCategory.PREMIUM);
        activeMembership.setPtSessionsIncluded(1);
        when(membershipRepository.findUnexpiredActiveByMemberId(eq(10L), any())).thenReturn(List.of(activeMembership));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        var request = new CreateBookingRequest(null, 20L, null);
        assertThatThrownBy(() -> bookingService.createBooking(request)).isInstanceOf(ConflictException.class);
        assertThat(futureSchedule.getBookedCount()).isEqualTo(2);
        trainer.setSessionRate(125000L);
        assertThatThrownBy(() -> bookingService.createBooking(request)).isInstanceOf(ConflictException.class);
        trainer.setUserId(34L);
        trainer.setActiveLoginCount(1);
        assertThatThrownBy(() -> bookingService.createBooking(request)).isInstanceOf(ConflictException.class);
        assertThat(futureSchedule.getBookedCount()).isEqualTo(2);
        when(payments.hasConfirmedPayment(50L)).thenReturn(true);
        GymPackage purchased = new GymPackage();
        purchased.setId(31L);
        activeMembership.setGymPackage(purchased);
        trainer.setAllPtPackages(false);
        trainer.getPtPackageIds().add(32L);
        assertThatThrownBy(() -> bookingService.createBooking(request)).isInstanceOf(BadRequestException.class);
        assertThat(futureSchedule.getBookedCount()).isEqualTo(2);
        trainer.getPtPackageIds().add(31L);
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
        bookingService.createBooking(request);
        var captured = org.mockito.ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).save(captured.capture());
        var booked = captured.getValue();
        trainer.setSessionRate(200000L);
        assertThat(booked.getPtSessionRate()).isEqualTo(125000L);
        assertThat(booked.getPtTrainerId()).isEqualTo(7L);
        assertThat(booked.getPtCommission()).isNull();
        assertThat(booked.earnedSessionPay()).isNull();
    }

    @Test
    void tierPermissionsKeepLegacyBasicAndRemoveTrainerLevelLimitForPremium() {
        assertThat(PackageCategory.SELF.permits(RoomType.GYM_FLOOR, false, null)).isFalse();
        assertThat(PackageCategory.BASIC.permits(RoomType.GYM_FLOOR, true, TrainerLevel.STANDARD)).isTrue();
        assertThat(PackageCategory.STANDARD.permits(RoomType.YOGA, false, null)).isTrue();
        assertThat(PackageCategory.STANDARD.permits(RoomType.YOGA, true, TrainerLevel.STANDARD)).isFalse();
        for (var level : TrainerLevel.values()) {
            assertThat(PackageCategory.PREMIUM.permits(RoomType.PT_VIP, true, level)).isTrue();
        }
    }

    @Test
    void createBookingThrowsWhenNoActiveMembership() {
        setPrincipal(memberUser);
        mockBookingMember();
        when(membershipRepository.findUnexpiredActiveByMemberId(eq(10L), any(LocalDate.class))).thenReturn(List.of());

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(null, 20L, null)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createBookingThrowsWhenMembershipExpiresBeforeScheduleDate() {
        setPrincipal(memberUser);
        activeMembership.setEndDate(LocalDate.now(clock));
        mockBookingMember();
        when(membershipRepository.findUnexpiredActiveByMemberId(eq(10L), any(LocalDate.class)))
                .thenReturn(List.of(activeMembership));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(null, 20L, null)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createBookingThrowsWhenFutureMembershipStartsAfterScheduleDate() {
        setPrincipal(memberUser);
        Membership futureOnly = new Membership();
        futureOnly.setId(55L);
        futureOnly.setMember(member);
        futureOnly.setStatus(MembershipStatus.ACTIVE);
        futureOnly.setStartDate(LocalDate.now(clock).plusDays(15));
        futureOnly.setEndDate(LocalDate.now(clock).plusDays(45));

        mockBookingMember();
        when(membershipRepository.findUnexpiredActiveByMemberId(eq(10L), any(LocalDate.class)))
                .thenReturn(List.of(futureOnly));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(null, 20L, null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không có hiệu lực");
    }

    @Test
    void createBookingSucceedsOnNextMonthScheduleCoveredByRenewedMembership() {
        setPrincipal(memberUser);
        LocalDate oldEnd = LocalDate.now(clock).plusDays(10);
        activeMembership.setStartDate(LocalDate.now(clock).minusDays(19));
        activeMembership.setEndDate(oldEnd);

        Membership renewedNextMonth = new Membership();
        renewedNextMonth.setId(56L);
        renewedNextMonth.setMember(member);
        renewedNextMonth.setStatus(MembershipStatus.ACTIVE);
        renewedNextMonth.setStartDate(oldEnd.plusDays(1));
        renewedNextMonth.setEndDate(oldEnd.plusDays(30));

        futureSchedule.setStartTime(oldEnd.plusDays(5).atTime(18, 0));
        futureSchedule.setEndTime(oldEnd.plusDays(5).atTime(19, 0));

        mockBookingMember();
        when(membershipRepository.findUnexpiredActiveByMemberId(eq(10L), any(LocalDate.class)))
                .thenReturn(List.of(renewedNextMonth, activeMembership));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        when(bookingRepository.existsActiveBookingForMemberAndSchedule(10L, 20L)).thenReturn(false);
        when(bookingRepository.existsOverlappingTimeBookingForMember(eq(10L), any(), any())).thenReturn(false);
        when(bookingRepository.existsByBookingCode(anyString())).thenReturn(false);
        when(userRepository.findById(3L)).thenReturn(Optional.of(memberUser));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(105L);
            return b;
        });

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(null, 20L, null, activeMembership.getId())))
                .isInstanceOf(BadRequestException.class);
        BookingResponse res = bookingService.createBooking(new CreateBookingRequest(null, 20L, "Đặt lịch tháng sau"));

        assertThat(res.id()).isEqualTo(105L);
        assertThat(res.status()).isEqualTo(BookingStatus.BOOKED);
    }

    @ParameterizedTest(name = "{0}/10 chỗ, đặt trùng = {1}, trùng giờ = {2} → {3}")
    @CsvSource({
            "10, false, false, Lịch tập đã hết chỗ",
            "2,  true,  false, Hội viên đã đặt lịch tập này rồi",
            "2,  false, true,  Hội viên đã có lịch tập khác trùng khung giờ này",
            "10, true,  false, Hội viên đã đặt lịch tập này rồi",
            "10, false, true,  Hội viên đã có lịch tập khác trùng khung giờ này"
    })
    void bookingConflictDoesNotConsumeAPlace(int booked, boolean duplicate, boolean overlap, String reason) {
        setPrincipal(memberUser);
        mockBookingMember();
        futureSchedule.setBookedCount(booked);
        when(membershipRepository.findUnexpiredActiveByMemberId(eq(10L), any(LocalDate.class)))
                .thenReturn(List.of(activeMembership));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        when(bookingRepository.existsActiveBookingForMemberAndSchedule(10L, 20L)).thenReturn(duplicate);
        if (!duplicate) {
            when(bookingRepository.existsOverlappingTimeBookingForMember(eq(10L), any(), any())).thenReturn(overlap);
        }

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(null, 20L, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessage(reason);
        assertThat(futureSchedule.getBookedCount()).isEqualTo(booked);
        verify(bookingRepository, never()).save(any(Booking.class));
        verify(scheduleRepository, never()).save(any(Schedule.class));
    }

    @Test
    void cancelBookingByMemberDecrementsBookedCount() {
        setPrincipal(memberUser);
        Booking booking = new Booking();
        booking.setId(80L);
        booking.setBookingCode("BK-12345");
        booking.setMember(member);
        booking.setSchedule(futureSchedule);
        booking.setStatus(BookingStatus.BOOKED);

        when(bookingRepository.findByIdForUpdate(80L)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(booking.memberCanCancel(LocalDateTime.now(clock))).isTrue();
        BookingResponse res = bookingService.cancelBooking(80L, new CancelRequest("Bận việc"));

        assertThat(res.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(res.memberCanCancel()).isFalse();
        assertThat(futureSchedule.getBookedCount()).isEqualTo(1);
        verify(activity).openClassSeat(futureSchedule);
    }

    @Test
    void latePtCancellationRetainsOneCreditAndReleasesOnlyTheSeat() {
        setPrincipal(memberUser);
        futureSchedule.setPersonalTraining(true);
        futureSchedule.setCapacity(1);
        futureSchedule.setBookedCount(1);
        var now = LocalDateTime.now(clock);
        futureSchedule.setStartTime(now.plusHours(2));
        Booking booking = new Booking();
        booking.setId(80L);
        booking.setMember(member);
        booking.setSchedule(futureSchedule);
        booking.setPtMembership(activeMembership);
        assertThat(booking.costsPtSession(now.minusSeconds(1))).isFalse();
        assertThat(booking.costsPtSession(now)).isTrue();
        assertThat(booking.memberCanCancel(now.plusHours(2))).isFalse();
        when(bookingRepository.findByIdForUpdate(80L)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        when(bookingRepository.save(booking)).thenReturn(booking);
        var result = bookingService.cancelBooking(80L, null);
        assertThat(result.latePtCancellation()).isTrue();
        assertThat(result.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(futureSchedule.getBookedCount()).isZero();
        assertThat(booking.earnedSessionPay()).isNull();
        assertThatThrownBy(() -> bookingService.cancelBooking(80L, null)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void fullGroupWaitlistChecksThePassAndDoesNotMakeABooking() {
        setPrincipal(memberUser);
        futureSchedule.setBookedCount(futureSchedule.getCapacity());
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
        when(membershipRepository.findUnexpiredActiveByMemberId(eq(10L), any())).thenReturn(List.of(activeMembership));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        var request = new CreateBookingRequest(null, 20L, null);
        bookingService.joinWaitlist(request);
        verify(activity).waitForClass(20L, 10L);
        verify(bookingRepository, org.mockito.Mockito.never()).save(any());
        futureSchedule.setBookedCount(0);
        assertThatThrownBy(() -> bookingService.joinWaitlist(request)).isInstanceOf(ConflictException.class);
        activeMembership.setFrozenUntil(futureSchedule.getStartTime().toLocalDate());
        assertThatThrownBy(() -> bookingService.joinWaitlist(request)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void memberCannotCancelWithinTwoHoursBeforeStart() {
        setPrincipal(memberUser);
        futureSchedule.setStartTime(LocalDateTime.now().plusMinutes(45));
        Booking booking = new Booking();
        booking.setId(80L);
        booking.setMember(member);
        booking.setSchedule(futureSchedule);
        booking.setStatus(BookingStatus.BOOKED);

        when(bookingRepository.findByIdForUpdate(80L)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));

        assertThat(booking.memberCanCancel(LocalDateTime.now(clock))).isFalse();
        assertThatThrownBy(() -> bookingService.cancelBooking(80L, new CancelRequest("Muộn")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void memberCannotBookForAnotherMember() {
        setPrincipal(memberUser);
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(99L, 20L, null)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void employeeCanMarkBookingCompleted() {
        setPrincipal(employeeUser);
        Booking booking = new Booking();
        booking.setId(80L);
        booking.setMember(member);
        booking.setSchedule(futureSchedule);
        booking.setStatus(BookingStatus.BOOKED);

        when(bookingRepository.findByIdForUpdate(80L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        for (BookingStatus early : List.of(BookingStatus.COMPLETED, BookingStatus.NO_SHOW)) {
            assertThatThrownBy(() -> bookingService.updateBookingStatus(80L, new UpdateBookingStatusRequest(early)))
                    .isInstanceOf(BadRequestException.class);
        }
        futureSchedule.setStartTime(LocalDateTime.now().minusHours(2));
        futureSchedule.setEndTime(LocalDateTime.now().minusHours(1));
        when(checkIns.verifyAttendance(booking, BookingStatus.COMPLETED)).thenReturn(CheckInStatus.CHECKED_OUT);
        BookingResponse res = bookingService.updateBookingStatus(80L, new UpdateBookingStatusRequest(BookingStatus.COMPLETED));
        verify(checkIns).verifyAttendance(booking, BookingStatus.COMPLETED);
        assertThat(res.hasCheckIn()).isTrue();
        assertThat(res.hasCheckOut()).isTrue();
        assertThat(res.status()).isEqualTo(BookingStatus.COMPLETED);
    }

    private void mockBookingMember() {
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
    }

    private void setPrincipal(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }
}
