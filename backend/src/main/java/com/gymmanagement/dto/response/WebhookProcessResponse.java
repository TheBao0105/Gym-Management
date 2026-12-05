package com.gymmanagement.dto.response;

import com.gymmanagement.enums.WebhookResult;

public record WebhookProcessResponse(
        boolean success,
        WebhookResult result,
        String message,
        String paymentCode
) {
}
