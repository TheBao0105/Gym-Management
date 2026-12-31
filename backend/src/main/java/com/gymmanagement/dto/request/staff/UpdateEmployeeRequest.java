package com.gymmanagement.dto.request.staff;

import com.gymmanagement.enums.account.Gender;
import com.gymmanagement.enums.staff.EmployeeShift;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateEmployeeRequest(
        @NotBlank(message = "Họ và tên không được để trống")
        @Size(min = 2, max = 100, message = "Họ và tên phải từ 2 đến 100 ký tự")
        String fullName,

        @Pattern(regexp = "^0\\d{9,10}$", message = "Số điện thoại phải bắt đầu bằng 0 và gồm 10-11 chữ số")
        String phone,

        Gender gender,

        @Past(message = "Ngày sinh phải ở trong quá khứ")
        LocalDate dateOfBirth,

        @Size(max = 255, message = "Địa chỉ tối đa 255 ký tự")
        String address,

        @Size(max = 100, message = "Chức vụ tối đa 100 ký tự")
        String position,

        EmployeeShift shift,

        @DecimalMin(value = "0.0", message = "Lương phải lớn hơn hoặc bằng 0")
        BigDecimal salary,

        LocalDate hireDate,

        @Size(max = 1000, message = "Ghi chú tối đa 1000 ký tự")
        String notes
) {
}
