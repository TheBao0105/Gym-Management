package com.gymmanagement.service.training;

import com.gymmanagement.dto.request.training.CheckInScanRequest;
import com.gymmanagement.dto.response.training.CheckInResponse;
import com.gymmanagement.dto.response.training.MyQrResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.entity.training.CheckIn;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.training.CheckInMethod;
import com.gymmanagement.enums.training.CheckInStatus;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.repository.training.CheckInRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.service.membership.QrCodeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.TimeZone;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CheckInServiceTest {

    @Mock
    private CheckInRepository checkInRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private MembershipRepository membershipRepository;
    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private UserRepository userRepository;
    @Spy
    private QrCodeService qrCodeService = new QrCodeService();

    private CheckInService checkInService;

    private User staffUser;
    private User memberUser;
    private Member member;
    private Membership activeMembership;

    @BeforeEach
    void setUp() {
        staffUser = new User();
        staffUser.setId(2L);
        staffUser.setEmail("staff@apex.gym");
        staffUser.setPasswordHash("h");
        staffUser.setFullName("Staff");
        staffUser.setRole(Role.EMPLOYEE);
        staffUser.setStatus(UserStatus.ACTIVE);

        memberUser = new User();
        memberUser.setId(3L);
        memberUser.setEmail("member@apex.gym");
        memberUser.setPasswordHash("h");
        memberUser.setFullName("Minh Tâm");
        memberUser.setRole(Role.MEMBER);
        memberUser.setStatus(UserStatus.ACTIVE);

        member = new Member();
        member.setId(10L);
        member.setUser(memberUser);
        member.setMemberCode("APX-8821");
        member.setStatus(MemberStatus.ACTIVE);
        member.setCheckinToken("random-secret-token-123");

        activeMembership = new Membership();
        activeMembership.setId(50L);
        activeMembership.setMember(member);
        activeMembership.setPackageName("VIP Gold");
        activeMembership.setStatus(MembershipStatus.ACTIVE);
        activeMembership.setStartDate(LocalDate.now().minusDays(1));
        activeMembership.setEndDate(LocalDate.now().plusDays(30));
        checkInService = at(LocalDate.now().atTime(12, 0));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getMyQrGeneratesPngBase64WithoutSensitivePersonalData() {
        setPrincipal(memberUser);
        when(memberRepository.findByUserIdForUpdate(3L)).thenReturn(Optional.of(member));

        MyQrResponse qr = checkInService.getMyQr();

        assertThat(qr.qrPayload()).isEqualTo("GYM_QR:random-secret-token-123");
        assertThat(qr.qrPayload()).doesNotContain("member@apex.gym");
        assertThat(qr.qrImageBase64()).startsWith("data:image/png;base64,");
    }

    @Test
    void selfTrainingAdmitsAtMainGateWithoutBooking() {
        setPrincipal(staffUser);
        activeMembership.setAccessCategory(PackageCategory.SELF);
        when(memberRepository.findIdByCheckinToken("random-secret-token-123")).thenReturn(Optional.of(10L));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
        when(userRepository.findById(2L)).thenReturn(Optional.of(staffUser));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class))).thenReturn(List.of(activeMembership));
        when(checkInRepository.save(any(CheckIn.class))).thenAnswer(inv -> inv.getArgument(0));
        var scan = new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, null);
        assertThat(checkInService.scanCheckIn(scan).status()).isEqualTo("CHECKED_IN");
        verifyNoInteractions(bookingRepository);
    }

    @Test
    void scanQrCheckInSuccess() {
        setPrincipal(staffUser);
        memberUser.setAvatarUrl("/images/member.jpg");
        activeMembership.setEndDate(LocalDate.now());
        when(memberRepository.findIdByCheckinToken("random-secret-token-123")).thenReturn(Optional.of(10L));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
        when(userRepository.findById(2L)).thenReturn(Optional.of(staffUser));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class))).thenReturn(List.of(activeMembership));
        when(checkInRepository.findOpenCheckInsByMemberId(10L)).thenReturn(List.of());
        when(checkInRepository.existsRecentSuccessfulCheckIn(eq(10L), any(LocalDateTime.class))).thenReturn(false);
        when(checkInRepository.save(any(CheckIn.class))).thenAnswer(inv -> {
            CheckIn c = inv.getArgument(0);
            c.setId(100L);
            return c;
        });

        CheckInResponse res = checkInService.scanCheckIn(new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, null));

        assertThat(res.allowed()).isTrue();
        assertThat(res.status()).isEqualTo("CHECKED_IN");
        assertThat(res.packageName()).isEqualTo("VIP Gold");
        assertThat(res.avatarUrl()).isEqualTo("/images/member.jpg");
        assertThat(res.membershipEndDate()).isEqualTo(res.checkInTime().toLocalDate());
        assertThat(res.daysRemaining()).isZero();
        verify(memberRepository).findByIdForUpdate(10L);
    }

    @Test
    void missedCheckoutCutoffFollowsTheGymDayAcrossMidnight() {
        var midnight = LocalDate.of(2026, 7, 1).atStartOfDay();
        at(midnight.minusSeconds(1)).closeMissedCheckouts();
        at(midnight).closeMissedCheckouts();
        verify(checkInRepository).closeMissedCheckouts(midnight.minusDays(1));
        verify(checkInRepository).closeMissedCheckouts(midnight);
        verifyNoInteractions(bookingRepository);
    }

    @Test
    void scanLinkedPtChecksTheReservedPassEvenWhenGymMembershipIsActive() {
        setPrincipal(staffUser);
        when(memberRepository.findIdByCheckinToken("random-secret-token-123")).thenReturn(Optional.of(10L));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
        when(userRepository.findById(2L)).thenReturn(Optional.of(staffUser));
        when(membershipRepository.findActiveByMemberId(eq(10L), any())).thenReturn(List.of(activeMembership));
        when(checkInRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var pass = new Membership();
        pass.setId(99L);
        pass.setMember(member);
        pass.setPtSessionsIncluded(1);
        pass.setPtSessionsUsed(1);
        pass.setStatus(MembershipStatus.CANCELLED);
        pass.setPackageName("PT pack");
        pass.setStartDate(LocalDate.now().minusDays(1));
        pass.setEndDate(LocalDate.now().plusDays(1));
        var slot = new Schedule();
        slot.setPersonalTraining(true);
        slot.setStartTime(LocalDate.now().atTime(12, 0));
        slot.setEndTime(slot.getStartTime().plusHours(1));
        var booking = new Booking();
        booking.setMember(member);
        booking.setSchedule(slot);
        booking.setPtMembership(pass);
        when(bookingRepository.findByIdWithDetails(7L)).thenReturn(Optional.of(booking));
        var request = new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, 7L);
        assertThat(checkInService.scanCheckIn(request).allowed()).isFalse();
        pass.setStatus(MembershipStatus.ACTIVE);
        var result = checkInService.scanCheckIn(request);
        assertThat(result.allowed()).isTrue();
        assertThat(result.packageName()).isEqualTo("PT pack");

        slot.setEndTime(slot.getStartTime().minusMinutes(1));
        assertThat(checkInService.scanCheckIn(request).allowed()).isFalse();
        slot.setEndTime(slot.getStartTime().plusHours(1));
        slot.setStatus(ScheduleStatus.COMPLETED);
        assertThat(checkInService.scanCheckIn(request).allowed()).isFalse();
        slot.setStatus(ScheduleStatus.SCHEDULED);
        var other = new Member();
        other.setId(111L);
        pass.setMember(other);
        assertThat(checkInService.scanCheckIn(request).allowed()).isFalse();
        booking.setPtMembership(null);
        assertThat(checkInService.scanCheckIn(request).allowed()).isFalse();
    }

    @Test
    void qrForPtOnlyNeedsOwnReservationButDoesNotDebitTheReservedSessionAgain() {
        setPrincipal(staffUser);
        activeMembership.setPtOnly(true);
        activeMembership.setPtSessionsIncluded(1);
        activeMembership.setPtSessionsUsed(1);
        when(memberRepository.findIdByCheckinToken(member.getCheckinToken())).thenReturn(Optional.of(10L));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
        when(userRepository.findById(2L)).thenReturn(Optional.of(staffUser));
        when(membershipRepository.findActiveByMemberId(eq(10L), any())).thenReturn(List.of(activeMembership));
        when(checkInRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var request = new CheckInScanRequest("GYM_QR:" + member.getCheckinToken(), CheckInMethod.QR, null);
        assertThat(checkInService.scanCheckIn(request).allowed()).isFalse();

        var slot = new Schedule();
        slot.setPersonalTraining(true);
        slot.setStartTime(LocalDate.now().atTime(12, 0));
        slot.setEndTime(slot.getStartTime().plusHours(1));
        var booking = new Booking();
        booking.setId(88L);
        booking.setMember(member);
        booking.setSchedule(slot);
        booking.setPtMembership(activeMembership);
        when(bookingRepository.ptOnDay(eq(10L), any(), any())).thenReturn(List.of(booking));
        var result = checkInService.scanCheckIn(request);
        assertThat(result.allowed()).isTrue();
        assertThat(result.bookingId()).isEqualTo(88L);
        assertThat(activeMembership.getPtSessionsUsed()).isOne();
        slot.setEndTime(slot.getStartTime().minusMinutes(1));
        assertThat(checkInService.scanCheckIn(request).allowed()).isFalse();
    }

    @Test
    void openingHoursFrozenPassAndThirtyMinuteWindowAreEnforced() {
        setPrincipal(staffUser);
        when(memberRepository.findIdByCheckinToken(member.getCheckinToken())).thenReturn(Optional.of(10L));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
        when(userRepository.findById(2L)).thenReturn(Optional.of(staffUser));
        when(membershipRepository.findActiveByMemberId(eq(10L), any())).thenReturn(List.of(activeMembership));
        when(checkInRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var day = LocalDate.now();
        var request = new CheckInScanRequest("GYM_QR:" + member.getCheckinToken(), CheckInMethod.QR, null);
        assertThat(at(day.atTime(5, 59)).scanCheckIn(request).allowed()).isFalse();
        assertThat(at(day.atTime(22, 0)).scanCheckIn(request).allowed()).isFalse();
        activeMembership.setFrozenUntil(day);
        assertThat(at(day.atTime(6, 0)).scanCheckIn(request).denialReason()).contains("bảo lưu");
        activeMembership.setFrozenUntil(day.minusDays(1));
        activeMembership.setPtOnly(true);
        activeMembership.setPtSessionsIncluded(1);
        var slot = new Schedule();
        slot.setPersonalTraining(true);
        slot.setStartTime(day.atTime(6, 30));
        slot.setEndTime(day.atTime(7, 30));
        var booking = new Booking();
        booking.setMember(member);
        booking.setSchedule(slot);
        booking.setPtMembership(activeMembership);
        when(bookingRepository.ptOnDay(eq(10L), any(), any())).thenReturn(List.of(booking));
        assertThat(at(day.atTime(6, 0)).scanCheckIn(request).allowed()).isTrue();
        slot.setStartTime(day.atTime(6, 31));
        assertThat(at(day.atTime(6, 0)).scanCheckIn(request).allowed()).isFalse();
        when(bookingRepository.findByIdWithDetails(7L)).thenReturn(Optional.of(booking));
        var linked = new CheckInScanRequest(request.code(), CheckInMethod.QR, 7L);
        assertThat(at(day.atTime(6, 0)).scanCheckIn(linked).allowed()).isFalse();
    }

    private CheckInService at(LocalDateTime time) {
        var zone = ZoneId.of("Asia/Ho_Chi_Minh");
        return new CheckInService(checkInRepository, memberRepository, membershipRepository, bookingRepository,
                userRepository, qrCodeService, Clock.fixed(time.atZone(zone).toInstant(), zone));
    }

    @Test
    void scanInvalidQrThrowsNotFound() {
        setPrincipal(staffUser);
        when(memberRepository.findIdByCheckinToken("invalid")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> checkInService.scanCheckIn(new CheckInScanRequest("GYM_QR:invalid", CheckInMethod.QR, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void scanOldRotatedQrTokenIsRejectedEvenIfStaleLookupReturnedMember() {
        setPrincipal(staffUser);
        member.setCheckinToken("new-rotated-token-999");
        when(memberRepository.findIdByCheckinToken("old-rotated-token-111")).thenReturn(Optional.of(10L));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));

        assertThatThrownBy(() -> checkInService.scanCheckIn(
                new CheckInScanRequest("GYM_QR:old-rotated-token-111", CheckInMethod.QR, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void scanExpiredMembershipRecordsDenied() {
        setPrincipal(staffUser);
        when(memberRepository.findIdByCheckinToken("random-secret-token-123")).thenReturn(Optional.of(10L));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
        when(userRepository.findById(2L)).thenReturn(Optional.of(staffUser));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class))).thenReturn(List.of());
        when(checkInRepository.save(any(CheckIn.class))).thenAnswer(inv -> {
            CheckIn c = inv.getArgument(0);
            c.setId(101L);
            return c;
        });

        CheckInResponse res = checkInService.scanCheckIn(new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, null));

        assertThat(res.allowed()).isFalse();
        assertThat(res.status()).isEqualTo("DENIED");
        assertThat(res.denialReason()).contains("hết hạn");
    }

    @Test
    void scanDuplicateOpenCheckInRecordsDenied() {
        setPrincipal(staffUser);
        CheckIn open = new CheckIn();
        open.setId(99L);

        when(memberRepository.findIdByCheckinToken("random-secret-token-123")).thenReturn(Optional.of(10L));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
        when(userRepository.findById(2L)).thenReturn(Optional.of(staffUser));
        when(membershipRepository.findActiveByMemberId(eq(10L), any(LocalDate.class))).thenReturn(List.of(activeMembership));
        when(checkInRepository.findOpenCheckInsByMemberId(10L)).thenReturn(List.of(open));
        when(checkInRepository.save(any(CheckIn.class))).thenAnswer(inv -> {
            CheckIn c = inv.getArgument(0);
            c.setId(102L);
            return c;
        });

        CheckInResponse res = checkInService.scanCheckIn(new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, null));

        assertThat(res.allowed()).isFalse();
        assertThat(res.status()).isEqualTo("DENIED");
    }

    @Test
    void monthlyRosterLooksUpVisitsInBatchesAndSkipsFutureBookings() {
        var past = new Schedule();
        past.setStartTime(LocalDateTime.now().minusDays(1));
        var future = new Schedule();
        future.setStartTime(LocalDateTime.now().plusDays(1));
        var roster = LongStream.rangeClosed(1, 2102).mapToObj(id -> {
            var booking = new Booking();
            booking.setId(id);
            booking.setSchedule(id == 2102 ? future : past);
            return booking;
        }).toList();
        when(checkInRepository.findAttendance(any(), any())).thenAnswer(invocation -> {
            List<Long> ids = invocation.getArgument(0);
            assertThat(ids.size()).isLessThanOrEqualTo(1000);
            return ids.stream().map(id -> new CheckInRepository.Attendance(id, true)).toList();
        });
        assertThat(checkInService.bookingAttendance(roster)).hasSize(2101).containsKeys(1L, 2101L).doesNotContainKey(2102L);
    }

    @Test
    void checkOutUpdatesStatusAndTime() {
        CheckIn checkIn = new CheckIn();
        checkIn.setId(100L);
        checkIn.setMember(member);
        checkIn.setMembership(activeMembership);
        checkIn.setCheckInTime(LocalDateTime.now().minusHours(1));
        checkIn.setMethod(CheckInMethod.QR);
        checkIn.setStatus(CheckInStatus.CHECKED_IN);

        when(checkInRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(checkIn));
        when(checkInRepository.save(any(CheckIn.class))).thenAnswer(inv -> inv.getArgument(0));

        CheckInResponse res = at(LocalDateTime.now()).checkOut(100L, null, false);

        assertThat(res.status()).isEqualTo("CHECKED_OUT");
        assertThat(res.checkOutTime()).isNotNull();
    }

    @Test
    void checkOutTwiceThrowsBadRequest() {
        CheckIn checkIn = new CheckIn();
        checkIn.setId(100L);
        checkIn.setMember(member);
        checkIn.setStatus(CheckInStatus.CHECKED_OUT);
        checkIn.setCheckOutTime(LocalDateTime.now());

        when(checkInRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(checkIn));

        assertThatThrownBy(() -> checkInService.checkOut(100L, null, false))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void scanDeniedForLockedUserSuspendedMemberFutureMembershipCancelledMembershipAnd5MinDuplicate() {
        setPrincipal(staffUser);
        TimeZone originalTz = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            Clock vnClock = Clock.fixed(Instant.parse("2026-12-04T17:10:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
            LocalDate expectedVnDate = LocalDate.of(2026, 12, 5);
            CheckInService clockService = new CheckInService(
                    checkInRepository, memberRepository, membershipRepository, bookingRepository, userRepository, qrCodeService, vnClock
            );

            when(memberRepository.findIdByCheckinToken("random-secret-token-123")).thenReturn(Optional.of(10L));
            when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
            when(userRepository.findById(2L)).thenReturn(Optional.of(staffUser));
            when(checkInRepository.save(any(CheckIn.class))).thenAnswer(inv -> inv.getArgument(0));

            // 1. User không hoạt động (LOCKED) -> DENIED
            memberUser.setStatus(UserStatus.LOCKED);
            CheckInResponse lockedUserRes = clockService.scanCheckIn(new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, null));
            assertThat(lockedUserRes.allowed()).isFalse();
            assertThat(lockedUserRes.denialReason()).contains("bị khóa");
            memberUser.setStatus(UserStatus.ACTIVE);

            // 2. Member bị khóa (SUSPENDED) -> DENIED
            member.setStatus(MemberStatus.SUSPENDED);
            CheckInResponse suspendedMemRes = clockService.scanCheckIn(new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, null));
            assertThat(suspendedMemRes.allowed()).isFalse();
            assertThat(suspendedMemRes.denialReason()).contains("SUSPENDED");
            member.setStatus(MemberStatus.ACTIVE);

            // 3. Membership chưa đến ngày hiệu lực -> DENIED rõ lý do
            Membership futureMs = new Membership();
            futureMs.setId(60L);
            futureMs.setMember(member);
            futureMs.setPackageName("Next Month VIP");
            futureMs.setStatus(MembershipStatus.ACTIVE);
            futureMs.setStartDate(expectedVnDate.plusDays(10));
            futureMs.setEndDate(expectedVnDate.plusDays(39));

            when(membershipRepository.findActiveByMemberId(10L, expectedVnDate)).thenReturn(List.of());
            when(membershipRepository.findUnexpiredActiveByMemberId(10L, expectedVnDate)).thenReturn(List.of(futureMs));

            CheckInResponse futureRes = clockService.scanCheckIn(new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, null));
            assertThat(futureRes.allowed()).isFalse();
            assertThat(futureRes.denialReason()).contains("chưa đến ngày bắt đầu hiệu lực");

            // 4. Membership bị hủy (không có gói ACTIVE hợp lệ) -> DENIED
            when(membershipRepository.findUnexpiredActiveByMemberId(10L, expectedVnDate)).thenReturn(List.of());
            CheckInResponse cancelledRes = clockService.scanCheckIn(new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, null));
            assertThat(cancelledRes.allowed()).isFalse();
            assertThat(cancelledRes.status()).isEqualTo("DENIED");

            // 5. Đã check-out nhưng quét lặp lại trong vòng 5 phút -> DENIED
            when(membershipRepository.findActiveByMemberId(10L, expectedVnDate)).thenReturn(List.of(activeMembership));
            when(checkInRepository.findOpenCheckInsByMemberId(10L)).thenReturn(List.of());
            when(checkInRepository.existsRecentSuccessfulCheckIn(10L, LocalDateTime.of(2026, 12, 5, 0, 5))).thenReturn(true);

            CheckInResponse dup5mRes = clockService.scanCheckIn(new CheckInScanRequest("GYM_QR:random-secret-token-123", CheckInMethod.QR, null));
            assertThat(dup5mRes.allowed()).isFalse();
            assertThat(dup5mRes.denialReason()).contains("5 phút");
        } finally {
            TimeZone.setDefault(originalTz);
        }
    }

    private void setPrincipal(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }
}
