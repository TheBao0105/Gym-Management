package com.gymmanagement.controller.payment;

import com.gymmanagement.dto.response.payment.SepayWebhookAckResponse;
import com.gymmanagement.dto.response.payment.WebhookProcessResponse;
import com.gymmanagement.enums.payment.WebhookResult;
import com.gymmanagement.service.payment.PaymentWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;

@RestController
@ConditionalOnProperty(name = "gym.sepay.enabled", havingValue = "true")
@RequiredArgsConstructor
@Tag(name = "Payment Webhooks", description = "Nhận thông báo biến động số dư MB Bank từ SePay (xác thực HMAC-SHA256)")
public class PaymentWebhookController {

    public static final String HEADER_SEPAY_SIGNATURE = "X-SePay-Signature";
    public static final String HEADER_SEPAY_TIMESTAMP = "X-SePay-Timestamp";

    private final PaymentWebhookService paymentWebhookService;

    @PostMapping(value = {"/sepay/webhook", "/payments/webhook/sepay"}, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Webhook nhận giao dịch MB Bank từ SePay (trả về chuẩn {\"success\": true})")
    public ResponseEntity<SepayWebhookAckResponse> handleSepayWebhook(
            @RequestHeader(value = HEADER_SEPAY_SIGNATURE, required = false) String sepaySignature,
            @RequestHeader(value = HEADER_SEPAY_TIMESTAMP, required = false) String sepayTimestamp,
            @RequestBody(required = false) byte[] rawBodyBytes
    ) {
        String rawBody = rawBodyBytes != null
                ? new String(rawBodyBytes, StandardCharsets.UTF_8)
                : "";
        WebhookProcessResponse result = paymentWebhookService.handleSepayWebhook(rawBody, sepaySignature, sepayTimestamp);

        if (result.result() == WebhookResult.UNAUTHORIZED || result.result() == WebhookResult.REPLAY_REJECTED) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new SepayWebhookAckResponse(false));
        }
        if (result.result() == WebhookResult.ERROR) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new SepayWebhookAckResponse(false));
        }
        return ResponseEntity.ok(new SepayWebhookAckResponse(result.success()));
    }
}
