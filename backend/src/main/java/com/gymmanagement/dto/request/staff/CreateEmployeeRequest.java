package com.gymmanagement.dto.request.staff;

import com.gymmanagement.enums.account.Gender;
import com.gymmanagement.enums.staff.EmployeeShift;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateEmployeeRequest(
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

        @Size(max = 20, message = "Mã nhân viên tối đa 20 ký tự")
        String employeeCode,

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
