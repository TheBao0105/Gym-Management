package com.gymmanagement.dto.request.membership;

import com.gymmanagement.enums.membership.PackageStatus;
import jakarta.validation.constraints.NotNull;

public record UpdatePackageStatusRequest(
        @NotNull(message = "Trạng thái gói tập không được để trống")
        PackageStatus status
) {
}
