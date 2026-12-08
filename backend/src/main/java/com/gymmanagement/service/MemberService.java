package com.gymmanagement.service;

import com.gymmanagement.dto.request.CreateMemberRequest;
import com.gymmanagement.dto.request.UpdateMemberRequest;
import com.gymmanagement.dto.request.UpdateMemberStatusRequest;
import com.gymmanagement.dto.response.MemberQrResponse;
import com.gymmanagement.dto.response.MemberResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.entity.Member;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.Gender;
import com.gymmanagement.enums.MemberStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.RefreshTokenRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.SecurityUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
public class MemberService {

    private static final String QR_PREFIX = "GYM_QR:";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Map<String, String> SORT_FIELD_MAP = Map.of(
            "id", "id",
            "memberCode", "memberCode",
            "fullName", "user.fullName",
            "joinDate", "joinDate",
            "status", "status",
            "createdAt", "createdAt");

    private final MemberRepository memberRepository;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final QrCodeService qrCodeService;

    @Autowired
    public MemberService(
            MemberRepository memberRepository,
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            QrCodeService qrCodeService
    ) {
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.qrCodeService = qrCodeService != null ? qrCodeService : new QrCodeService();
    }

    public MemberService(
            MemberRepository memberRepository,
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder
    ) {
        this(memberRepository, userRepository, refreshTokenRepository, passwordEncoder, new QrCodeService());
    }

    @Transactional(readOnly = true)
    public PageResponse<MemberResponse> getMembers(
            String keyword,
            MemberStatus status,
            Gender gender,
            int page,
            int size,
            String sortBy,
            String sortDir) {
        String sortField = SORT_FIELD_MAP.getOrDefault(sortBy, "createdAt");
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(direction, sortField));

        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim() : null;
        Page<Member> memberPage = memberRepository.searchMembers(normalizedKeyword, status, gender, pageable);
        List<Long> memberIds = memberPage.getContent().stream()
                .map(Member::getId)
                .filter(Objects::nonNull)
                .toList();

        Map<Long, long[]> countsByMemberId = new HashMap<>();
        if (!memberIds.isEmpty()) {
            List<Object[]> rows = memberRepository.summarizeMembershipsByMemberIds(memberIds, LocalDate.now());
            if (rows != null) {
                for (Object[] row : rows) {
                    Long mId = ((Number) row[0]).longValue();
                    long totalCount = row[1] != null ? ((Number) row[1]).longValue() : 0L;
                    long activeCount = row[2] != null ? ((Number) row[2]).longValue() : 0L;
                    countsByMemberId.put(mId, new long[] { activeCount, totalCount });
                }
            }
        }

        Page<MemberResponse> result = memberPage.map(m -> {
            long[] counts = countsByMemberId.get(m.getId());
            long activeCount = counts != null ? counts[0] : 0L;
            long totalCount = counts != null ? counts[1] : 0L;
            return MemberResponse.from(m, activeCount, totalCount);
        });
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public MemberResponse getMemberById(Long id) {
        Member member = findMemberOrThrow(id);
        return toDetailedResponse(member);
    }

    @Transactional(readOnly = true)
    public MemberResponse getMyProfile() {
        Long userId = SecurityUtils.getCurrentUserId();
        Member member = memberRepository.findByUserIdWithUser(userId)
                .orElseThrow(
                        () -> new ResourceNotFoundException("Không tìm thấy hồ sơ hội viên cho tài khoản hiện tại"));
        return toDetailedResponse(member);
    }

    @Transactional
    public MemberResponse updateMyProfile(UpdateMemberRequest request) {
        Long userId = SecurityUtils.getCurrentUserId();
        Member member = memberRepository.findByUserIdWithUser(userId)
                .orElseThrow(
                        () -> new ResourceNotFoundException("Không tìm thấy hồ sơ hội viên cho tài khoản hiện tại"));
        return applyProfileUpdate(member, request);
    }

