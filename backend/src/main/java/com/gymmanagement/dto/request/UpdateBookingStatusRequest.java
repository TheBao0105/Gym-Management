package com.gymmanagement.dto.request;

import com.gymmanagement.enums.BookingStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateBookingStatusRequest(
        @NotNull(message = "Trạng thái đặt lịch không được để trống")
        BookingStatus status
) {
}
