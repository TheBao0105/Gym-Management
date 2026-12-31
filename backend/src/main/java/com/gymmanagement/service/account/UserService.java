package com.gymmanagement.service.account;

import com.gymmanagement.dto.request.account.CreateUserRequest;
import com.gymmanagement.dto.request.account.UpdateUserRequest;
import com.gymmanagement.dto.request.account.UpdateUserRoleRequest;
import com.gymmanagement.dto.request.account.UpdateUserStatusRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.account.UserResponse;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.account.RefreshTokenRepository;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.security.SecurityUtils;
import com.gymmanagement.service.TextNormalizer;
import com.gymmanagement.service.membership.MemberService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

import static com.gymmanagement.config.TimeConfig.DEFAULT_APP_ZONE;
import static com.gymmanagement.service.TextNormalizer.trimOrNull;

@Service
@RequiredArgsConstructor
public class UserService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "fullName", "email", "role", "status", "createdAt");

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final MemberService memberService;

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> getUsers(
            String keyword,
            Role role,
            UserStatus status,
            int page,
            int size,
            String sortBy,
            String sortDir
    ) {
        String safeSort = ALLOWED_SORT_FIELDS.contains(sortBy) ? sortBy : "createdAt";
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(direction, safeSort));

        String normalizedKeyword = TextNormalizer.searchTerm(keyword);
        Page<User> users = userRepository.searchUsers(normalizedKeyword, role, status, pageable);
        var staffIds = users.getContent().stream()
                .filter(u -> u.getRole() == Role.EMPLOYEE || u.getRole() == Role.TRAINER).map(User::getId).toList();
        Set<Long> linked = staffIds.isEmpty() ? Set.of() : userRepository.linkedStaffIds(staffIds);
        return PageResponse.from(users.map(u -> UserResponse.from(u,
                u.getRole() == Role.EMPLOYEE || u.getRole() == Role.TRAINER ? linked.contains(u.getId()) : null)));
    }

    @Transactional(readOnly = true)
    public UserResponse getUserById(Long id) {
        return UserResponse.from(findUserOrThrow(id));
    }

    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = trimOrNull(request.phone());

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Email này đã tồn tại trong hệ thống");
        }
        if (normalizedPhone != null && userRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException("Số điện thoại này đã tồn tại trong hệ thống");
        }

        User user = new User(request.fullName().trim(), normalizedEmail, normalizedPhone,
                passwordEncoder.encode(request.password()), request.role());

        return saveAccountWithProfile(user);
    }

    @Transactional
    public UserResponse updateUser(Long id, UpdateUserRequest request) {
        User user = lockUserOrThrow(id);
        String normalizedPhone = trimOrNull(request.phone());

        if (normalizedPhone != null && userRepository.existsByPhoneAndIdNot(normalizedPhone, id)) {
            throw new ConflictException("Số điện thoại này đã được sử dụng bởi tài khoản khác");
        }

        boolean changeRole = request.role() != null && request.role() != user.getRole();
        if (changeRole) applyRoleChange(user, request.role());
        user.setFullName(request.fullName().trim());
        user.setPhone(normalizedPhone);
        user.setAvatarUrl(trimOrNull(request.avatarUrl()));

        return changeRole ? saveAccountWithProfile(user) : UserResponse.from(userRepository.save(user));
    }

    @Transactional
    public UserResponse updateUserStatus(Long id, UpdateUserStatusRequest request) {
        User user = findUserOrThrow(id);
        Long currentUserId = SecurityUtils.getCurrentUserId();

        if (id.equals(currentUserId) && request.status() == UserStatus.LOCKED) {
            throw new BadRequestException("Không thể tự khóa tài khoản đang đăng nhập");
        }

        user.setStatus(request.status());
        User saved = userRepository.save(user);

        if (request.status() == UserStatus.LOCKED) {
            refreshTokenRepository.revokeAllActiveByUserId(id, LocalDateTime.now(DEFAULT_APP_ZONE));
        }

        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse updateUserRole(Long id, UpdateUserRoleRequest request) {
        User user = lockUserOrThrow(id);
        if (request.role() == user.getRole()) return UserResponse.from(user);
        applyRoleChange(user, request.role());
        return saveAccountWithProfile(user);
    }

    private User lockUserOrThrow(Long id) {
        return userRepository.lockUser(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));
    }

    private void applyRoleChange(User user, Role role) {
        Long id = user.getId();
        if (id.equals(SecurityUtils.getCurrentUserId())) {
            throw new BadRequestException("Không thể tự thay đổi vai trò của tài khoản đang đăng nhập");
        }
        switch (user.getRole()) {
            case TRAINER -> {
                if (userRepository.linkedToTrainer(id)) {
                    throw new ConflictException("Xử lý lịch đang mở và gỡ liên kết hồ sơ HLV trước khi đổi vai trò.");
                }
            }
            case EMPLOYEE -> {
                if (userRepository.hasCurrentEmployment(id)) {
                    throw new ConflictException("Cần kết thúc hồ sơ nhân viên trước khi đổi vai trò.");
                }
            }
            case MEMBER -> {
                if (userRepository.hasOpenMemberWork(id, LocalDate.now(DEFAULT_APP_ZONE))) {
                    throw new ConflictException("Hội viên còn gói, đơn đăng ký, buổi tập hoặc lượt check-in chưa kết thúc.");
                }
            }
            case ADMIN -> { }
        }
        user.setRole(role);
        refreshTokenRepository.revokeAllActiveByUserId(id, LocalDateTime.now(DEFAULT_APP_ZONE));
    }

    private UserResponse saveAccountWithProfile(User user) {
        User saved = userRepository.save(user);
        if (saved.getRole() == Role.MEMBER) {
            memberService.ensureMemberProfile(saved);
        }
        return UserResponse.from(saved);
    }

    private User findUserOrThrow(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản với id: " + id));
    }
}
