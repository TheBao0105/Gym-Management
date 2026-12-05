package com.gymmanagement.service;

import com.gymmanagement.dto.request.ChangePasswordRequest;
import com.gymmanagement.dto.request.LoginRequest;
import com.gymmanagement.dto.request.RefreshTokenRequest;
import com.gymmanagement.dto.request.RegisterRequest;
import com.gymmanagement.dto.response.AuthResponse;
import com.gymmanagement.dto.response.UserSummaryResponse;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.RefreshToken;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.exception.UnauthorizedException;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.RefreshTokenRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.JwtProperties;
import com.gymmanagement.security.JwtTokenProvider;
import com.gymmanagement.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final MemberRepository memberRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final JwtProperties jwtProperties;

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
        );

        CustomUserDetails principal = (CustomUserDetails) authentication.getPrincipal();
        User user = userRepository.findById(principal.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));

        user.setLastLoginAt(LocalDateTime.now());
        userRepository.save(user);

        return issueTokens(user, principal);
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = request.phone().trim();

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Email này đã được đăng ký");
        }
        if (userRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException("Số điện thoại này đã được đăng ký");
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setPhone(normalizedPhone);
        user.setRole(Role.MEMBER);
        user.setStatus(UserStatus.ACTIVE);
        user = userRepository.save(user);

        Member member = new Member();
        member.setUser(user);
        member.setMemberCode(generateUniqueMemberCode());
        member.setCheckinToken(generateUniqueCheckinToken());
        member.setCheckinTokenRotatedAt(LocalDateTime.now());
        memberRepository.save(member);

        return issueTokens(user, new CustomUserDetails(user));
    }

    @Transactional
    public AuthResponse refresh(RefreshTokenRequest request) {
        String tokenHash = sha256Hex(request.refreshToken().trim());
        RefreshToken existing = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new UnauthorizedException("Refresh token không hợp lệ"));

        if (existing.isRevoked() || existing.isExpired()) {
            throw new UnauthorizedException("Refresh token đã hết hạn hoặc đã bị thu hồi");
        }

        User user = existing.getUser();
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenException("Tài khoản đã bị khóa");
        }

        existing.setRevokedAt(LocalDateTime.now());
        refreshTokenRepository.save(existing);

        return issueTokens(user, new CustomUserDetails(user));
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        Long currentUserId = SecurityUtils.getCurrentUserId();
        LocalDateTime now = LocalDateTime.now();

        if (request != null && request.refreshToken() != null && !request.refreshToken().isBlank()) {
            String tokenHash = sha256Hex(request.refreshToken().trim());
            refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(rt -> {
                if (rt.getUser().getId().equals(currentUserId) && !rt.isRevoked()) {
                    rt.setRevokedAt(now);
                    refreshTokenRepository.save(rt);
                }
            });
            return;
        }

        refreshTokenRepository.revokeAllActiveByUserId(currentUserId, now);
    }

    @Transactional(readOnly = true)
    public UserSummaryResponse getCurrentUser() {
        Long currentUserId = SecurityUtils.getCurrentUserId();
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));
        return toSummary(user);
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request) {
        Long currentUserId = SecurityUtils.getCurrentUserId();
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Mật khẩu hiện tại không chính xác");
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new BadRequestException("Mật khẩu mới không được trùng mật khẩu hiện tại");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        refreshTokenRepository.revokeAllActiveByUserId(currentUserId, LocalDateTime.now());
    }

    private AuthResponse issueTokens(User user, CustomUserDetails principal) {
        String accessToken = jwtTokenProvider.generateAccessToken(principal);
        String rawRefreshToken = generateRandomToken(32);

        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setUser(user);
        refreshToken.setTokenHash(sha256Hex(rawRefreshToken));
        refreshToken.setExpiresAt(LocalDateTime.now().plus(jwtProperties.refreshTokenExpiration()));
        refreshTokenRepository.save(refreshToken);

        return new AuthResponse(
                accessToken,
                rawRefreshToken,
                "Bearer",
                jwtTokenProvider.getAccessTokenExpirationSeconds(),
                toSummary(user)
        );
    }

    private UserSummaryResponse toSummary(User user) {
        Long memberId = null;
        if (user.getRole() == Role.MEMBER) {
            memberId = memberRepository.findByUserId(user.getId())
                    .map(Member::getId)
                    .orElse(null);
        }
        return new UserSummaryResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getPhone(),
                user.getAvatarUrl(),
                user.getRole(),
                user.getStatus(),
                memberId,
                user.getCreatedAt()
        );
    }

    private String generateUniqueMemberCode() {
        for (int i = 0; i < 10; i++) {
            int num = 1000 + SECURE_RANDOM.nextInt(9000);
            String code = "APX-" + num;
            if (!memberRepository.existsByMemberCode(code)) {
                return code;
            }
        }
        return "APX-" + System.currentTimeMillis() % 1_000_000;
    }

    private String generateUniqueCheckinToken() {
        String token;
        do {
            token = generateRandomToken(32);
        } while (memberRepository.existsByCheckinToken(token));
        return token;
    }

    private static String generateRandomToken(int byteLength) {
        byte[] bytes = new byte[byteLength];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
