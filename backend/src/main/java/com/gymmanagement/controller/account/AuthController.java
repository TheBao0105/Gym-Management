package com.gymmanagement.controller.account;

import com.gymmanagement.dto.request.account.ChangePasswordRequest;
import com.gymmanagement.dto.request.account.LoginRequest;
import com.gymmanagement.dto.request.account.RefreshTokenRequest;
import com.gymmanagement.dto.request.account.RegisterRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.account.AuthResponse;
import com.gymmanagement.dto.response.account.UserSummaryResponse;
import com.gymmanagement.exception.BadRequestException;
import com.gymmanagement.service.account.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.access.prepost.PreAuthorize;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Đăng nhập, đăng ký, JWT & quản lý phiên")
public class AuthController {

    private final AuthService authService;

    public record Reset(@NotBlank @Email @Size(max=150) String email,
                        @NotBlank @Size(max=64) String code,
                        @NotBlank @Size(min=6,max=72) String password) {}

    public record SetPassword(@NotBlank @Size(min = 6, max = 72) String newPassword) {}

    @PutMapping("/users/{id}/password")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Đặt mật khẩu cho nhân viên, PT hoặc hội viên")
    public ApiResponse<Void> setPassword(@PathVariable long id, @Valid @RequestBody SetPassword request) {
        authService.setUserPassword(id, request.newPassword());
        return ApiResponse.ok("Đã đặt mật khẩu");
    }

    @PostMapping("/reset-code/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<String>> issue(@PathVariable long id) {
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(ApiResponse.ok("Mã có hiệu lực 10 phút", authService.issueResetCode(id)));
    }

    @PostMapping("/reset-password")
    public ApiResponse<Boolean> redeem(@Valid @RequestBody Reset data) {
        if (!authService.redeem(data.email(), data.code(), data.password()))
            throw new BadRequestException("Email hoặc mã đặt lại không hợp lệ, đã sử dụng hoặc hết hạn");
        return ApiResponse.ok(true);
    }

    @PostMapping("/login")
    @Operation(summary = "Đăng nhập bằng email và mật khẩu")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Đăng nhập thành công", authService.login(request)));
    }

    @PostMapping("/register")
    @Operation(summary = "Đăng ký tài khoản hội viên mới")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Đăng ký thành công", authService.register(request)));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Làm mới Access Token bằng Refresh Token")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Làm mới token thành công", authService.refresh(request)));
    }

    @PostMapping("/logout")
    @Operation(summary = "Đăng xuất và thu hồi Refresh Token")
    public ResponseEntity<ApiResponse<Void>> logout(@RequestBody(required = false) RefreshTokenRequest request) {
        authService.logout(request);
        return ResponseEntity.ok(ApiResponse.ok("Đăng xuất thành công"));
    }

    @GetMapping("/me")
    @Operation(summary = "Lấy thông tin tài khoản hiện tại")
    public ResponseEntity<ApiResponse<UserSummaryResponse>> me() {
        return ResponseEntity.ok(ApiResponse.ok(authService.getCurrentUser()));
    }

    @PutMapping("/change-password")
    @Operation(summary = "Đổi mật khẩu tài khoản hiện tại")
    public ResponseEntity<ApiResponse<Void>> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(request);
        return ResponseEntity.ok(ApiResponse.ok("Đổi mật khẩu thành công"));
    }
}
