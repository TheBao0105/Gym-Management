package com.gymmanagement.dto.request;

import com.gymmanagement.enums.EmployeeStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateEmployeeStatusRequest(
        @NotNull(message = "Trạng thái nhân viên không được để trống")
        EmployeeStatus status,

        Boolean lockUserAccount
) {
}
