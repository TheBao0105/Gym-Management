package com.gymmanagement.dto.request.membership;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateMembershipRequest(
        Long memberId,

        @NotNull(message = "Gói tập không được để trống")
        Long packageId,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String notes,
        java.math.BigDecimal expectedPrice
) {
    public CreateMembershipRequest(Long memberId, Long packageId, String notes) {
        this(memberId, packageId, notes, null);
    }
}
