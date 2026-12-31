package com.gymmanagement.dto.request.staff;

import com.gymmanagement.enums.staff.EmployeeStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateEmployeeStatusRequest(
        @NotNull(message = "Trạng thái nhân viên không được để trống")
        EmployeeStatus status,

        Boolean lockUserAccount
) {
}
