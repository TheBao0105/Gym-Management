package com.gymmanagement.service.staff;

import com.gymmanagement.dto.request.staff.TrainerPayrollRequest.Attendance;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.enums.training.CheckInStatus;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.PackageRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.repository.staff.TrainerBankRequestRepository;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.repository.training.ScheduleRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.service.training.ActivityService;
import com.gymmanagement.service.training.CheckInService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.*;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class TrainerPayrollServiceTest {
    private final TrainerRepository trainers = mock(TrainerRepository.class);
    private final ScheduleRepository schedules = mock(ScheduleRepository.class);
    private final BookingRepository bookings = mock(BookingRepository.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final ActivityService activity = mock(ActivityService.class);
    private final CheckInService checkIns = mock(CheckInService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-31T17:15:00Z"), ZoneOffset.UTC);
    private final TrainerPayrollService payroll = new TrainerPayrollService(trainers, mock(PackageRepository.class), mock(UserRepository.class),
            schedules, bookings, mock(TrainerBankRequestRepository.class),
            payments, clock, activity, new PtCommissionService(), checkIns);
    private final Trainer trainer = new Trainer();
    private final Member member = new Member();
    private final Membership pass = new Membership();

    private void signIn(Long id, Role role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        var principal = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @BeforeEach
    void setUp() {
        trainer.setId(1L);
        trainer.setSessionRate(350000L);
        member.setUser(new User());
        member.getUser().setId(2L);
        member.setId(3L);
        pass.setId(4L);
        pass.setMember(member);
        pass.setStatus(MembershipStatus.ACTIVE);
        pass.setStartDate(LocalDate.of(2026, 12, 1));
        pass.setEndDate(LocalDate.of(2027, 1, 31));
        when(payments.hasConfirmedPayment(4L)).thenReturn(true);
        when(trainers.findByUserIdAndDeletedFalse(5L)).thenReturn(Optional.of(trainer));
        when(trainers.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(trainer));
    }

    @AfterEach
    void clearUser() {
        SecurityContextHolder.clearContext();
    }

    private Booking session(long id, Long rate, String end) {
        Schedule lesson = new Schedule();
        lesson.setId(id);
        lesson.setTrainer(trainer);
        lesson.setPersonalTraining(true);
        lesson.setCapacity(1);
        lesson.setRoom(new Room());
        lesson.setEndTime(LocalDateTime.parse(end));
        lesson.setStartTime(lesson.getEndTime().minusHours(1));
        Booking booking = new Booking();
        booking.setId(id);
        booking.setMember(member);
        booking.setSchedule(lesson);
        booking.setPtMembership(pass);
        booking.setPtSessionRate(rate);
        if (rate != null) booking.setPtTrainerId(trainer.getId());
        when(bookings.findByIdForUpdate(id)).thenReturn(Optional.of(booking));
        return booking;
    }

    @Test
    void missingCheckInBlocksReportStaffConfirmationAndAdminCompletionButNotAbsence() {
        var booking = session(17, 125000L, "2026-12-31T19:00");
        doThrow(new ConflictException("Chưa check-in")).when(checkIns).verifyPtReport(booking, BookingStatus.COMPLETED);
        when(checkIns.verifyAttendance(booking, BookingStatus.COMPLETED)).thenThrow(new ConflictException("Chưa check-in"));
        var complete = new Attendance(BookingStatus.COMPLETED, "Verified");
        signIn(5L, Role.TRAINER);
        assertThatThrownBy(() -> payroll.report(17L, complete)).hasMessageContaining("check-in");
        assertThat(booking.getPtReport()).isNull();
        booking.setPtReport(BookingStatus.COMPLETED);
        signIn(8L, Role.EMPLOYEE);
        assertThatThrownBy(() -> payroll.confirm(17L)).hasMessageContaining("check-in");
        signIn(6L, Role.ADMIN);
        assertThatThrownBy(() -> payroll.override(17L, complete)).hasMessageContaining("check-in");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(booking.getPtConfirmedAt()).isNull();
        assertThat(booking.earnedSessionPay()).isNull();
        payroll.override(17L, new Attendance(BookingStatus.NO_SHOW, "Absent"));
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.NO_SHOW);
        assertThat(booking.earnedSessionPay()).isNull();
    }

    @Test
    void staffCanSettleOnlyOnceAfterTrainerReportCheckoutAndPayment() {
        var booking = session(24L, 150000L, "2026-12-29T18:00");
        signIn(8L, Role.EMPLOYEE);
        assertThatThrownBy(() -> payroll.confirm(24L)).hasMessageContaining("báo cáo");
        signIn(5L, Role.TRAINER);
        payroll.report(24L, new Attendance(BookingStatus.COMPLETED, null));
        signIn(2L, Role.MEMBER);
        assertThatThrownBy(() -> payroll.confirm(24L)).isInstanceOf(ForbiddenException.class);
        signIn(8L, Role.EMPLOYEE);
        when(checkIns.verifyAttendance(booking, BookingStatus.COMPLETED))
                .thenThrow(new ConflictException("Chưa check-out")).thenReturn(CheckInStatus.CHECKED_OUT);
        assertThatThrownBy(() -> payroll.confirm(24L)).hasMessageContaining("check-out");
        when(payments.hasConfirmedPayment(4L)).thenReturn(false, true);
        assertThatThrownBy(() -> payroll.confirm(24L)).hasMessageContaining("thanh toán");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(booking.earnedSessionPay()).isNull();
        verify(checkIns, never()).confirmPtVisit(booking);
        payroll.confirm(24L);
        assertThat(booking.getPtConfirmedBy()).isEqualTo(8L);
        assertThat(booking.earnedSessionPay()).isEqualTo(150000L);
        assertThatThrownBy(() -> payroll.confirm(24L)).isInstanceOf(ConflictException.class);
        verify(checkIns).confirmPtVisit(booking);
    }

    @Test
    void onlyAdminCanRestoreACreditForAnAbsentTrainerOnce() {
        var booking = session(15, 125000L, "2026-12-31T19:00");
        signIn(5L, Role.TRAINER);
        assertThatThrownBy(() -> payroll.trainerAbsent(15L, "Vắng")).hasMessageContaining("quản trị viên");
        signIn(6L, Role.ADMIN);
        assertThatThrownBy(() -> payroll.trainerAbsent(15L, " ")).hasMessageContaining("lý do");
        payroll.trainerAbsent(15L, "Đã xác minh với lễ tân");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.isLatePtCancellation()).isFalse();
        assertThat(booking.getSchedule().getStatus()).isEqualTo(ScheduleStatus.CANCELLED);
        assertThat(booking.earnedSessionPay()).isNull();
        assertThatThrownBy(() -> payroll.trainerAbsent(15L, "Lặp")).isInstanceOf(ConflictException.class);
    }

    @Test
    void payUsesTeachingMonthAndEachBookedRateEvenWhenConfirmedNextMonth() {
        var first = session(10, 120000L, "2026-12-30T19:00");
        var second = session(11, 155000L, "2026-12-31T23:59");
        var absent = session(12, 155001L, "2026-12-31T20:00");
        absent.setPtNoShowRate(50);
        var legacy = session(13, null, "2026-12-31T18:00");
        legacy.setPtCommission(45000L);
        legacy.setPayoutId(8L);
        legacy.setStatus(BookingStatus.COMPLETED);
        signIn(5L, Role.TRAINER);
        payroll.report(12L, new Attendance(BookingStatus.NO_SHOW, null));
        assertThat(absent.getStatus()).isEqualTo(BookingStatus.BOOKED);
        assertThat(absent.earnedSessionPay()).isNull();
        payroll.report(10L, new Attendance(BookingStatus.COMPLETED, null));
        assertThat(first.earnedSessionPay()).isNull();
        signIn(8L, Role.EMPLOYEE);
        payroll.confirm(10L);
        assertThat(first.getPtConfirmedAt()).isEqualTo("2027-01-01T00:15:00");
        signIn(6L, Role.ADMIN);
        var completed = new Attendance(BookingStatus.COMPLETED, "Verified");
        assertThatThrownBy(() -> payroll.override(10L, completed)).isInstanceOf(ConflictException.class);
        payroll.override(11L, completed);
        payroll.override(12L, new Attendance(BookingStatus.NO_SHOW, "Absent"));
        assertThat(absent.earnedSessionPay()).isEqualTo(77501L);
        var month = YearMonth.of(2026, 12);
        var from = month.atDay(1).atStartOfDay();
        var to = month.plusMonths(1).atDay(1).atStartOfDay();
        var roster = List.of(first, second, absent, legacy);
        when(bookings.findTeachingRoster(1L, from, to)).thenReturn(roster);
        when(schedules.teachingCalendar(1L, from, to)).thenReturn(roster.stream().map(Booking::getSchedule).toList());
        var summary = payroll.overview(1L, month);
        assertThat(summary.completed()).isEqualTo(3);
        assertThat(summary.absent()).isOne();
        assertThat(summary.totalPay()).isEqualTo(352501L);
        assertThat(summary.lessons().getFirst().attendees().getFirst().sessionPay()).isEqualTo(120000L);
        assertThat(legacy.getPtCommission()).isEqualTo(45000L);
        assertThat(legacy.getPayoutId()).isEqualTo(8L);
        signIn(5L, Role.TRAINER);
        assertThat(payroll.overview(999L, month).trainerId()).isEqualTo(1L);
        assertThat(payroll.overview(null, month.plusMonths(1)).totalPay()).isZero();
    }

    @Test
    void missingSnapshotReassignmentOrInvalidReceiptCannotCreditACompletedSession() {
        var missing = session(10, null, "2026-12-30T19:00");
        assertThat(missing.missingPtTerms()).isTrue();
        var changed = session(11, 0L, "2026-12-31T20:00");
        changed.setPtTrainerId(99L);
        var unpaid = session(12, 100000L, "2026-12-31T22:00");
        when(payments.hasConfirmedPayment(4L)).thenReturn(false);
        signIn(6L, Role.ADMIN);
        unpaid.setPtNoShowRate(50);
        assertThatThrownBy(() -> payroll.override(unpaid.getId(), new Attendance(BookingStatus.NO_SHOW, "Checked")))
                .isInstanceOf(ConflictException.class);
        for (var booking : List.of(missing, changed, unpaid)) {
            assertThatThrownBy(() -> payroll.override(booking.getId(), new Attendance(BookingStatus.COMPLETED, "Review")))
                    .isInstanceOf(ConflictException.class);
            assertThat(booking.earnedSessionPay()).isNull();
            assertThat(booking.getPtConfirmedBy()).isNull();
            assertThat(booking.getStatus()).isEqualTo(BookingStatus.BOOKED);
        }
    }

    @Test
    void preUpgradeReservationsUseOnlyTheirOriginalTerms() {
        signIn(6L, Role.ADMIN);
        var prior = session(14, null, "2026-12-30T19:00");
        pass.setPtOnly(true);
        pass.setPtSessionsIncluded(3);
        pass.setPriceAtPurchase(java.math.BigDecimal.valueOf(900000));
        prior.setPtBase(300000L);
        prior.setPtRate(60);
        prior.setPtNoShowRate(50);
        prior.setPtCommission(180000L);
        assertThat(prior.missingPtTerms()).isFalse();
        payroll.override(14L, new Attendance(BookingStatus.NO_SHOW, "Verified"));
        assertThat(prior.getPtCommission()).isEqualTo(90000L);
        assertThat(prior.earnedSessionPay()).isNull();
    }

    @Test
    void requiresAssignedCoachAndStaffAndRejectsPrematureOrCancelledSessions() {
        var lesson = session(15, 120000L, "2026-12-31T23:59");
        var future = session(16, 120000L, "2027-01-01T00:16");
        var report = new Attendance(BookingStatus.COMPLETED, null);
        signIn(5L, Role.TRAINER);
        assertThatThrownBy(() -> payroll.report(future.getId(), report)).isInstanceOf(ConflictException.class);
        var other = new Trainer();
        other.setId(20L);
        lesson.getSchedule().setTrainer(other);
        assertThatThrownBy(() -> payroll.report(15L, report)).isInstanceOf(ForbiddenException.class);
        lesson.getSchedule().setTrainer(trainer);
        payroll.report(15L, report);
        signIn(7L, Role.MEMBER);
        assertThatThrownBy(() -> payroll.confirm(15L)).isInstanceOf(ForbiddenException.class);
        signIn(8L, Role.EMPLOYEE);
        lesson.cancel(LocalDateTime.now(clock), "Cancelled");
        assertThatThrownBy(() -> payroll.confirm(15L)).isInstanceOf(ConflictException.class);
        assertThat(lesson.earnedSessionPay()).isNull();
    }
}
