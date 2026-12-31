package com.gymmanagement.dto.request.membership;

import com.gymmanagement.enums.account.Gender;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateMemberRequest(
        Long userId,

        @Size(min = 2, max = 100, message = "Họ và tên phải từ 2 đến 100 ký tự")
        String fullName,

        @Email(message = "Email không đúng định dạng")
        @Size(max = 150, message = "Email tối đa 150 ký tự")
        String email,

        @Pattern(regexp = "^0\\d{9,10}$", message = "Số điện thoại phải bắt đầu bằng 0 và gồm 10-11 chữ số")
        String phone,

        @Size(min = 6, max = 100, message = "Mật khẩu phải từ 6 đến 100 ký tự")
        String password,

        @Size(max = 20, message = "Mã hội viên tối đa 20 ký tự")
        String memberCode,

        Gender gender,

        @Past(message = "Ngày sinh phải ở trong quá khứ")
        LocalDate dateOfBirth,

        @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự")
        String address,

        @Size(max = 100, message = "Tên người liên hệ khẩn cấp tối đa 100 ký tự")
        String emergencyContactName,

        @Pattern(regexp = "^0\\d{9,10}$", message = "SĐT liên hệ khẩn cấp phải bắt đầu bằng 0 và gồm 10-11 chữ số")
        String emergencyContactPhone,

        @DecimalMin(value = "50.0", message = "Chiều cao không hợp lệ")
        @DecimalMax(value = "250.0", message = "Chiều cao không hợp lệ")
        BigDecimal heightCm,

        @DecimalMin(value = "20.0", message = "Cân nặng không hợp lệ")
        @DecimalMax(value = "300.0", message = "Cân nặng không hợp lệ")
        BigDecimal weightKg,

        LocalDate joinDate,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String notes
) {
}
