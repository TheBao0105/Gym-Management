package com.gymmanagement.controller;

import com.gymmanagement.dto.response.SepayWebhookAckResponse;
import com.gymmanagement.dto.response.WebhookProcessResponse;
import com.gymmanagement.enums.WebhookResult;
import com.gymmanagement.service.PaymentWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/payments/webhook")
@RequiredArgsConstructor
@Tag(name = "Payment Webhooks", description = "Nhận thông báo biến động số dư MB Bank từ SePay (xác thực HMAC-SHA256)")
public class PaymentWebhookController {

    public static final String HEADER_SEPAY_SIGNATURE = "X-SePay-Signature";
    public static final String HEADER_SEPAY_TIMESTAMP = "X-SePay-Timestamp";
    public static final String HEADER_API_KEY = "X-Api-Key";

    private final PaymentWebhookService paymentWebhookService;

    @PostMapping(value = "/sepay", consumes = MediaType.ALL_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Webhook nhận giao dịch MB Bank từ SePay (trả về chuẩn {\"success\": true})")
    public ResponseEntity<SepayWebhookAckResponse> handleSepayWebhook(
            @RequestHeader(value = HEADER_SEPAY_SIGNATURE, required = false) String sepaySignature,
            @RequestHeader(value = HEADER_SEPAY_TIMESTAMP, required = false) String sepayTimestamp,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestHeader(value = HEADER_API_KEY, required = false) String xApiKey,
            @RequestBody(required = false) byte[] rawBodyBytes
    ) {
        String rawBody = rawBodyBytes != null
                ? new String(rawBodyBytes, StandardCharsets.UTF_8)
                : "";
        String effectiveAuth = (authorization != null && !authorization.isBlank()) ? authorization : xApiKey;

        WebhookProcessResponse result = paymentWebhookService.handleSepayWebhook(
                rawBody,
                sepaySignature,
                sepayTimestamp,
                effectiveAuth
        );

        if (result.result() == WebhookResult.UNAUTHORIZED || result.result() == WebhookResult.REPLAY_REJECTED) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new SepayWebhookAckResponse(false));
        }
        if (result.result() == WebhookResult.ERROR) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new SepayWebhookAckResponse(false));
        }
        return ResponseEntity.ok(new SepayWebhookAckResponse(result.success()));
    }
}
