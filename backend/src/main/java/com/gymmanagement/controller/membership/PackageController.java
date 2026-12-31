package com.gymmanagement.controller.membership;

import com.gymmanagement.dto.request.membership.CreatePackageRequest;
import com.gymmanagement.dto.request.membership.UpdatePackageRequest;
import com.gymmanagement.dto.request.membership.UpdatePackageStatusRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.membership.PackageResponse;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.membership.PackageStatus;
import com.gymmanagement.service.membership.PackageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@Tag(name = "Gym Packages", description = "Quản lý mẫu gói tập phòng Gym")
public class PackageController {

    private final PackageService packageService;

    @GetMapping("/public/packages")
    @Operation(summary = "Danh sách gói đang mở bán cho khách chưa đăng nhập")
    public ResponseEntity<ApiResponse<PageResponse<PackageResponse.Offer>>> publicPackages(
            @RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok(ApiResponse.ok(packageService.getPublicPackages(page)));
    }

    @GetMapping("/packages")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Danh sách gói tập có tìm kiếm, lọc và phân trang")
    public ResponseEntity<ApiResponse<PageResponse<PackageResponse>>> getPackages(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) PackageStatus status,
            @RequestParam(required = false) PackageCategory category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                packageService.getPackages(keyword, status, category, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/packages/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Xem chi tiết gói tập")
    public ResponseEntity<ApiResponse<PackageResponse>> getPackageById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(packageService.getPackageById(id)));
    }

    @PostMapping("/packages")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Tạo gói tập mới (ADMIN)")
    public ResponseEntity<ApiResponse<PackageResponse>> createPackage(@Valid @RequestBody CreatePackageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo gói tập thành công", packageService.createPackage(request)));
    }

    @PutMapping("/packages/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cập nhật thông tin gói tập (ADMIN)")
    public ResponseEntity<ApiResponse<PackageResponse>> updatePackage(
            @PathVariable Long id,
            @Valid @RequestBody UpdatePackageRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật gói tập thành công", packageService.updatePackage(id, request)));
    }

    @PatchMapping("/packages/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Kích hoạt hoặc ngừng kinh doanh gói tập (ADMIN)")
    public ResponseEntity<ApiResponse<PackageResponse>> updatePackageStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdatePackageStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Cập nhật trạng thái gói tập thành công",
                packageService.updatePackageStatus(id, request)
        ));
    }

    @DeleteMapping("/packages/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xóa mềm gói tập chưa phát sinh Membership (ADMIN)")
    public ResponseEntity<ApiResponse<Void>> deletePackage(@PathVariable Long id) {
        packageService.deletePackage(id);
        return ResponseEntity.ok(ApiResponse.ok("Xóa gói tập thành công"));
    }
}
