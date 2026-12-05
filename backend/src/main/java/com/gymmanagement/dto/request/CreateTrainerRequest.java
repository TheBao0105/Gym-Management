package com.gymmanagement.dto.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

public record CreateTrainerRequest(
        @Size(max = 20, message = "Mã HLV tối đa 20 ký tự")
        String code,

        @NotBlank(message = "Họ và tên không được để trống")
        @Size(min = 2, max = 100, message = "Họ và tên phải từ 2 đến 100 ký tự")
        String fullName,

        @Size(max = 100, message = "Biệt danh tối đa 100 ký tự")
        String nickname,

        @Pattern(regexp = "^0\\d{9,10}$", message = "Số điện thoại phải bắt đầu bằng 0 và gồm 10-11 chữ số")
        String phone,

        @Email(message = "Email không đúng định dạng")
        @Size(max = 150, message = "Email tối đa 150 ký tự")
        String email,

        List<String> specialties,
        List<String> certifications,

        @Size(max = 2000, message = "Giới thiệu tối đa 2000 ký tự")
        String bio,

        @Min(value = 0, message = "Số năm kinh nghiệm không được âm")
        Integer experienceYears,

        @DecimalMin(value = "0.0", message = "Mức phí theo giờ không được âm")
        BigDecimal hourlyRate,

        @Size(max = 500, message = "Avatar URL tối đa 500 ký tự")
        String avatarUrl
) {
}
