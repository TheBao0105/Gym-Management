package com.gymmanagement.controller;

import com.gymmanagement.dto.request.CancelBookingRequest;
import com.gymmanagement.dto.request.CreateBookingRequest;
import com.gymmanagement.dto.request.UpdateBookingStatusRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.BookingResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.enums.BookingStatus;
import com.gymmanagement.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/bookings")
@RequiredArgsConstructor
@Tag(name = "Bookings", description = "Quản lý đặt lịch tập & giữ chỗ")
public class BookingController {

    private final BookingService bookingService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Danh sách tất cả đặt lịch (ADMIN / EMPLOYEE)")
    public ResponseEntity<ApiResponse<PageResponse<BookingResponse>>> getBookings(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) Long scheduleId,
            @RequestParam(required = false) BookingStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                bookingService.getBookings(keyword, memberId, scheduleId, status, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('MEMBER')")
    @Operation(summary = "Hội viên xem danh sách đặt lịch của bản thân")
    public ResponseEntity<ApiResponse<PageResponse<BookingResponse>>> getMyBookings(
            @RequestParam(required = false) BookingStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                bookingService.getMyBookings(status, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Xem chi tiết đặt lịch")
    public ResponseEntity<ApiResponse<BookingResponse>> getBookingById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(bookingService.getBookingById(id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Đặt lịch tập (kiểm tra Membership, sức chứa & chống đặt trùng)")
    public ResponseEntity<ApiResponse<BookingResponse>> createBooking(@Valid @RequestBody CreateBookingRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Đặt lịch thành công", bookingService.createBooking(request)));
    }

    @PatchMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Hủy đặt lịch")
    public ResponseEntity<ApiResponse<BookingResponse>> cancelBooking(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CancelBookingRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Hủy đặt lịch thành công", bookingService.cancelBooking(id, request)));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Cập nhật trạng thái tham dự (COMPLETED / NO_SHOW)")
    public ResponseEntity<ApiResponse<BookingResponse>> updateBookingStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateBookingStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Cập nhật trạng thái đặt lịch thành công",
                bookingService.updateBookingStatus(id, request)
        ));
    }
}
