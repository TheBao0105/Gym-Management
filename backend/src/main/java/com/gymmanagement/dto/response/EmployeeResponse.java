package com.gymmanagement.dto.response;

import com.gymmanagement.entity.Employee;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.EmployeeShift;
import com.gymmanagement.enums.EmployeeStatus;
import com.gymmanagement.enums.Gender;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;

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
