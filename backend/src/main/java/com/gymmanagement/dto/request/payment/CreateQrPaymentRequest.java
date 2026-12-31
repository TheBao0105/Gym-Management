package com.gymmanagement.dto.request.payment;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateQrPaymentRequest(
        @NotNull(message = "Membership không được để trống")
        Long membershipId,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String notes
) {
}
