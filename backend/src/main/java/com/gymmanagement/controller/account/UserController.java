package com.gymmanagement.controller.account;

import com.gymmanagement.dto.request.account.CreateUserRequest;
import com.gymmanagement.dto.request.account.UpdateUserRequest;
import com.gymmanagement.dto.request.account.UpdateUserRoleRequest;
import com.gymmanagement.dto.request.account.UpdateUserStatusRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.account.UserResponse;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.service.account.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/users")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Users", description = "Quản lý tài khoản hệ thống (ADMIN)")
public class UserController {

    private final UserService userService;

    @GetMapping
    @Operation(summary = "Danh sách tài khoản có tìm kiếm, lọc và phân trang")
    public ResponseEntity<ApiResponse<PageResponse<UserResponse>>> getUsers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                userService.getUsers(keyword, role, status, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết tài khoản theo ID")
    public ResponseEntity<ApiResponse<UserResponse>> getUserById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(userService.getUserById(id)));
    }

    @PostMapping
    @Operation(summary = "Tạo tài khoản mới")
    public ResponseEntity<ApiResponse<UserResponse>> createUser(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo tài khoản thành công", userService.createUser(request)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Cập nhật thông tin tài khoản")
    public ResponseEntity<ApiResponse<UserResponse>> updateUser(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật tài khoản thành công", userService.updateUser(id, request)));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Khóa hoặc mở khóa tài khoản")
    public ResponseEntity<ApiResponse<UserResponse>> updateUserStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật trạng thái tài khoản thành công", userService.updateUserStatus(id, request)));
    }

    @PatchMapping("/{id}/role")
    @Operation(summary = "Phân quyền vai trò tài khoản")
    public ResponseEntity<ApiResponse<UserResponse>> updateUserRole(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserRoleRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật vai trò tài khoản thành công", userService.updateUserRole(id, request)));
    }
}
