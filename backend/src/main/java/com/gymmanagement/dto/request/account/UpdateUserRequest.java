package com.gymmanagement.dto.request.account;

import com.gymmanagement.enums.account.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateUserRequest(
        @NotBlank(message = "Họ và tên không được để trống")
        @Size(min = 2, max = 100, message = "Họ và tên phải từ 2 đến 100 ký tự")
        String fullName,

        @Pattern(regexp = "^0\\d{9,10}$", message = "Số điện thoại phải bắt đầu bằng 0 và gồm 10-11 chữ số")
        String phone,

        @Size(max = 500, message = "Avatar URL tối đa 500 ký tự")
        String avatarUrl,
        Role role
) {
    public UpdateUserRequest(String fullName, String phone, String avatarUrl) {
        this(fullName, phone, avatarUrl, null);
    }
}
