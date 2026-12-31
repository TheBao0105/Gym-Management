package com.gymmanagement.dto.request.training;

import com.gymmanagement.enums.training.CheckInMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CheckInScanRequest(
        @NotBlank(message = "Mã QR hoặc mã hội viên không được để trống")
        @Size(max = 128, message = "Mã quét tối đa 128 ký tự")
        String code,

        CheckInMethod method,

        Long bookingId,

        Long verifiedMemberId
) {
    public CheckInScanRequest(String code, CheckInMethod method, Long bookingId) {
        this(code, method, bookingId, null);
    }
}
