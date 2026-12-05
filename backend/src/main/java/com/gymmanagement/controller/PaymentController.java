package com.gymmanagement.controller;

import com.gymmanagement.dto.request.CancelPaymentRequest;
import com.gymmanagement.dto.request.CreateDirectPaymentRequest;
import com.gymmanagement.dto.request.CreateQrPaymentRequest;
import com.gymmanagement.dto.request.RefundPaymentRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.PaymentResponse;
import com.gymmanagement.enums.PaymentMethod;
import com.gymmanagement.enums.PaymentStatus;
import com.gymmanagement.service.PaymentService;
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

    @PostMapping("/create-qr")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Tạo giao dịch thanh toán MB Bank Dynamic QR cho Membership PENDING")
    public ResponseEntity<ApiResponse<PaymentResponse>> createQrPayment(
            @Valid @RequestBody CreateQrPaymentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo mã thanh toán MB Bank QR thành công",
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

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Hủy giao dịch thanh toán đang PENDING")
    public ResponseEntity<ApiResponse<PaymentResponse>> cancelPayment(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CancelPaymentRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Hủy giao dịch thành công", paymentService.cancelPayment(id, request)));
    }

    @PostMapping("/{id}/refund")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Hoàn tiền giao dịch (ADMIN)")
    public ResponseEntity<ApiResponse<PaymentResponse>> refundPayment(
            @PathVariable Long id,
            @Valid @RequestBody RefundPaymentRequest request) {
        return ResponseEntity
                .ok(ApiResponse.ok("Hoàn tiền giao dịch thành công", paymentService.refundPayment(id, request)));
    }
}
