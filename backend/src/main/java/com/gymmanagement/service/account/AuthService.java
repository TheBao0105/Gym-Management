package com.gymmanagement.service.account;

import com.gymmanagement.dto.request.account.ChangePasswordRequest;
import com.gymmanagement.dto.request.account.LoginRequest;
import com.gymmanagement.dto.request.account.RefreshTokenRequest;
import com.gymmanagement.dto.request.account.RegisterRequest;
import com.gymmanagement.dto.response.account.AuthResponse;
import com.gymmanagement.dto.response.account.UserSummaryResponse;
import com.gymmanagement.entity.account.RefreshToken;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.membership.Member;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ForbiddenException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.exception.UnauthorizedException;
import com.gymmanagement.repository.account.RefreshTokenRepository;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.membership.MemberRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.security.jwt.JwtProperties;
import com.gymmanagement.security.jwt.JwtTokenProvider;
import com.gymmanagement.service.membership.MemberService;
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
    private final org.springframework.jdbc.core.JdbcTemplate db;

    @Transactional
    public String issueResetCode(long id) {
        var user = userRepository.lockUser(id).orElseThrow(() -> new ResourceNotFoundException("Không có tài khoản"));
        if (user.getStatus() != UserStatus.ACTIVE || user.getId().equals(SecurityUtils.getCurrentUserId())) {
            throw new BadRequestException("Chỉ cấp mã cho tài khoản khác đang hoạt động");
        }
        String code = generateRandomToken(12);
        db.update("DELETE FROM password_resets WHERE user_id=?", id);
        db.update("INSERT INTO password_resets(user_id,issued_by,code_hash,expires_at) VALUES (?,?,?,?)",
                id, SecurityUtils.getCurrentUserId(), passwordEncoder.encode(code), LocalDateTime.now().plusMinutes(10));
        return code;
    }

    @Transactional
    public boolean redeem(String email, String code, String password) {
        var account = userRepository.findByEmailIgnoreCase(email.trim());
        if (account.isEmpty()) return false;
        var user = userRepository.lockUser(account.get().getId()).orElseThrow();
        if (user.getStatus() != UserStatus.ACTIVE) return false;
        var hashes = db.queryForList("""
            SELECT code_hash FROM password_resets WITH (UPDLOCK)
            WHERE user_id=? AND expires_at>? AND attempts<5
            """, String.class, user.getId(), LocalDateTime.now());
        if (hashes.isEmpty()) return false;
        if (!passwordEncoder.matches(code.trim(), hashes.getFirst())) {
            db.update("UPDATE password_resets SET attempts=attempts+1 WHERE user_id=?", user.getId());
            return false;
        }
        replacePassword(user, password);
        return true;
    }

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

        User user = new User(request.fullName().trim(), normalizedEmail, normalizedPhone,
                passwordEncoder.encode(request.password()), Role.MEMBER);
        user = userRepository.save(user);

        Member member = new Member();
        member.setUser(user);
        member.setMemberCode(generateUniqueMemberCode());
        member.setCheckinToken(MemberService.generateCheckinToken(memberRepository, null));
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
    public void setUserPassword(long id, String password) {
        User user = userRepository.lockUser(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));
        if (user.getRole() == Role.ADMIN || user.getId().equals(SecurityUtils.getCurrentUserId())) {
            throw new ForbiddenException("Quản trị viên tự đổi mật khẩu trong hồ sơ cá nhân");
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BadRequestException("Chỉ đặt mật khẩu cho tài khoản đang hoạt động");
        }
        replacePassword(user, password);
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request) {
        User user = userRepository.lockUser(SecurityUtils.getCurrentUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Mật khẩu hiện tại không chính xác");
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new BadRequestException("Mật khẩu mới không được trùng mật khẩu hiện tại");
        }

        replacePassword(user, request.newPassword());
    }

    private void replacePassword(User user, String password) {
        user.setPasswordHash(passwordEncoder.encode(password));
        db.update("DELETE FROM password_resets WHERE user_id=?", user.getId());
        refreshTokenRepository.revokeAllActiveByUserId(user.getId(), LocalDateTime.now());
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
