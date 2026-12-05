package com.gymmanagement.service;

import com.gymmanagement.dto.request.CreateUserRequest;
import com.gymmanagement.dto.request.UpdateUserRequest;
import com.gymmanagement.dto.request.UpdateUserRoleRequest;
import com.gymmanagement.dto.request.UpdateUserStatusRequest;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.UserResponse;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.exception.ConflictException;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.RefreshTokenRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("id", "fullName", "email", "role", "status", "createdAt");

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;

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
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(direction, safeSort));

        String normalizedKeyword = StringUtils.hasText(keyword) ? keyword.trim() : null;
        Page<UserResponse> result = userRepository.searchUsers(normalizedKeyword, role, status, pageable)
                .map(UserResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public UserResponse getUserById(Long id) {
        User user = findUserOrThrow(id);
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = StringUtils.hasText(request.phone()) ? request.phone().trim() : null;

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("Email này đã tồn tại trong hệ thống");
        }
        if (normalizedPhone != null && userRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException("Số điện thoại này đã tồn tại trong hệ thống");
        }

        User user = new User();
        user.setFullName(request.fullName().trim());
        user.setEmail(normalizedEmail);
        user.setPhone(normalizedPhone);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(request.role());
        user.setStatus(UserStatus.ACTIVE);

        return UserResponse.from(userRepository.save(user));
    }

    @Transactional
    public UserResponse updateUser(Long id, UpdateUserRequest request) {
        User user = findUserOrThrow(id);
        String normalizedPhone = StringUtils.hasText(request.phone()) ? request.phone().trim() : null;

        if (normalizedPhone != null && userRepository.existsByPhoneAndIdNot(normalizedPhone, id)) {
            throw new ConflictException("Số điện thoại này đã được sử dụng bởi tài khoản khác");
        }

        user.setFullName(request.fullName().trim());
        user.setPhone(normalizedPhone);
        user.setAvatarUrl(StringUtils.hasText(request.avatarUrl()) ? request.avatarUrl().trim() : null);

        return UserResponse.from(userRepository.save(user));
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
            refreshTokenRepository.revokeAllActiveByUserId(id, LocalDateTime.now());
        }

        return UserResponse.from(saved);
    }

    @Transactional
    public UserResponse updateUserRole(Long id, UpdateUserRoleRequest request) {
        User user = findUserOrThrow(id);
        Long currentUserId = SecurityUtils.getCurrentUserId();

        if (id.equals(currentUserId) && request.role() != user.getRole()) {
            throw new BadRequestException("Không thể tự thay đổi vai trò của tài khoản đang đăng nhập");
        }

        user.setRole(request.role());
        return UserResponse.from(userRepository.save(user));
    }

    private User findUserOrThrow(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản với id: " + id));
    }
}
