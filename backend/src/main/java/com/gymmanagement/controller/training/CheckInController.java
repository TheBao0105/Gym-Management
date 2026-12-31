package com.gymmanagement.controller.training;

import com.gymmanagement.dto.request.training.CheckInScanRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.training.CheckInResponse;
import com.gymmanagement.dto.response.training.MyQrResponse;
import com.gymmanagement.enums.training.CheckInStatus;
import com.gymmanagement.service.training.CheckInService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@RestController
@RequestMapping("/checkin")
@RequiredArgsConstructor
@Tag(name = "Check-In", description = "Mã QR định danh hội viên & kiểm soát ra vào phòng Gym")
public class CheckInController {

    private final CheckInService checkInService;

    @GetMapping("/my-qr")
    @PreAuthorize("hasRole('MEMBER')")
    @Operation(summary = "Hội viên lấy mã QR Check-in cá nhân (ZXing PNG Base64)")
    public ResponseEntity<ApiResponse<MyQrResponse>> getMyQr() {
        return ResponseEntity.ok(ApiResponse.ok(checkInService.getMyQr()));
    }

    @GetMapping(value = "/my-qr/image", produces = MediaType.IMAGE_PNG_VALUE)
    @PreAuthorize("hasRole('MEMBER')")
    @Operation(summary = "Tải ảnh PNG mã QR Check-in cá nhân")
    public ResponseEntity<byte[]> getMyQrImage() {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .body(checkInService.getMyQrImageBytes());
    }

    @PostMapping("/my-qr/rotate")
    @PreAuthorize("hasRole('MEMBER')")
    @Operation(summary = "Đổi (rotate) token mã QR cá nhân")
    public ResponseEntity<ApiResponse<MyQrResponse>> rotateMyQr() {
        return ResponseEntity.ok(ApiResponse.ok("Làm mới mã QR thành công", checkInService.rotateMyQr()));
    }

    @GetMapping("/manual-preview")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    public ApiResponse<CheckInResponse.ManualPreview> manualPreview(@RequestParam String code) {
        return ApiResponse.ok(checkInService.manualPreview(code));
    }

    @PostMapping("/scan")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Nhân viên quét mã QR hoặc nhập mã hội viên để Check-in")
    public ResponseEntity<ApiResponse<CheckInResponse>> scanCheckIn(@Valid @RequestBody CheckInScanRequest request) {
        CheckInResponse response = checkInService.scanCheckIn(request);
        String msg = response.allowed() ? "Check-in thành công" : "Check-in bị từ chối: " + response.denialReason();
        return ResponseEntity.ok(ApiResponse.ok(msg, response));
    }

    @GetMapping("/{id}/sessions")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    public ApiResponse<List<CheckInResponse.Session>> sessions(@PathVariable Long id) {
        return ApiResponse.ok(checkInService.sessions(id));
    }

    @PatchMapping("/{id}/finish")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    public ApiResponse<CheckInResponse> confirmWorkout(@PathVariable Long id, @RequestBody List<Long> bookingIds) {
        return ApiResponse.ok(checkInService.confirmWorkout(id, bookingIds));
    }

    public record CheckoutRequest(LocalTime missedExitTime, Boolean exitOnly) {}

    @PatchMapping("/{id}/checkout")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Ghi nhận Check-out cho hội viên")
    public ResponseEntity<ApiResponse<CheckInResponse>> checkOut(
            @PathVariable Long id, @RequestBody(required = false) CheckoutRequest request) {
        var result = checkInService.checkOut(id, request == null ? null : request.missedExitTime(),
                request != null && Boolean.TRUE.equals(request.exitOnly()));
        return ResponseEntity.ok(ApiResponse.ok("Check-out thành công", result));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Lịch sử Check-in (MEMBER chỉ xem được lịch sử của bản thân)")
    public ResponseEntity<ApiResponse<PageResponse<CheckInResponse>>> getHistory(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) CheckInStatus status,
            @RequestParam(defaultValue = "false") boolean successfulOnly,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fromTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime toTime,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "checkInTime") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                checkInService.getHistory(keyword, memberId, status, successfulOnly, fromTime, toTime, page, size, sortBy, sortDir)
        ));
    }
}
