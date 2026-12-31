package com.gymmanagement.controller.membership;

import com.gymmanagement.dto.request.membership.CreateMemberRequest;
import com.gymmanagement.dto.request.membership.UpdateMemberRequest;
import com.gymmanagement.dto.request.membership.UpdateMemberStatusRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.membership.MemberQrResponse;
import com.gymmanagement.dto.response.membership.MemberResponse;
import com.gymmanagement.enums.account.Gender;
import com.gymmanagement.enums.membership.MemberStatus;
import com.gymmanagement.service.membership.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/members")
@RequiredArgsConstructor
@Tag(name = "Members", description = "Quản lý hồ sơ hội viên")
public class MemberController {

    private final MemberService memberService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Danh sách hội viên có tìm kiếm, lọc và phân trang")
    public ResponseEntity<ApiResponse<PageResponse<MemberResponse>>> getMembers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) MemberStatus status,
            @RequestParam(required = false) Gender gender,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                memberService.getMembers(keyword, status, gender, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('MEMBER')")
    @Operation(summary = "Hội viên xem hồ sơ cá nhân")
    public ResponseEntity<ApiResponse<MemberResponse>> getMyProfile() {
        return ResponseEntity.ok(ApiResponse.ok(memberService.getMyProfile()));
    }

    @PutMapping("/me")
    @PreAuthorize("hasRole('MEMBER')")
    @Operation(summary = "Hội viên cập nhật hồ sơ cá nhân")
    public ResponseEntity<ApiResponse<MemberResponse>> updateMyProfile(@Valid @RequestBody UpdateMemberRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật hồ sơ thành công", memberService.updateMyProfile(request)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Xem chi tiết hồ sơ hội viên")
    public ResponseEntity<ApiResponse<MemberResponse>> getMemberById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(memberService.getMemberById(id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Tạo hồ sơ hội viên mới")
    public ResponseEntity<ApiResponse<MemberResponse>> createMember(@Valid @RequestBody CreateMemberRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo hội viên thành công", memberService.createMember(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Cập nhật thông tin hồ sơ hội viên")
    public ResponseEntity<ApiResponse<MemberResponse>> updateMember(
            @PathVariable Long id,
            @Valid @RequestBody UpdateMemberRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật hội viên thành công", memberService.updateMember(id, request)));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cập nhật trạng thái hội viên (ADMIN)")
    public ResponseEntity<ApiResponse<MemberResponse>> updateMemberStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateMemberStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Cập nhật trạng thái hội viên thành công",
                memberService.updateMemberStatus(id, request)
        ));
    }

    @GetMapping("/{id}/qr")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Xem hoặc khởi tạo mã QR Check-in hiện tại của hội viên")
    public ResponseEntity<ApiResponse<MemberQrResponse>> getMemberQr(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(memberService.getOrInitMemberQr(id)));
    }

    @PostMapping("/{id}/qr/generate")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Tạo mới hoặc cấp lại mã QR Check-in duy nhất cho hội viên (vô hiệu hóa mã cũ)")
    public ResponseEntity<ApiResponse<MemberQrResponse>> generateMemberQr(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Tạo mã QR hội viên thành công", memberService.generateMemberQr(id)));
    }
}
