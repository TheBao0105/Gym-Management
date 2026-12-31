package com.gymmanagement.dto.request.account;

import com.gymmanagement.enums.account.Role;
import jakarta.validation.constraints.NotNull;

public record UpdateUserRoleRequest(
        @NotNull(message = "Vai trò không được để trống")
        Role role
) {
}
