package com.gymmanagement.dto.request;

import com.gymmanagement.enums.Role;
import jakarta.validation.constraints.NotNull;

public record UpdateUserRoleRequest(
        @NotNull(message = "Vai trò không được để trống")
        Role role
) {
}
