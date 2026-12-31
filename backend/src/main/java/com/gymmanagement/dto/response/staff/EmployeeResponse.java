package com.gymmanagement.dto.response.staff;

import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.staff.Employee;
import com.gymmanagement.enums.account.Gender;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.enums.staff.EmployeeShift;
import com.gymmanagement.enums.staff.EmployeeStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record EmployeeResponse(
        Long id,
        String employeeCode,
        String fullName,
        String email,
        String phone,
        Gender gender,
        LocalDate dateOfBirth,
        String address,
        String position,
        EmployeeShift shift,
        BigDecimal salary,
        LocalDate hireDate,
        EmployeeStatus status,
        String notes,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        LinkedAccountInfo account
) {
    public record LinkedAccountInfo(
            Long userId,
            String email,
            Role role,
            UserStatus status
    ) {
    }

    public static EmployeeResponse from(Employee employee) {
        User user = employee.getUser();
        return new EmployeeResponse(
                employee.getId(),
                employee.getEmployeeCode(),
                user.getFullName(),
                user.getEmail(),
                user.getPhone(),
                employee.getGender(),
                employee.getDateOfBirth(),
                employee.getAddress(),
                employee.getPosition(),
                employee.getShift(),
                employee.getSalary(),
                employee.getHireDate(),
                employee.getStatus(),
                employee.getNotes(),
                employee.getCreatedAt(),
                employee.getUpdatedAt(),
                new LinkedAccountInfo(user.getId(), user.getEmail(), user.getRole(), user.getStatus())
        );
    }
}
