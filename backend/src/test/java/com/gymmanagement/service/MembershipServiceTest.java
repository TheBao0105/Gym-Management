package com.gymmanagement.service;

import com.gymmanagement.dto.request.CancelMembershipRequest;
import com.gymmanagement.dto.request.CreateMembershipRequest;
import com.gymmanagement.dto.request.RenewMembershipRequest;
import com.gymmanagement.dto.response.MembershipResponse;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.Membership;
import com.gymmanagement.entity.Payment;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.*;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.PackageRepository;
import com.gymmanagement.repository.PaymentRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.scheduler.MembershipExpiryScheduler;
import com.gymmanagement.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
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
    void activateRenewedMembershipExtendsFromOldEndDate() {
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
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> inv.getArgument(0));

        Membership activated = membershipService.activateMembership(51L);

        assertThat(activated.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(activated.getStartDate()).isEqualTo(oldEnd.plusDays(1));
        assertThat(activated.getEndDate()).isEqualTo(oldEnd.plusDays(30));
    }

    @Test
    void renewMembershipCreatesPendingChild() {
        setPrincipal(memberUser);
        Membership activeM = new Membership();
        activeM.setId(50L);
        activeM.setMember(member);
        activeM.setGymPackage(activePackage);
        activeM.setStatus(MembershipStatus.ACTIVE);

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
        assertThat(res.status()).isEqualTo(MembershipStatus.PENDING);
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

        assertThatThrownBy(() -> membershipService.cancelMembership(50L, new CancelMembershipRequest("Đổi ý")))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void hasValidMembershipChecksActiveList() {
        LocalDate today = LocalDate.now(MembershipService.DEFAULT_APP_ZONE);
        when(membershipRepository.findActiveByMemberId(10L, today)).thenReturn(List.of(new Membership()));
        assertThat(membershipService.hasValidMembership(10L)).isTrue();

        when(membershipRepository.findActiveByMemberId(10L, today)).thenReturn(List.of());
        assertThat(membershipService.hasValidMembership(10L)).isFalse();
    }

    @Test
    void createMembershipRejectsWhenActiveMembershipAlreadyExists() {
        setPrincipal(adminUser);
        LocalDate today = LocalDate.now(MembershipService.DEFAULT_APP_ZONE);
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

        assertThatThrownBy(() -> membershipService.createMembership(new CreateMembershipRequest(10L, 5L, null)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("gia hạn");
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
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        MembershipResponse res = membershipService.cancelMembership(60L, new CancelMembershipRequest("Không mua nữa"));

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
                membershipRepository, memberRepository, packageRepository, paymentRepository, userRepository, fixedIctClock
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
        assertThatThrownBy(() -> fixedService.cancelMembership(70L, new CancelMembershipRequest("Hủy nhầm gói hết hạn")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("hết hạn");

        setPrincipal(employeeUser);
        assertThatThrownBy(() -> fixedService.cancelMembership(70L, new CancelMembershipRequest("Hủy nhầm gói hết hạn")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("hết hạn");

        // Ngược lại, EMPLOYEE vẫn được phép hủy gói ACTIVE còn hiệu lực bình thường
        Membership validActive = new Membership();
        validActive.setId(71L);
        validActive.setMember(member);
        validActive.setGymPackage(activePackage);
        validActive.setPackageName(activePackage.getName());
        validActive.setStatus(MembershipStatus.ACTIVE);
        validActive.setStartDate(todayIct.minusDays(5));
        validActive.setEndDate(todayIct);

        when(membershipRepository.findByIdForUpdate(71L)).thenReturn(Optional.of(validActive));
        when(paymentRepository.findByMembershipIdAndStatusForUpdate(71L, PaymentStatus.PENDING)).thenReturn(List.of());
        when(membershipRepository.save(any(Membership.class))).thenAnswer(inv -> inv.getArgument(0));

        MembershipResponse empCancelRes = fixedService.cancelMembership(71L, new CancelMembershipRequest("Hủy theo yêu cầu"));
        assertThat(empCancelRes.status()).isEqualTo(MembershipStatus.CANCELLED);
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
                    membershipRepository, memberRepository, packageRepository, paymentRepository, userRepository, vn0005Clock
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

            MembershipResponse resp = MembershipResponse.from(endedYesterdayVn, vn0005Clock);
            assertThat(resp.validForUse()).isFalse();
        } finally {
            TimeZone.setDefault(originalDefault);
        }
    }

    @Test
    void startupExpiryCatchUpRunsSafelyAndDoesNotFailStartupOnException() {
        MembershipService mockSvc = mock(MembershipService.class);
        MembershipExpiryScheduler scheduler = new MembershipExpiryScheduler(mockSvc);

        when(mockSvc.expireOverdueMemberships()).thenReturn(3);
        assertThatCode(scheduler::expireOverdueMembershipsOnStartup).doesNotThrowAnyException();
        verify(mockSvc).expireOverdueMemberships();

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
