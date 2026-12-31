package com.gymmanagement.dto.response.account;

import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;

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
