package com.gymmanagement.dto.response;

import java.time.LocalDateTime;

public record CheckInResponse(
        Long id,
        Long memberId,
        String memberCode,
        String memberName,
        Long membershipId,
        String packageName,
        Long bookingId,
        LocalDateTime checkInTime,
        LocalDateTime checkOutTime,
        String method,
        String status,
        boolean allowed,
        String denialReason,
        LocalDateTime createdAt
) {
}
