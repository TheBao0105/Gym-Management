package com.gymmanagement.controller.training;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.training.CreateBookingRequest;
import com.gymmanagement.dto.request.training.UpdateBookingStatusRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.training.BookingResponse;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.service.training.ActivityService;
import com.gymmanagement.service.training.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/bookings")
@RequiredArgsConstructor
@Tag(name = "Bookings", description = "Quản lý đặt lịch tập & giữ chỗ")
public class BookingController {

    private final BookingService bookingService;
    private final ActivityService activity;

    @GetMapping("/waitlist")
    @PreAuthorize("hasRole('MEMBER')")
    public ApiResponse<List<Long>> myWaitlist() {
        return ApiResponse.ok(activity.myWaitlist());
    }

    @PostMapping("/waitlist")
    @PreAuthorize("hasRole('MEMBER')")
    public ApiResponse<Void> joinWaitlist(@Valid @RequestBody CreateBookingRequest request) {
        bookingService.joinWaitlist(request);
        return ApiResponse.ok("Đã đăng ký nhận thông báo khi có chỗ.");
    }

    @DeleteMapping("/waitlist/{scheduleId}")
    @PreAuthorize("hasRole('MEMBER')")
    public ApiResponse<Void> leaveWaitlist(@PathVariable Long scheduleId) {
        activity.leaveWaitlist(scheduleId);
        return ApiResponse.ok("Đã rời danh sách chờ.");
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Danh sách tất cả đặt lịch (ADMIN / EMPLOYEE)")
    public ResponseEntity<ApiResponse<PageResponse<BookingResponse>>> getBookings(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) Long scheduleId,
            @RequestParam(defaultValue = "false") boolean awaitingAttendance,
            @RequestParam(required = false) BookingStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                bookingService.getBookings(keyword, memberId, scheduleId, status, awaitingAttendance, page, size, sortBy, sortDir)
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
            @Valid @RequestBody(required = false) CancelRequest request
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
