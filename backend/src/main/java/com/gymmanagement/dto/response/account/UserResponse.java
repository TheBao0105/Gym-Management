package com.gymmanagement.dto.response.account;

import com.gymmanagement.entity.account.User;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;

import java.time.LocalDateTime;

public record UserResponse(
        Long id,
        String email,
        String fullName,
        String phone,
        String avatarUrl,
        Role role,
        UserStatus status,
        LocalDateTime lastLoginAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Boolean profileLinked
) {
    public static UserResponse from(User user) {
        return from(user, null);
    }

    public static UserResponse from(User user, Boolean profileLinked) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getPhone(),
                user.getAvatarUrl(),
                user.getRole(),
                user.getStatus(),
                user.getLastLoginAt(),
                user.getCreatedAt(),
                user.getUpdatedAt(),
                profileLinked
        );
    }
}
