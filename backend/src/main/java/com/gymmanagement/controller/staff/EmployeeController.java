package com.gymmanagement.controller.staff;

import com.gymmanagement.dto.request.staff.CreateEmployeeRequest;
import com.gymmanagement.dto.request.staff.UpdateEmployeeRequest;
import com.gymmanagement.dto.request.staff.UpdateEmployeeStatusRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.staff.EmployeeResponse;
import com.gymmanagement.enums.staff.EmployeeStatus;
import com.gymmanagement.service.staff.EmployeeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/employees")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Employees", description = "Quản lý hồ sơ nhân viên (ADMIN)")
public class EmployeeController {

    private final EmployeeService employeeService;

    @GetMapping
    @Operation(summary = "Danh sách nhân viên có tìm kiếm, lọc và phân trang")
    public ResponseEntity<ApiResponse<PageResponse<EmployeeResponse>>> getEmployees(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String position,
            @RequestParam(required = false) EmployeeStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                employeeService.getEmployees(keyword, position, status, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Xem chi tiết hồ sơ nhân viên")
    public ResponseEntity<ApiResponse<EmployeeResponse>> getEmployeeById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(employeeService.getEmployeeById(id)));
    }

    @PostMapping
    @Operation(summary = "Tạo hồ sơ nhân viên mới (tạo User mới hoặc gắn User EMPLOYEE sẵn có)")
    public ResponseEntity<ApiResponse<EmployeeResponse>> createEmployee(@Valid @RequestBody CreateEmployeeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo nhân viên thành công", employeeService.createEmployee(request)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Cập nhật hồ sơ nhân viên")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateEmployee(
            @PathVariable Long id,
            @Valid @RequestBody UpdateEmployeeRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật nhân viên thành công", employeeService.updateEmployee(id, request)));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Cập nhật trạng thái làm việc của nhân viên")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateEmployeeStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateEmployeeStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                "Cập nhật trạng thái nhân viên thành công",
                employeeService.updateEmployeeStatus(id, request)
        ));
    }
}
