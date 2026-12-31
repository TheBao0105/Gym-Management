package com.gymmanagement.dto.request.payment;

import com.gymmanagement.enums.payment.PaymentMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateDirectPaymentRequest(
        @NotNull(message = "Membership không được để trống")
        Long membershipId,

        @NotNull(message = "Phương thức thanh toán không được để trống")
        PaymentMethod method,

        Boolean confirmedImmediately,

        @Size(max = 100, message = "Mã giao dịch ngân hàng tối đa 100 ký tự")
        String bankTransactionRef,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String notes
) {
}
