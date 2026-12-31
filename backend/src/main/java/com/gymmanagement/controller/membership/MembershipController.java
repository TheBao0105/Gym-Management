package com.gymmanagement.controller.membership;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.membership.CreateMembershipRequest;
import com.gymmanagement.dto.request.membership.RenewMembershipRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.membership.MembershipResponse;
import com.gymmanagement.enums.membership.MembershipStatus;
import com.gymmanagement.service.membership.MembershipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/memberships")
@RequiredArgsConstructor
@Tag(name = "Memberships", description = "Quản lý đăng ký và thời hạn gói tập của hội viên")
public class MembershipController {

    private final MembershipService membershipService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Danh sách tất cả Membership (ADMIN / EMPLOYEE)")
    public ResponseEntity<ApiResponse<PageResponse<MembershipResponse>>> getMemberships(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) Long packageId,
            @RequestParam(required = false) MembershipStatus status,
            @RequestParam(defaultValue = "false") boolean cancellationRequested,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                membershipService.getMemberships(keyword, memberId, packageId, status, cancellationRequested, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('MEMBER')")
    @Operation(summary = "Hội viên xem danh sách Membership của bản thân")
    public ResponseEntity<ApiResponse<PageResponse<MembershipResponse>>> getMyMemberships(
            @RequestParam(required = false) MembershipStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                membershipService.getMyMemberships(status, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Xem chi tiết Membership")
    public ResponseEntity<ApiResponse<MembershipResponse>> getMembershipById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(membershipService.getMembershipById(id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Tạo đăng ký gói tập mới ở trạng thái PENDING")
    public ResponseEntity<ApiResponse<MembershipResponse>> createMembership(
            @Valid @RequestBody CreateMembershipRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Đã tạo đơn đăng ký gói tập", membershipService.createMembership(request)));
    }

    @PutMapping("/{id}/renew")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Gia hạn Membership (tạo bản ghi PENDING mới kế thừa)")
    public ResponseEntity<ApiResponse<MembershipResponse>> renewMembership(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) RenewMembershipRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Đã tạo đơn gia hạn", membershipService.renewMembership(id, request)));
    }

    @PutMapping("/{id}/upgrade")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    public ResponseEntity<ApiResponse<MembershipResponse>> upgradeMembership(
            @PathVariable Long id, @Valid @RequestBody RenewMembershipRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Đã tạo đơn nâng cấp", membershipService.upgradeMembership(id, request)));
    }

    @PatchMapping("/{id}/confirm")
    @PreAuthorize("hasRole('MEMBER')")
    @Operation(summary = "Hội viên xác nhận đơn do nhân viên hoặc quản trị viên lập hộ")
    public ApiResponse<MembershipResponse> confirmOrder(@PathVariable Long id) {
        return ApiResponse.ok(membershipService.confirmOrder(id));
    }

    @PatchMapping("/{id}/close-review")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MembershipResponse> closeReviewedOrder(@PathVariable Long id,
            @Valid @RequestBody CancelRequest request) {
        return ApiResponse.ok(membershipService.closeReviewedOrder(id, request));
    }

    @PatchMapping("/{id}/request-cancellation")
    @PreAuthorize("hasRole('MEMBER')")
    public ApiResponse<MembershipResponse> requestCancellation(@PathVariable Long id, @Valid @RequestBody CancelRequest request) {
        return ApiResponse.ok(membershipService.requestCancellation(id, request));
    }

    @PatchMapping("/{id}/reject-cancellation")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MembershipResponse> rejectCancellation(@PathVariable Long id, @Valid @RequestBody CancelRequest request) {
        return ApiResponse.ok(membershipService.rejectCancellation(id, request));
    }

    @PatchMapping("/{id}/freeze")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MembershipResponse> freeze(@PathVariable Long id, @RequestParam int days) {
        return ApiResponse.ok(membershipService.freeze(id, days));
    }

    @PatchMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Hủy Membership")
    public ResponseEntity<ApiResponse<MembershipResponse>> cancelMembership(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CancelRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Hủy Membership thành công", membershipService.cancelMembership(id, request)));
    }
}
