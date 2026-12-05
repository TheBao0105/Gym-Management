package com.gymmanagement.dto.request;

import jakarta.validation.constraints.Size;

public record RenewMembershipRequest(
        Long packageId,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String notes
) {
}
