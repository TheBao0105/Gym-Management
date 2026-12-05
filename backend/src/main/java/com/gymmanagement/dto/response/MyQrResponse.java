package com.gymmanagement.dto.response;

import java.time.LocalDateTime;

public record MyQrResponse(
        String memberCode,
        String qrPayload,
        String qrImageBase64,
        LocalDateTime rotatedAt
) {
}
