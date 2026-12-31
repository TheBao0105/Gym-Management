package com.gymmanagement.service.membership;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.membership.CreateMembershipRequest;
import com.gymmanagement.dto.request.membership.RenewMembershipRequest;
import com.gymmanagement.dto.response.membership.MembershipResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.GymPackage;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.entity.membership.Membership;
import com.gymmanagement.entity.payment.Payment;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.repository.membership.MembershipRepository;
import com.gymmanagement.repository.membership.PackageRepository;
import com.gymmanagement.repository.payment.PaymentRepository;
import com.gymmanagement.scheduler.MembershipExpiryScheduler;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.service.training.ActivityService;
import com.gymmanagement.service.training.BookingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.TimeZone;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MembershipServiceTest {

    @Mock
    private MembershipRepository membershipRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private PackageRepository packageRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private UserRepository userRepository;

    @Mock private BookingService bookings;
    @Mock private ActivityService activity;
    @Spy private Clock clock = Clock.system(DEFAULT_APP_ZONE);

    @InjectMocks
    private MembershipService membershipService;

    private User adminUser;
    private User employeeUser;
    private User memberUser;
    private Member member;
    private GymPackage activePackage;
    private GymPackage inactivePackage;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setEmail("admin@apex.gym");
        adminUser.setPasswordHash("h");
        adminUser.setFullName("Admin");
        adminUser.setRole(Role.ADMIN);
        adminUser.setStatus(UserStatus.ACTIVE);

        employeeUser = new User();
        employeeUser.setId(2L);
        employeeUser.setEmail("emp@apex.gym");
        employeeUser.setPasswordHash("h");
        employeeUser.setFullName("Employee");
        employeeUser.setRole(Role.EMPLOYEE);
        employeeUser.setStatus(UserStatus.ACTIVE);

        memberUser = new User();
        memberUser.setId(3L);
        memberUser.setEmail("member@apex.gym");
        memberUser.setPasswordHash("h");
        memberUser.setFullName("Nguyễn Minh Tâm");
        memberUser.setRole(Role.MEMBER);
        memberUser.setStatus(UserStatus.ACTIVE);

        member = new Member();
        member.setId(10L);
        member.setUser(memberUser);
        member.setMemberCode("APX-8821");
        member.setStatus(MemberStatus.ACTIVE);

        activePackage = new GymPackage();
        activePackage.setCategory(PackageCategory.STANDARD);
        activePackage.setId(5L);
        activePackage.setCode("FIT-01M");
        activePackage.setName("Standard 1M");
        activePackage.setPrice(new BigDecimal("900000"));
        activePackage.setDurationDays(30);
        activePackage.setDurationMonths(1);
        activePackage.setStatus(PackageStatus.ACTIVE);

        inactivePackage = new GymPackage();
        inactivePackage.setId(6L);
        inactivePackage.setCode("OLD-01M");
        inactivePackage.setName("Old Package");
        inactivePackage.setPrice(new BigDecimal("700000"));
        inactivePackage.setDurationDays(30);
        inactivePackage.setDurationMonths(1);
        inactivePackage.setStatus(PackageStatus.INACTIVE);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Membership currentPass(long id, boolean ptOnly) {
        Membership pass = new Membership();
        pass.setId(id);
        pass.setMember(member);
        pass.setGymPackage(activePackage);
        pass.setStatus(MembershipStatus.ACTIVE);
        pass.setPtOnly(ptOnly);
        pass.setPtSessionsIncluded(5);
        pass.setDurationDays(30);
        pass.setPriceAtPurchase(new BigDecimal("900000"));
        LocalDate today = LocalDate.now(DEFAULT_APP_ZONE);
        pass.setStartDate(today.minusDays(10));
        pass.setEndDate(today.plusDays(19));
        return pass;
    }

    @Test
    void unexpiredPtPackBlocksAnyRegistrationEvenWhenAllSessionsAreUsed() {
        setPrincipal(adminUser);
        Membership pt = currentPass(51, true);
        activePackage.setCategory(PackageCategory.PT_ONLY);
        activePackage.setPtSessionsIncluded(5);
        when(memberRepository.findByIdWithUser(10L)).thenReturn(Optional.of(member));
        when(membershipRepository.findByIdWithDetails(51L)).thenReturn(Optional.of(pt));
        when(packageRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(activePackage));
        when(membershipRepository.findUnexpiredActiveByMemberId(10L, LocalDate.now(DEFAULT_APP_ZONE)))
                .thenReturn(List.of(pt));
        var request = new CreateMembershipRequest(10L, 5L, null);
        assertThatThrownBy(() -> membershipService.createMembership(request))
                .isInstanceOf(ConflictException.class).hasMessageContaining("đã có gói");
        assertThatThrownBy(() -> membershipService.renewMembership(51L, null))
                .isInstanceOf(ConflictException.class).hasMessageContaining("đã có gói");
        pt.setPtSessionsUsed(5);
        activePackage.setCategory(PackageCategory.STANDARD);
        assertThatThrownBy(() -> membershipService.createMembership(request))
                .isInstanceOf(ConflictException.class).hasMessageContaining("đã có gói");
    }

    @Test
    void futureRenewalBlocksAnotherRenewalAndImmediateUpgrade() {
        setPrincipal(adminUser);
        Membership active = currentPass(51, false);
        Membership next = currentPass(52, false);
        next.setStartDate(active.getEndDate().plusDays(1));
        next.setEndDate(next.getStartDate().plusDays(29));
        when(membershipRepository.findByIdWithDetails(51L)).thenReturn(Optional.of(active));
        when(packageRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(activePackage));
        when(membershipRepository.findUnexpiredActiveByMemberId(10L, LocalDate.now(DEFAULT_APP_ZONE)))
                .thenReturn(List.of(next));
        assertThatThrownBy(() -> membershipService.renewMembership(51L, null))
                .isInstanceOf(ConflictException.class).hasMessageContaining("đã có gói");
        assertThatThrownBy(() -> membershipService.upgradeMembership(51L, new RenewMembershipRequest(5L, null, BigDecimal.ONE)))
                .isInstanceOf(ConflictException.class).hasMessageContaining("nâng cấp");
    }

    @Test
    void freezeOnlyOnceForPassOfAtLeastNinetyDays() {
        setPrincipal(adminUser);
        Membership pass = currentPass(51, false);
        LocalDate end = pass.getEndDate();
        when(membershipRepository.findByIdForUpdate(51L)).thenReturn(Optional.of(pass));
        pass.setDurationDays(89);
        assertThatThrownBy(() -> membershipService.freeze(51L, 1)).isInstanceOf(ConflictException.class);
        pass.setDurationDays(90);
        assertThatThrownBy(() -> membershipService.freeze(51L, 31)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> membershipService.freeze(51L, 0)).isInstanceOf(ConflictException.class);
        var result = membershipService.freeze(51L, 30);
        assertThat(result.validForUse()).isFalse();
        assertThat(result.endDate()).isEqualTo(end.plusDays(30));
        assertThat(pass.isValidOn(result.frozenUntil())).isFalse();
        assertThat(pass.isValidOn(result.frozenUntil().plusDays(1))).isTrue();
        pass.setFrozenUntil(LocalDate.now(DEFAULT_APP_ZONE).minusDays(1));
        assertThatThrownBy(() -> membershipService.freeze(51L, 1)).isInstanceOf(ConflictException.class);
    }

    @Test
    void createMembershipCreatesPendingWithSnapshot() {
        setPrincipal(adminUser);
        when(memberRepository.findByIdWithUser(10L)).thenReturn(Optional.of(member));
        when(membershipRepository.existsByMemberIdAndStatus(10L, MembershipStatus.PENDING)).thenReturn(false);
        when(packageRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(activePackage));
        when(userRepository.findById(1L)).thenReturn(Optional.of(adminUser));
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> {
            Membership m = inv.getArgument(0);
            m.setId(100L);
            return m;
        });

        MembershipResponse res = membershipService.createMembership(new CreateMembershipRequest(10L, 5L, "Đăng ký mới"));

        assertThat(res.id()).isEqualTo(100L);
        assertThat(res.status()).isEqualTo(MembershipStatus.PENDING);
        assertThat(res.priceAtPurchase()).isEqualByComparingTo("900000");
        assertThat(res.durationDays()).isEqualTo(30);
        assertThat(res.startDate()).isNull();
    }

    @Test
    void legacyBasicCannotBeSoldAsANewContract() {
        setPrincipal(adminUser);
        activePackage.setCategory(PackageCategory.BASIC);
        activePackage.setPtSessionsIncluded(3);
        when(memberRepository.findByIdWithUser(10L)).thenReturn(Optional.of(member));
        when(packageRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(activePackage));
        assertThatThrownBy(() -> membershipService.createMembership(new CreateMembershipRequest(10L, 5L, null)))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("không còn mở bán");
    }

    @Test
    void createMembershipRejectsInactivePackage() {
        setPrincipal(adminUser);
        when(memberRepository.findByIdWithUser(10L)).thenReturn(Optional.of(member));
        when(membershipRepository.existsByMemberIdAndStatus(10L, MembershipStatus.PENDING)).thenReturn(false);
        when(packageRepository.findByIdAndDeletedFalse(6L)).thenReturn(Optional.of(inactivePackage));

        assertThatThrownBy(() -> membershipService.createMembership(new CreateMembershipRequest(10L, 6L, null)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createMembershipRejectsDuplicatePending() {
        setPrincipal(adminUser);
        when(memberRepository.findByIdWithUser(10L)).thenReturn(Optional.of(member));
        when(membershipRepository.existsByMemberIdAndStatus(10L, MembershipStatus.PENDING)).thenReturn(true);

        assertThatThrownBy(() -> membershipService.createMembership(new CreateMembershipRequest(10L, 5L, null)))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void memberCannotCreateMembershipForOtherMember() {
        setPrincipal(memberUser);
        when(memberRepository.findByUserIdWithUser(3L)).thenReturn(Optional.of(member));

        assertThatThrownBy(() -> membershipService.createMembership(new CreateMembershipRequest(99L, 5L, null)))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void cannotActivatePendingRenewalUntilCurrentPassEnds() {
        LocalDate oldEnd = LocalDate.now().plusDays(10);
        Membership oldM = new Membership();
        oldM.setId(50L);
        oldM.setMember(member);
        oldM.setGymPackage(activePackage);
        oldM.setStatus(MembershipStatus.ACTIVE);
        oldM.setStartDate(LocalDate.now().minusDays(20));
        oldM.setEndDate(oldEnd);

        Membership renewed = new Membership();
        renewed.setId(51L);
        renewed.setMember(member);
        renewed.setGymPackage(activePackage);
        renewed.setDurationDays(30);
        renewed.setStatus(MembershipStatus.PENDING);
        renewed.setRenewedFrom(oldM);

        when(membershipRepository.findByIdForUpdate(51L)).thenReturn(Optional.of(renewed));
        when(membershipRepository.findUnexpiredActiveByMemberId(eq(10L), any())).thenReturn(List.of(oldM));

        assertThatThrownBy(() -> membershipService.activateMembership(51L)).isInstanceOf(ConflictException.class);
        assertThat(renewed.getStatus()).isEqualTo(MembershipStatus.PENDING);
        assertThat(renewed.getStartDate()).isNull();
        assertThat(oldM.getEndDate()).isEqualTo(oldEnd);
    }

    @Test
    void renewMembershipCreatesPendingChildKeepingLegacyBasicRights() {
        activePackage.setCategory(PackageCategory.BASIC);
        activePackage.setPtSessionsIncluded(3);
        setPrincipal(memberUser);
        Membership activeM = new Membership();
        activeM.setId(50L);
        activeM.setMember(member);
        activeM.setGymPackage(activePackage);
        activeM.setStatus(MembershipStatus.EXPIRED);
        activeM.setStartDate(LocalDate.now().minusDays(30));
        activeM.setEndDate(LocalDate.now().minusDays(1));

        when(membershipRepository.findByIdWithDetails(50L)).thenReturn(Optional.of(activeM));
        when(membershipRepository.existsByMemberIdAndStatus(10L, MembershipStatus.PENDING)).thenReturn(false);
        when(packageRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(activePackage));
        when(userRepository.findById(3L)).thenReturn(Optional.of(memberUser));
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> {
            Membership m = inv.getArgument(0);
            m.setId(51L);
            return m;
        });

        MembershipResponse res = membershipService.renewMembership(50L, new RenewMembershipRequest(null, "Gia hạn"));

        assertThat(res.renewedFromId()).isEqualTo(50L);
        assertThat(res.accessCategory()).isEqualTo(PackageCategory.BASIC);
        assertThat(res.ptSessionsIncluded()).isEqualTo(3);
        assertThat(res.status()).isEqualTo(MembershipStatus.PENDING);
    }

    @Test
    void onlyAdminCanApproveRequestedCancellationWithoutChangingPaidReceipts() {
        Membership pass = currentPass(51, false);
        when(membershipRepository.findByIdForUpdate(51L)).thenReturn(Optional.of(pass));
        setPrincipal(adminUser);
        assertThatThrownBy(() -> membershipService.cancelMembership(51L, null)).isInstanceOf(ConflictException.class);

        setPrincipal(memberUser);
        membershipService.requestCancellation(51L, new CancelRequest("Chuyển nơi ở"));
        setPrincipal(employeeUser);
        assertThatThrownBy(() -> membershipService.cancelMembership(51L, null)).isInstanceOf(ForbiddenException.class);
        assertThat(pass.getStatus()).isEqualTo(MembershipStatus.ACTIVE);

        setPrincipal(adminUser);
        when(membershipRepository.save(pass)).thenReturn(pass);
        var result = membershipService.cancelMembership(51L, null);
        assertThat(result.status()).isEqualTo(MembershipStatus.CANCELLED);
        assertThat(result.cancelReason()).isEqualTo("Chuyển nơi ở");
        verify(bookings).releaseForCancelledPass(eq(pass), any());
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void memberCannotCancelActiveMembership() {
        setPrincipal(memberUser);
        Membership activeM = new Membership();
        activeM.setId(50L);
        activeM.setMember(member);
        activeM.setGymPackage(activePackage);
        activeM.setStatus(MembershipStatus.ACTIVE);

        when(membershipRepository.findByIdForUpdate(50L)).thenReturn(Optional.of(activeM));

        assertThatThrownBy(() -> membershipService.cancelMembership(50L, new CancelRequest("Đổi ý")))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void membershipRequiresActiveStatusAndIncludesBothBoundaryDates() {
        var pass = new Membership();
        var start = LocalDate.of(2026, 1, 1);
        var end = start.plusDays(29);
        pass.setStartDate(start);
        pass.setEndDate(end);
        pass.setStatus(MembershipStatus.ACTIVE);
        assertThat(pass.isValidOn(start)).isTrue();
        assertThat(pass.isValidOn(end)).isTrue();
        assertThat(pass.isValidOn(start.minusDays(1))).isFalse();
        assertThat(pass.isValidOn(end.plusDays(1))).isFalse();
        pass.setStatus(MembershipStatus.CANCELLED);
        assertThat(pass.isValidOn(start)).isFalse();
    }

    @Test
    void createMembershipRejectsWhenActiveMembershipAlreadyExists() {
        setPrincipal(adminUser);
        LocalDate today = LocalDate.now(DEFAULT_APP_ZONE);
        Membership existingActive = new Membership();
        existingActive.setId(50L);
        existingActive.setMember(member);
        existingActive.setStatus(MembershipStatus.ACTIVE);
        existingActive.setStartDate(today.minusDays(5));
        existingActive.setEndDate(today.plusDays(25));

        when(memberRepository.findByIdWithUser(10L)).thenReturn(Optional.of(member));
        when(memberRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(member));
        when(membershipRepository.existsByMemberIdAndStatus(10L, MembershipStatus.PENDING)).thenReturn(false);
        when(membershipRepository.findUnexpiredActiveByMemberId(10L, today))
                .thenReturn(List.of(existingActive));
        when(packageRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(activePackage));

        assertThatThrownBy(() -> membershipService.createMembership(new CreateMembershipRequest(10L, 5L, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("đã có gói");
    }

    @Test
    void cancelPendingMembershipAlsoFailsLinkedPendingPayments() {
        setPrincipal(memberUser);
        Membership pendingM = new Membership();
        pendingM.setId(60L);
        pendingM.setMember(member);
        pendingM.setGymPackage(activePackage);
        pendingM.setPackageName(activePackage.getName());
        pendingM.setStatus(MembershipStatus.PENDING);

        Payment pendingQrPay = new Payment();
        pendingQrPay.setId(200L);
        pendingQrPay.setMembership(pendingM);
        pendingQrPay.setMember(member);
        pendingQrPay.setStatus(PaymentStatus.PENDING);
        pendingQrPay.setMethod(PaymentMethod.VIETQR);

        when(membershipRepository.findByIdForUpdate(60L)).thenReturn(Optional.of(pendingM));
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentRepository.findByMembershipIdAndStatusForUpdate(60L, PaymentStatus.PENDING))
                .thenReturn(List.of(pendingQrPay));

        MembershipResponse res = membershipService.cancelMembership(60L, new CancelRequest("Không mua nữa"));

        assertThat(res.status()).isEqualTo(MembershipStatus.CANCELLED);
        assertThat(pendingQrPay.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(pendingQrPay.getFailureReason()).contains("đã bị hủy");

        InOrder lockOrder = inOrder(membershipRepository, paymentRepository);
        lockOrder.verify(membershipRepository).findByIdForUpdate(60L);
        lockOrder.verify(paymentRepository).findByMembershipIdAndStatusForUpdate(60L, PaymentStatus.PENDING);
    }

    @Test
    void cancelMembershipRejectsOverdueActiveMembershipEvenWhenDbStatusStillActive() {
        LocalDate todayIct = LocalDate.of(2026, 12, 5);
        Clock fixedIctClock = Clock.fixed(
                Instant.parse("2026-12-05T02:00:00Z"),
                ZoneId.of("Asia/Ho_Chi_Minh")
        );
        MembershipService fixedService = new MembershipService(
                membershipRepository, memberRepository, packageRepository, paymentRepository, userRepository, fixedIctClock, bookings, activity
        );

        Membership overdueActive = new Membership();
        overdueActive.setId(70L);
        overdueActive.setMember(member);
        overdueActive.setGymPackage(activePackage);
        overdueActive.setPackageName(activePackage.getName());
        overdueActive.setStatus(MembershipStatus.ACTIVE);
        overdueActive.setStartDate(todayIct.minusDays(30));
        overdueActive.setEndDate(todayIct.minusDays(1));

        when(membershipRepository.findByIdForUpdate(70L)).thenReturn(Optional.of(overdueActive));

        // Cả ADMIN và EMPLOYEE đều bị chặn hủy gói thực tế đã quá endDate
        setPrincipal(adminUser);
        assertThatThrownBy(() -> fixedService.cancelMembership(70L, new CancelRequest("Hủy nhầm gói hết hạn")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("hết hạn");

        setPrincipal(employeeUser);
        assertThatThrownBy(() -> fixedService.cancelMembership(70L, new CancelRequest("Hủy nhầm gói hết hạn")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("hết hạn");

        Membership validActive = new Membership();
        validActive.setId(71L);
        validActive.setMember(member);
        validActive.setGymPackage(activePackage);
        validActive.setPackageName(activePackage.getName());
        validActive.setStatus(MembershipStatus.ACTIVE);
        validActive.setStartDate(todayIct.minusDays(5));
        validActive.setEndDate(todayIct);

        when(membershipRepository.findByIdForUpdate(71L)).thenReturn(Optional.of(validActive));
        validActive.setCancellationRequestedAt(todayIct.atStartOfDay());
        assertThatThrownBy(() -> fixedService.cancelMembership(71L, new CancelRequest("Hủy theo yêu cầu")))
                .isInstanceOf(ForbiddenException.class);
        assertThat(validActive.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
    }

    @Test
    void fixedClockAt0005VietnamWhenJvmRunsInUtcUsesVietnamDateNotUtcDate() {
        TimeZone originalDefault = TimeZone.getDefault();
        try {
            // Giả lập server/container chạy ở UTC: 2026-12-04T17:05:00Z chính là 2026-12-05T00:05:00+07:00 (giờ VN)
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            ZoneId vnZone = ZoneId.of("Asia/Ho_Chi_Minh");
            Clock vn0005Clock = Clock.fixed(Instant.parse("2026-12-04T17:05:00Z"), vnZone);
            LocalDate expectedVnDate = LocalDate.of(2026, 12, 5);

            MembershipService vnService = new MembershipService(
                    membershipRepository, memberRepository, packageRepository, paymentRepository, userRepository, vn0005Clock, bookings, activity
            );

            when(membershipRepository.expireOverdueMemberships(eq(expectedVnDate), eq(LocalDateTime.of(2026, 12, 5, 0, 5))))
                    .thenReturn(2);
            int expired = vnService.expireOverdueMemberships();
            assertThat(expired).isEqualTo(2);

            Membership pending = new Membership();
            pending.setId(80L);
            pending.setMember(member);
            pending.setGymPackage(activePackage);
            pending.setPackageName(activePackage.getName());
            pending.setDurationDays(30);
            pending.setDurationMonths(1);
            pending.setPriceAtPurchase(activePackage.getPrice());
            pending.setStatus(MembershipStatus.PENDING);

            when(membershipRepository.findByIdForUpdate(80L)).thenReturn(Optional.of(pending));
            when(membershipRepository.findUnexpiredActiveByMemberId(10L, expectedVnDate)).thenReturn(List.of());
            when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> inv.getArgument(0));

            Membership activated = vnService.activateMembership(80L);
            assertThat(activated.getStartDate()).isEqualTo(expectedVnDate);
            assertThat(activated.getEndDate()).isEqualTo(expectedVnDate.plusDays(29));

            // Membership có endDate = 2026-12-04 tại 00:05 ngày 2026-12-05 giờ VN phải có validForUse = false
            Membership endedYesterdayVn = new Membership();
            endedYesterdayVn.setId(81L);
            endedYesterdayVn.setMember(member);
            endedYesterdayVn.setGymPackage(activePackage);
            endedYesterdayVn.setPackageName(activePackage.getName());
            endedYesterdayVn.setStatus(MembershipStatus.ACTIVE);
            endedYesterdayVn.setStartDate(LocalDate.of(2026, 11, 5));
            endedYesterdayVn.setEndDate(LocalDate.of(2026, 12, 4));

            setPrincipal(memberUser);
            when(membershipRepository.findByIdWithDetails(81L)).thenReturn(Optional.of(endedYesterdayVn));
            MembershipResponse resp = vnService.getMembershipById(81L);
            assertThat(resp.validForUse()).isFalse();
        } finally {
            TimeZone.setDefault(originalDefault);
        }
    }

    @Test
    void startupExpiryCatchUpRunsSafelyAndDoesNotFailStartupOnException() {
        MembershipService mockSvc = mock(MembershipService.class);
        ActivityService activity = mock(ActivityService.class);
        MembershipExpiryScheduler scheduler = new MembershipExpiryScheduler(mockSvc, activity);

        when(mockSvc.expireOverdueMemberships()).thenReturn(3);
        assertThatCode(scheduler::expireOverdueMembershipsOnStartup).doesNotThrowAnyException();
        verify(mockSvc).expireOverdueMemberships();
        scheduler.expireOverdueMemberships();
        verify(activity).changed();

        doThrow(new RuntimeException("Simulated transient DB failure")).when(mockSvc).expireOverdueMemberships();
        assertThatCode(scheduler::expireOverdueMembershipsOnStartup).doesNotThrowAnyException();
    }

    private void setPrincipal(User user) {
        CustomUserDetails details = new CustomUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
    }
}
