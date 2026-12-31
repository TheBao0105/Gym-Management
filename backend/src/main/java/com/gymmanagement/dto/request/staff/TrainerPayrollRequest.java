package com.gymmanagement.dto.request.staff;

import com.gymmanagement.enums.training.BookingStatus;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.Set;

public final class TrainerPayrollRequest {
    private TrainerPayrollRequest() {}

    public record Settings(Long userId, @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 0)
            BigDecimal sessionRate) {}

    public record PackageSelection(@NotNull Boolean allPackages, @NotNull Set<@NotNull @Positive Long> packageIds) {}

    public record Attendance(@NotNull BookingStatus status, @Size(max = 500) String reason) {}
}
