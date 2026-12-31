package com.gymmanagement.dto.response.payment;

import com.gymmanagement.enums.payment.WebhookResult;

public record WebhookProcessResponse(
        boolean success,
        WebhookResult result,
        String message,
        String paymentCode
) {
}
