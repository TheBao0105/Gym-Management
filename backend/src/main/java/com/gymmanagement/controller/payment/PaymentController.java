package com.gymmanagement.controller.payment;

import com.gymmanagement.config.payment.SepayProperties;
import com.gymmanagement.config.payment.SepayReconciliationProperties;
import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.payment.CreateDirectPaymentRequest;
import com.gymmanagement.dto.request.payment.CreateQrPaymentRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.payment.PaymentResponse;
import com.gymmanagement.enums.payment.PaymentMethod;
import com.gymmanagement.enums.payment.PaymentStatus;
import com.gymmanagement.service.payment.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
@Tag(name = "Payments", description = "Quản lý thanh toán qua MB Bank Dynamic QR (SePay)")
public class PaymentController {

    private final PaymentService paymentService;
    private final SepayProperties sepay;
    private final SepayReconciliationProperties reconciliation;

    public record SepayStatus(boolean enabled, SepayProperties.Mode mode, boolean reconciliationEnabled) {}

    @GetMapping("/sepay")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    public ApiResponse<SepayStatus> sepayStatus() {
        return ApiResponse.ok(new SepayStatus(sepay.enabled(), sepay.mode(), reconciliation.enabled()));
    }

    @PostMapping("/create-qr")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Tạo giao dịch thanh toán MB Bank Dynamic QR cho Membership PENDING")
    public ResponseEntity<ApiResponse<PaymentResponse>> createQrPayment(
            @Valid @RequestBody CreateQrPaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo mã thanh toán SePay thành công",
                        paymentService.createQrPayment(request)));
    }

    @PostMapping("/direct")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Đã vô hiệu hóa: hệ thống chỉ nhận thanh toán qua MB Bank Dynamic QR + SePay Webhook")
    public ResponseEntity<ApiResponse<PaymentResponse>> createDirectPayment(
            @Valid @RequestBody CreateDirectPaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(paymentService.createDirectPayment(request)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Xem chi tiết & trạng thái giao dịch")
    public ResponseEntity<ApiResponse<PaymentResponse>> getPaymentById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(paymentService.getPaymentById(id)));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Lịch sử thanh toán (giữ nguyên cả dữ liệu lịch sử cũ)")
    public ResponseEntity<ApiResponse<PageResponse<PaymentResponse>>> getPaymentHistory(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) Long membershipId,
            @RequestParam(required = false) PaymentMethod method,
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        return ResponseEntity.ok(ApiResponse.ok(
                paymentService.getPaymentHistory(keyword, memberId, membershipId, method, status, page, size, sortBy,
                        sortDir)));
    }

    @PostMapping("/{id}/reconcile")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<PaymentResponse> reconcile(@PathVariable Long id) {
        return ApiResponse.ok(paymentService.reconcile(id));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Hủy giao dịch thanh toán đang PENDING")
    public ResponseEntity<ApiResponse<PaymentResponse>> cancelPayment(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CancelRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Hủy giao dịch thành công", paymentService.cancelPayment(id, request)));
    }
}
