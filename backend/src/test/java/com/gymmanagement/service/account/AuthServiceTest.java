package com.gymmanagement.service.account;

import com.gymmanagement.dto.request.account.ChangePasswordRequest;
import com.gymmanagement.dto.request.account.LoginRequest;
import com.gymmanagement.dto.request.account.RefreshTokenRequest;
import com.gymmanagement.dto.request.account.RegisterRequest;
import com.gymmanagement.dto.response.account.AuthResponse;
import com.gymmanagement.entity.account.RefreshToken;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.exception.UnauthorizedException;
import com.gymmanagement.repository.account.RefreshTokenRepository;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtProperties;
import com.gymmanagement.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private UserRepository userRepository;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtTokenProvider jwtTokenProvider;
    @Mock
    private JwtProperties jwtProperties;

    @Mock private org.springframework.jdbc.core.JdbcTemplate db;
    @InjectMocks
    private AuthService authService;

    private User memberUser;

    @BeforeEach
    void setUp() {
        memberUser = new User();
        memberUser.setId(10L);
        memberUser.setEmail("member@apex.gym");
        memberUser.setPasswordHash("encoded-hash");
        memberUser.setFullName("Nguyen Van A");
        memberUser.setPhone("0987654321");
        memberUser.setRole(Role.MEMBER);
        memberUser.setStatus(UserStatus.ACTIVE);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void loginSuccessIssuesAccessAndRefreshToken() {
        CustomUserDetails details = new CustomUserDetails(memberUser);
        Authentication auth = new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
        when(authenticationManager.authenticate(any())).thenReturn(auth);
        when(userRepository.findById(10L)).thenReturn(Optional.of(memberUser));
        when(jwtTokenProvider.generateAccessToken(details)).thenReturn("access-jwt");
        when(jwtTokenProvider.getAccessTokenExpirationSeconds()).thenReturn(900L);
        when(jwtProperties.refreshTokenExpiration()).thenReturn(Duration.ofDays(7));
        when(memberRepository.findByUserId(10L)).thenReturn(Optional.empty());

        AuthResponse response = authService.login(new LoginRequest("member@apex.gym", "secret123"));

        assertThat(response.accessToken()).isEqualTo("access-jwt");
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.user().email()).isEqualTo("member@apex.gym");
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void loginFailsOnBadCredentials() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(new LoginRequest("member@apex.gym", "wrong")))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void registerCreatesMemberAndIssuesTokens() {
        when(userRepository.existsByEmailIgnoreCase("new@apex.gym")).thenReturn(false);
        when(userRepository.existsByPhone("0911223344")).thenReturn(false);
        when(passwordEncoder.encode("pass123")).thenReturn("hashed");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(20L);
            return u;
        });
        when(memberRepository.existsByMemberCode(anyString())).thenReturn(false);
        when(memberRepository.existsByCheckinToken(anyString())).thenReturn(false);
        when(jwtTokenProvider.generateAccessToken(any())).thenReturn("jwt-new");
        when(jwtTokenProvider.getAccessTokenExpirationSeconds()).thenReturn(900L);
        when(jwtProperties.refreshTokenExpiration()).thenReturn(Duration.ofDays(7));
        when(memberRepository.findByUserId(20L)).thenReturn(Optional.empty());

        AuthResponse response = authService.register(new RegisterRequest("Tran B", "new@apex.gym", "0911223344", "pass123"));

        assertThat(response.accessToken()).isEqualTo("jwt-new");
        assertThat(response.user().role()).isEqualTo(Role.MEMBER);
        verify(memberRepository).save(any(Member.class));
    }

    @Test
    void registerThrowsConflictWhenEmailExists() {
        when(userRepository.existsByEmailIgnoreCase("member@apex.gym")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(new RegisterRequest("A", "member@apex.gym", "0911223344", "pass123")))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void refreshRevokesOldTokenAndRejectsLockedUser() {
        RefreshToken token = new RefreshToken();
        token.setUser(memberUser);
        token.setTokenHash("hash");
        token.setExpiresAt(LocalDateTime.now().plusDays(1));
        memberUser.setStatus(UserStatus.LOCKED);

        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.of(token));

        assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest("raw-token")))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void refreshRejectsRevokedToken() {
        RefreshToken token = new RefreshToken();
        token.setUser(memberUser);
        token.setExpiresAt(LocalDateTime.now().plusDays(1));
        token.setRevokedAt(LocalDateTime.now().minusMinutes(5));

        when(refreshTokenRepository.findByTokenHash(anyString())).thenReturn(Optional.of(token));

        assertThatThrownBy(() -> authService.refresh(new RefreshTokenRequest("raw-token")))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void changePasswordThrowsWhenCurrentPasswordWrong() {
        CustomUserDetails details = new CustomUserDetails(memberUser);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities())
        );
        when(userRepository.lockUser(10L)).thenReturn(Optional.of(memberUser));
        when(passwordEncoder.matches("wrong", "encoded-hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.changePassword(new ChangePasswordRequest("wrong", "newPass123")))
                .isInstanceOf(BadRequestException.class);
    }
}
