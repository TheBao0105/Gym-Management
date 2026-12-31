package com.gymmanagement.dto.response.membership;

import java.time.LocalDateTime;

public record MemberQrResponse(
        Long memberId,
        String memberCode,
        String fullName,
        String checkinToken,
        String qrPayload,
        String qrImageBase64,
        LocalDateTime rotatedAt
) {
}