    @Transactional
    public MemberResponse createMember(CreateMemberRequest request) {
        String memberCode = resolveMemberCode(request.memberCode());
        User user = resolveOrCreateMemberUser(request);

        Member member = new Member();
        member.setUser(user);
        member.setMemberCode(memberCode);
        member.setGender(request.gender());
        member.setDateOfBirth(request.dateOfBirth());
        member.setAddress(trimOrNull(request.address()));
        member.setEmergencyContactName(trimOrNull(request.emergencyContactName()));
        member.setEmergencyContactPhone(trimOrNull(request.emergencyContactPhone()));
        member.setHeightCm(request.heightCm());
        member.setWeightKg(request.weightKg());
        member.setJoinDate(request.joinDate() != null ? request.joinDate() : LocalDate.now());
        member.setStatus(MemberStatus.ACTIVE);
        member.setNotes(trimOrNull(request.notes()));
        member.setCheckinToken(generateUniqueCheckinToken());
        member.setCheckinTokenRotatedAt(LocalDateTime.now());

        Member saved = memberRepository.save(member);
        return MemberResponse.from(saved, 0L, 0L);
    }

    @Transactional
    public MemberResponse updateMember(Long id, UpdateMemberRequest request) {
        Member member = findMemberOrThrow(id);
        return applyProfileUpdate(member, request);
    }

    @Transactional
    public MemberResponse updateMemberStatus(Long id, UpdateMemberStatusRequest request) {
        Member member = findMemberOrThrow(id);
        User user = member.getUser();

        long activeMemberships = memberRepository.countActiveMemberships(id);
        if (request.status() == MemberStatus.INACTIVE && activeMemberships > 0) {
            throw new ConflictException("Hội viên đang có gói tập ACTIVE, không thể chuyển sang INACTIVE");
        }

        member.setStatus(request.status());
        Member saved = memberRepository.save(member);

        boolean shouldLock = request.status() == MemberStatus.SUSPENDED
                && (request.lockUserAccount() == null || request.lockUserAccount());

        if (shouldLock) {
            Long currentUserId = SecurityUtils.getCurrentUserId();
            if (user.getId().equals(currentUserId)) {
                throw new BadRequestException("Không thể tự khóa tài khoản đang đăng nhập");
            }
            user.setStatus(UserStatus.LOCKED);
            userRepository.save(user);
            refreshTokenRepository.revokeAllActiveByUserId(user.getId(), LocalDateTime.now());
        } else if (request.status() == MemberStatus.ACTIVE && Boolean.FALSE.equals(request.lockUserAccount())) {
            user.setStatus(UserStatus.ACTIVE);
            userRepository.save(user);
        }

        return toDetailedResponse(saved);
    }

    private MemberResponse applyProfileUpdate(Member member, UpdateMemberRequest request) {
        User user = member.getUser();
        String normalizedPhone = trimOrNull(request.phone());
        if (normalizedPhone != null && userRepository.existsByPhoneAndIdNot(normalizedPhone, user.getId())) {
            throw new ConflictException("Số điện thoại này đã được sử dụng bởi tài khoản khác");
        }

        user.setFullName(request.fullName().trim());
        user.setPhone(normalizedPhone);
        userRepository.save(user);

        member.setGender(request.gender());
        member.setDateOfBirth(request.dateOfBirth());
        member.setAddress(trimOrNull(request.address()));
        member.setEmergencyContactName(trimOrNull(request.emergencyContactName()));
        member.setEmergencyContactPhone(trimOrNull(request.emergencyContactPhone()));
        member.setHeightCm(request.heightCm());
        member.setWeightKg(request.weightKg());
        member.setNotes(trimOrNull(request.notes()));

        return toDetailedResponse(memberRepository.save(member));
    }

