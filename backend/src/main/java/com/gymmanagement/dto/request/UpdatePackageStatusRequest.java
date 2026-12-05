package com.gymmanagement.dto.request;

import com.gymmanagement.enums.PackageStatus;
import jakarta.validation.constraints.NotNull;

public record UpdatePackageStatusRequest(
        @NotNull(message = "Trạng thái gói tập không được để trống")
        PackageStatus status
) {
}
