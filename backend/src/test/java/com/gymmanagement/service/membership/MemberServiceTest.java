package com.gymmanagement.service.membership;

import com.gymmanagement.dto.request.membership.CreateMemberRequest;
import com.gymmanagement.dto.request.membership.UpdateMemberRequest;
import com.gymmanagement.dto.request.membership.UpdateMemberStatusRequest;
import com.gymmanagement.dto.response.membership.MemberQrResponse;
import com.gymmanagement.dto.response.membership.MemberResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.enums.account.Gender;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.RefreshTokenRepository;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    @Mock
    private MemberRepository memberRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @Spy private QrCodeService qrCodeService = new QrCodeService();
    @Spy private Clock clock = Clock.system(DEFAULT_APP_ZONE);

    @InjectMocks
    private MemberService memberService;

    private User adminUser;
    private User memberUser;
    private Member member;

    @BeforeEach
    void setUp() {
        adminUser = new User();
        adminUser.setId(1L);
        adminUser.setEmail("admin@apex.gym");
        adminUser.setPasswordHash("hash");
        adminUser.setFullName("Admin");
        adminUser.setRole(Role.ADMIN);
        adminUser.setStatus(UserStatus.ACTIVE);

        memberUser = new User();
        memberUser.setId(3L);
        memberUser.setEmail("minhtam@apex.gym");
        memberUser.setPasswordHash("hash3");
        memberUser.setFullName("Nguyễn Minh Tâm");
        memberUser.setPhone("0987654321");
        memberUser.setRole(Role.MEMBER);
        memberUser.setStatus(UserStatus.ACTIVE);

        member = new Member();
        member.setId(20L);
        member.setUser(memberUser);
        member.setMemberCode("APX-8821");
        member.setGender(Gender.MALE);
        member.setJoinDate(LocalDate.of(2025, 3, 1));
        member.setStatus(MemberStatus.ACTIVE);
        member.setCheckinToken("token-xyz");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createMemberWithNewUserSuccess() {
        when(memberRepository.existsByMemberCodeIgnoreCase("APX-1001")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("new.member@apex.gym")).thenReturn(false);
        when(userRepository.existsByPhone("0911223344")).thenReturn(false);
        when(passwordEncoder.encode("Mem@123")).thenReturn("bcrypt");
        when(memberRepository.existsByCheckinToken(anyString())).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(55L);
            return u;
        });
        when(memberRepository.save(any(Member.class))).thenAnswer(inv -> {
            Member m = inv.getArgument(0);
            m.setId(77L);
            return m;
        });

        MemberResponse res = memberService.createMember(new CreateMemberRequest(
                null, "Trần Hoàng Nam", "new.member@apex.gym", "0911223344", "Mem@123",
                "apx-1001", Gender.MALE, LocalDate.of(1999, 1, 15), "Q7, TP.HCM",
                "Người thân", "0909888777", new BigDecimal("175.0"), new BigDecimal("70.5"),
                LocalDate.now(), "Hội viên mới"
        ));

        assertThat(res.id()).isEqualTo(77L);
        assertThat(res.memberCode()).isEqualTo("APX-1001");
        assertThat(res.account().role()).isEqualTo(Role.MEMBER);
    }

    @Test
    void createMemberThrowsWhenEmailDuplicate() {
        when(memberRepository.existsByMemberCodeIgnoreCase("APX-1001")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("minhtam@apex.gym")).thenReturn(true);

        assertThatThrownBy(() -> memberService.createMember(new CreateMemberRequest(
                null, "Tâm", "minhtam@apex.gym", "0911223344", "Mem@123",
                "APX-1001", null, null, null, null, null, null, null, null, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void createMemberThrowsWhenPhoneDuplicate() {
        when(memberRepository.existsByMemberCodeIgnoreCase("APX-1001")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("other@apex.gym")).thenReturn(false);
        when(userRepository.existsByPhone("0987654321")).thenReturn(true);

        assertThatThrownBy(() -> memberService.createMember(new CreateMemberRequest(
                null, "Other", "other@apex.gym", "0987654321", "Mem@123",
                "APX-1001", null, null, null, null, null, null, null, null, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void createMemberThrowsWhenMemberCodeDuplicate() {
        when(memberRepository.existsByMemberCodeIgnoreCase("APX-8821")).thenReturn(true);

        assertThatThrownBy(() -> memberService.createMember(new CreateMemberRequest(
                null, "Other", "other@apex.gym", "0911223344", "Mem@123",
                "APX-8821", null, null, null, null, null, null, null, null, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void createMemberThrowsWhenLinkedUserNotFound() {
        when(memberRepository.existsByMemberCodeIgnoreCase("APX-1001")).thenReturn(false);
        when(userRepository.lockUser(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.createMember(new CreateMemberRequest(
                404L, null, null, null, null, "APX-1001",
                null, null, null, null, null, null, null, null, null
        ))).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createMemberThrowsWhenLinkedUserNotMemberRole() {
        when(memberRepository.existsByMemberCodeIgnoreCase("APX-1001")).thenReturn(false);
        when(userRepository.lockUser(1L)).thenReturn(Optional.of(adminUser));

        assertThatThrownBy(() -> memberService.createMember(new CreateMemberRequest(
                1L, null, null, null, null, "APX-1001",
                null, null, null, null, null, null, null, null, null
        ))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void createMemberThrowsWhenLinkedUserAlreadyHasProfile() {
        when(memberRepository.existsByMemberCodeIgnoreCase("APX-1001")).thenReturn(false);
        when(userRepository.lockUser(3L)).thenReturn(Optional.of(memberUser));
        when(memberRepository.existsByUserId(3L)).thenReturn(true);

        assertThatThrownBy(() -> memberService.createMember(new CreateMemberRequest(
                3L, null, null, null, null, "APX-1001",
                null, null, null, null, null, null, null, null, null
        ))).isInstanceOf(ConflictException.class);
    }

    @Test
    void updateMemberSuccess() {
        when(memberRepository.findByIdWithUser(20L)).thenReturn(Optional.of(member));
        when(userRepository.existsByPhoneAndIdNot("0933445566", 3L)).thenReturn(false);
        when(memberRepository.save(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));
        when(memberRepository.countActiveMemberships(eq(20L), any(LocalDate.class))).thenReturn(1L);
        when(memberRepository.countTotalMemberships(20L)).thenReturn(2L);

        MemberResponse res = memberService.updateMember(20L, new UpdateMemberRequest(
                "Nguyễn Minh Tâm Updated", "0933445566", Gender.MALE,
                LocalDate.of(1998, 5, 10), "Quận 2, TP.HCM",
                "Mẹ", "0909111222", new BigDecimal("176.0"), new BigDecimal("72.0"), "VIP"
        ));

        assertThat(res.fullName()).isEqualTo("Nguyễn Minh Tâm Updated");
        assertThat(res.address()).isEqualTo("Quận 2, TP.HCM");
        assertThat(res.hasActiveMembership()).isTrue();
        assertThat(res.totalMemberships()).isEqualTo(2L);
    }

    @Test
    void getMemberByIdThrowsWhenNotFound() {
        when(memberRepository.findByIdWithUser(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.getMemberById(999L))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void oldMemberProfileCannotLockAnotherRole() {
        memberUser.setRole(Role.ADMIN);
        when(memberRepository.findByIdWithUser(20L)).thenReturn(Optional.of(member));
        assertThatThrownBy(() -> memberService.updateMemberStatus(20L,
                new UpdateMemberStatusRequest(MemberStatus.SUSPENDED, true)))
                .isInstanceOf(ConflictException.class);
        assertThat(memberUser.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void futurePaidMembershipAlsoPreventsDeactivation() {
        when(memberRepository.findByIdWithUser(20L)).thenReturn(Optional.of(member));
        when(memberRepository.hasScheduledMembership(eq(20L), any(LocalDate.class))).thenReturn(true);
        assertThatThrownBy(() -> memberService.updateMemberStatus(20L,
                new UpdateMemberStatusRequest(MemberStatus.INACTIVE, false))).isInstanceOf(ConflictException.class);
        assertThat(member.getStatus()).isEqualTo(MemberStatus.ACTIVE);
    }

    @Test
    void updateMemberStatusInactiveThrowsWhenActiveMembershipExists() {
        when(memberRepository.findByIdWithUser(20L)).thenReturn(Optional.of(member));
        when(memberRepository.countActiveMemberships(eq(20L), any(LocalDate.class))).thenReturn(1L);

        assertThatThrownBy(() -> memberService.updateMemberStatus(20L, new UpdateMemberStatusRequest(
                MemberStatus.INACTIVE, null
        ))).isInstanceOf(ConflictException.class);
    }

    @ParameterizedTest
    @CsvSource({"SUSPENDED,true", "SUSPENDED,", "INACTIVE,true"})
    void locksLinkedUserAndRevokesTokensWhenRequired(MemberStatus status, Boolean lockAccount) {
        CustomUserDetails details = new CustomUserDetails(adminUser);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
        when(memberRepository.findByIdWithUser(20L)).thenReturn(Optional.of(member));
        when(memberRepository.countActiveMemberships(eq(20L), any(LocalDate.class)))
                .thenReturn(status == MemberStatus.SUSPENDED ? 1L : 0L);
        when(memberRepository.countTotalMemberships(20L)).thenReturn(1L);
        when(memberRepository.save(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

        MemberResponse res = memberService.updateMemberStatus(20L, new UpdateMemberStatusRequest(
                status, lockAccount
        ));

        assertThat(res.status()).isEqualTo(status);
        assertThat(memberUser.getStatus()).isEqualTo(UserStatus.LOCKED);
        verify(userRepository).save(memberUser);
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(3L), any(LocalDateTime.class));
    }

    @ParameterizedTest
    @CsvSource({"SUSPENDED,false", "INACTIVE,false", "INACTIVE,"})
    void leavesLinkedUserUnchangedWithoutALockRequest(MemberStatus status, Boolean lockAccount) {
        when(memberRepository.findByIdWithUser(20L)).thenReturn(Optional.of(member));
        when(memberRepository.save(member)).thenReturn(member);

        MemberResponse result = memberService.updateMemberStatus(20L, new UpdateMemberStatusRequest(status, lockAccount));

        assertThat(result.status()).isEqualTo(status);
        assertThat(memberUser.getStatus()).isEqualTo(UserStatus.ACTIVE);
        verifyNoInteractions(userRepository, refreshTokenRepository);
    }

    @Test
    void generateMemberQrRotatesUniqueCheckinTokenAndReturnsQrImage() {
        when(memberRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(member));
        when(memberRepository.existsByCheckinToken(anyString())).thenReturn(false);
        when(memberRepository.save(any(Member.class))).thenAnswer(inv -> inv.getArgument(0));

        MemberQrResponse qr = memberService.generateMemberQr(20L);

        assertThat(qr.memberId()).isEqualTo(20L);
        assertThat(qr.memberCode()).isEqualTo("APX-8821");
        assertThat(qr.checkinToken()).isNotBlank().isNotEqualTo("token-xyz");
        assertThat(qr.qrPayload()).isEqualTo("GYM_QR:" + qr.checkinToken());
        assertThat(qr.qrImageBase64()).startsWith("data:image/png;base64,");
        assertThat(member.getCheckinToken()).isEqualTo(qr.checkinToken());
    }
}