    private User resolveOrCreateMemberUser(CreateMemberRequest request) {
        if (request.userId() != null) {
            User existing = userRepository.findById(request.userId())
                    .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản với id: " + request.userId()));
            if (existing.getRole() != Role.MEMBER) {
                throw new BadRequestException("Chỉ được liên kết tài khoản có vai trò MEMBER");
            }
            if (memberRepository.existsByUserId(existing.getId())) {
                throw new ConflictException("Tài khoản này đã có hồ sơ hội viên");
            }
            return existing;
        }

        if (!StringUtils.hasText(request.fullName()) || !StringUtils.hasText(request.email()) || !StringUtils.hasText(request.password())) {
            throw new BadRequestException("Vui lòng nhập đầy đủ họ tên, email và mật khẩu để tạo tài khoản hội viên mới");
        }

        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = trimOrNull(request.phone());

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Email này đã tồn tại trong hệ thống");
        }
        if (normalizedPhone != null && userRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException("Số điện thoại này đã tồn tại trong hệ thống");
        }

        User newUser = new User();
        newUser.setFullName(request.fullName().trim());
        newUser.setEmail(normalizedEmail);
        newUser.setPhone(normalizedPhone);
        newUser.setPasswordHash(passwordEncoder.encode(request.password()));
        newUser.setRole(Role.MEMBER);
        newUser.setStatus(UserStatus.ACTIVE);
        return userRepository.save(newUser);
    }

    private String resolveMemberCode(String rawCode) {
        if (StringUtils.hasText(rawCode)) {
            String normalized = rawCode.trim().toUpperCase();
            if (memberRepository.existsByMemberCodeIgnoreCase(normalized)) {
                throw new ConflictException("Mã hội viên này đã tồn tại: " + normalized);
            }
            return normalized;
        }
        for (int i = 0; i < 10; i++) {
            String candidate = "APX-" + (1000 + SECURE_RANDOM.nextInt(9000));
            if (!memberRepository.existsByMemberCodeIgnoreCase(candidate)) {
                return candidate;
            }
        }
        return "APX-" + (System.currentTimeMillis() % 1_000_000);
    }

    @Transactional
    public MemberQrResponse getOrInitMemberQr(Long id) {
        Member member = findMemberOrThrow(id);
        if (!StringUtils.hasText(member.getCheckinToken())) {
            Member locked = memberRepository.findByIdForUpdate(id).orElse(member);
            if (!StringUtils.hasText(locked.getCheckinToken())) {
                locked.setCheckinToken(generateUniqueCheckinToken(null));
                locked.setCheckinTokenRotatedAt(LocalDateTime.now());
                member = memberRepository.save(locked);
            } else {
                member = locked;
            }
        }
        return toMemberQrResponse(member);
    }

    @Transactional
    public MemberQrResponse generateMemberQr(Long id) {
        Member existing = findMemberOrThrow(id);
        Member locked = memberRepository.findByIdForUpdate(id).orElse(existing);
        String previousToken = locked.getCheckinToken();
        locked.setCheckinToken(generateUniqueCheckinToken(previousToken));
        locked.setCheckinTokenRotatedAt(LocalDateTime.now());
        Member saved = memberRepository.save(locked);
        return toMemberQrResponse(saved);
    }

    private MemberQrResponse toMemberQrResponse(Member member) {
        String token = member.getCheckinToken();
        String payload = QR_PREFIX + token;
        String imageBase64 = qrCodeService.generateBase64DataUri(payload);
        return new MemberQrResponse(
                member.getId(),
                member.getMemberCode(),
                member.getUser().getFullName(),
                token,
                payload,
                imageBase64,
                member.getCheckinTokenRotatedAt()
        );
    }

    private String generateUniqueCheckinToken() {
        return generateUniqueCheckinToken(null);
    }

    private String generateUniqueCheckinToken(String excludeToken) {
        String token;
        do {
            byte[] bytes = new byte[32];
            SECURE_RANDOM.nextBytes(bytes);
            token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        } while ((excludeToken != null && excludeToken.equals(token))
                || memberRepository.existsByCheckinToken(token));
        return token;
    }

    private Member findMemberOrThrow(Long id) {
        return memberRepository.findByIdWithUser(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy hội viên với id: " + id));
    }

    private MemberResponse toDetailedResponse(Member member) {
        long activeCount = memberRepository.countActiveMemberships(member.getId());
        long totalCount = memberRepository.countTotalMemberships(member.getId());
        return MemberResponse.from(member, activeCount, totalCount);
    }

    private static String trimOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
