package com.gymmanagement.dto.response;

/**
 * Phản hồi chuẩn tối giản theo đúng tài liệu SePay Webhook: {"success": true}.
 * Không lộ các trường nội bộ (result, message, paymentCode) ra ngoài endpoint công khai.
 */
public record SepayWebhookAckResponse(
        boolean success
) {
}
