package com.gymmanagement.dto.request.training;

import com.gymmanagement.enums.training.BookingStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateBookingStatusRequest(
        @NotNull(message = "Trạng thái đặt lịch không được để trống")
        BookingStatus status
) {
}
