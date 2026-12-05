package com.gymmanagement.service;

import com.gymmanagement.dto.request.CancelBookingRequest;
import com.gymmanagement.dto.request.CreateBookingRequest;
import com.gymmanagement.dto.request.UpdateBookingStatusRequest;
import com.gymmanagement.dto.response.BookingResponse;
import com.gymmanagement.entity.*;
import com.gymmanagement.enums.*;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.repository.*;
import com.gymmanagement.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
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
        activeMembership.setMember(member);
        activeMembership.setStatus(MembershipStatus.ACTIVE);
        activeMembership.setStartDate(LocalDate.now().minusDays(5));
        activeMembership.setEndDate(LocalDate.now().plusDays(25));

        Room room = new Room();
        room.setId(1L);
        room.setName("Studio Yoga");

        futureSchedule = new Schedule();
        futureSchedule.setId(20L);
        futureSchedule.setTitle("Yoga Flow");
        futureSchedule.setRoom(room);
        futureSchedule.setStartTime(LocalDateTime.now().plusDays(1));
        futureSchedule.setEndTime(LocalDateTime.now().plusDays(1).plusHours(1));
        futureSchedule.setCapacity(10);
        futureSchedule.setBookedCount(2);
        futureSchedule.setStatus(ScheduleStatus.SCHEDULED);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createBookingSuccessIncrementsBookedCount() {
        setPrincipal(memberUser);
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class)))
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
        assertThat(res.status()).isEqualTo(BookingStatus.BOOKED);
        assertThat(futureSchedule.getBookedCount()).isEqualTo(3);
        verify(scheduleRepository).save(futureSchedule);
    }

    @Test
    void createBookingThrowsWhenNoActiveMembership() {
        setPrincipal(memberUser);
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class))).thenReturn(List.of());

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(null, 20L, null)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createBookingThrowsWhenMembershipExpiresBeforeScheduleDate() {
        setPrincipal(memberUser);
        activeMembership.setEndDate(LocalDate.now());
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class)))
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
        futureOnly.setStartDate(LocalDate.now().plusDays(15));
        futureOnly.setEndDate(LocalDate.now().plusDays(45));

        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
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
        LocalDate oldEnd = LocalDate.now().plusDays(10);
        activeMembership.setStartDate(LocalDate.now().minusDays(19));
        activeMembership.setEndDate(oldEnd);

        Membership renewedNextMonth = new Membership();
        renewedNextMonth.setId(56L);
        renewedNextMonth.setMember(member);
        renewedNextMonth.setStatus(MembershipStatus.ACTIVE);
        renewedNextMonth.setStartDate(oldEnd.plusDays(1));
        renewedNextMonth.setEndDate(oldEnd.plusDays(30));

        futureSchedule.setStartTime(oldEnd.plusDays(5).atTime(18, 0));
        futureSchedule.setEndTime(oldEnd.plusDays(5).atTime(19, 0));

        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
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

        BookingResponse res = bookingService.createBooking(new CreateBookingRequest(null, 20L, "Đặt lịch tháng sau"));

        assertThat(res.id()).isEqualTo(105L);
        assertThat(res.status()).isEqualTo(BookingStatus.BOOKED);
    }

    @Test
    void createBookingThrowsWhenScheduleFull() {
        setPrincipal(memberUser);
        futureSchedule.setBookedCount(10);
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class)))
                .thenReturn(List.of(activeMembership));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        when(bookingRepository.existsActiveBookingForMemberAndSchedule(10L, 20L)).thenReturn(false);
        when(bookingRepository.existsOverlappingTimeBookingForMember(eq(10L), any(), any())).thenReturn(false);

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(null, 20L, null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createBookingThrowsWhenDuplicateBooking() {
        setPrincipal(memberUser);
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class)))
                .thenReturn(List.of(activeMembership));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        when(bookingRepository.existsActiveBookingForMemberAndSchedule(10L, 20L)).thenReturn(true);

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(null, 20L, null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void createBookingThrowsWhenOverlappingTimeBooking() {
        setPrincipal(memberUser);
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class)))
                .thenReturn(List.of(activeMembership));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        when(bookingRepository.existsActiveBookingForMemberAndSchedule(10L, 20L)).thenReturn(false);
        when(bookingRepository.existsOverlappingTimeBookingForMember(eq(10L), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> bookingService.createBooking(new CreateBookingRequest(null, 20L, null)))
                .isInstanceOf(ConflictException.class);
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

        when(bookingRepository.findByIdWithDetails(80L)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        BookingResponse res = bookingService.cancelBooking(80L, new CancelBookingRequest("Bận việc"));

        assertThat(res.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(futureSchedule.getBookedCount()).isEqualTo(1);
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

        when(bookingRepository.findByIdWithDetails(80L)).thenReturn(Optional.of(booking));
        when(scheduleRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(futureSchedule));

        assertThatThrownBy(() -> bookingService.cancelBooking(80L, new CancelBookingRequest("Muộn")))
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

        when(bookingRepository.findByIdWithDetails(80L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        BookingResponse res = bookingService.updateBookingStatus(80L, new UpdateBookingStatusRequest(BookingStatus.COMPLETED));
        assertThat(res.status()).isEqualTo(BookingStatus.COMPLETED);
    }

    private void setPrincipal(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }
}
