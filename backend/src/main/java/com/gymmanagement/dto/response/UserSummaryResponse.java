package com.gymmanagement.dto.response;

import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;

import java.time.LocalDateTime;

public record UserSummaryResponse(
        Long id,
        String email,
        String fullName,
        String phone,
        String avatarUrl,
        Role role,
        UserStatus status,
        Long memberId,
        LocalDateTime createdAt
) {
}
