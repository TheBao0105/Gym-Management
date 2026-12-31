package com.gymmanagement.controller.staff;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.staff.TrainerPayrollRequest.*;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.staff.TrainerPayrollResponse;
import com.gymmanagement.service.staff.TrainerHoursService;
import com.gymmanagement.service.staff.TrainerPayrollService;
import java.util.List;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;

@RestController
@RequestMapping("/pt")
@RequiredArgsConstructor
public class TrainerPayrollController {
    private final TrainerPayrollService payroll;
    private final TrainerHoursService hours;

    @GetMapping("/trainers/{id}/hours")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<TrainerHoursService.Window>> hours(@PathVariable Long id) {
        return ApiResponse.ok(hours.hours(id));
    }

    @PostMapping("/trainers/{id}/hours")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<TrainerHoursService.Window>> addHours(@PathVariable Long id,
            @Valid @RequestBody TrainerHoursService.Window window) {
        return ApiResponse.ok(hours.change(id, window, null));
    }

    @DeleteMapping("/trainers/{id}/hours/{entry}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<TrainerHoursService.Window>> removeHours(@PathVariable Long id, @PathVariable Long entry) {
        return ApiResponse.ok(hours.change(id, null, entry));
    }

    @GetMapping("/my")
    @PreAuthorize("hasRole('TRAINER')")
    public ApiResponse<TrainerPayrollResponse> myCalendar(@RequestParam YearMonth month) {
        return ApiResponse.ok(payroll.overview(null, month));
    }

    @GetMapping("/trainers/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<TrainerPayrollResponse> overview(@PathVariable Long id, @RequestParam YearMonth month) {
        return ApiResponse.ok(payroll.overview(id, month));
    }

    @PutMapping("/trainers/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> configure(@PathVariable Long id, @Valid @RequestBody Settings settings) {
        payroll.configure(id, settings);
        return ApiResponse.ok("Đã lưu cấu hình PT");
    }

    @PutMapping("/trainers/{id}/packages")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> assignPackages(@PathVariable Long id, @Valid @RequestBody PackageSelection selection) {
        payroll.assignPackages(id, selection);
        return ApiResponse.ok("Đã lưu gói PT đảm nhận");
    }

    @PostMapping("/bookings/{id}/report")
    @PreAuthorize("hasRole('TRAINER')")
    public ApiResponse<Void> report(@PathVariable Long id, @Valid @RequestBody Attendance request) {
        payroll.report(id, request);
        return ApiResponse.ok("Đã gửi báo cáo");
    }

    @PostMapping("/bookings/{id}/confirm")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    public ApiResponse<Void> confirm(@PathVariable Long id) {
        payroll.confirm(id);
        return ApiResponse.ok("Đã xác nhận buổi tập");
    }

    @PostMapping("/bookings/{id}/trainer-absent")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> trainerAbsent(@PathVariable Long id, @Valid @RequestBody CancelRequest request) {
        payroll.trainerAbsent(id, request.reason());
        return ApiResponse.ok("Đã trả buổi cho hội viên, không tính công.");
    }

    @PostMapping("/bookings/{id}/verify")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> verify(@PathVariable Long id, @Valid @RequestBody Attendance request) {
        payroll.override(id, request);
        return ApiResponse.ok("Đã xác minh buổi PT");
    }
}
