package com.gymmanagement.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateBookingRequest(
        Long memberId,

        @NotNull(message = "Lịch tập không được để trống")
        Long scheduleId,

        @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
        String notes
) {
}
