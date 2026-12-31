package com.gymmanagement.controller.training;

import com.gymmanagement.dto.request.CancelRequest;
import com.gymmanagement.dto.request.training.ScheduleRequest;
import com.gymmanagement.dto.request.training.WeeklyScheduleRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.training.ScheduleResponse;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.training.ScheduleStatus;
import com.gymmanagement.service.training.ScheduleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/schedules")
@RequiredArgsConstructor
@Tag(name = "Schedules", description = "Quản lý lịch tập & lớp học")
public class ScheduleController {

    private final ScheduleService scheduleService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Danh sách lịch tập có tìm kiếm, lọc và phân trang")
    public ResponseEntity<ApiResponse<PageResponse<ScheduleResponse>>> getSchedules(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) Long trainerId,
            @RequestParam(required = false) ScheduleStatus status,
            @RequestParam(required = false) Boolean personalTraining,
            @RequestParam(required = false) PackageCategory tier,
            @RequestParam(required = false) Long packageId,
            @RequestParam(defaultValue = "false") boolean availableOnly,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime fromTime,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime toTime,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "startTime") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                scheduleService.getSchedules(keyword, roomId, trainerId, status, fromTime, toTime,
                        personalTraining, availableOnly, tier, packageId, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Xem chi tiết lịch tập")
    public ResponseEntity<ApiResponse<ScheduleResponse>> getScheduleById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.getScheduleById(id)));
    }

    @PostMapping("/weekly")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    public ResponseEntity<ApiResponse<List<ScheduleResponse>>> createWeeklySchedules(
            @Valid @RequestBody WeeklyScheduleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Đã tạo lịch tập hằng tuần", scheduleService.createWeeklySchedules(request)));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Tạo lịch tập mới")
    public ResponseEntity<ApiResponse<ScheduleResponse>> createSchedule(@Valid @RequestBody ScheduleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo lịch tập thành công", scheduleService.createSchedule(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Cập nhật lịch tập")
    public ResponseEntity<ApiResponse<ScheduleResponse>> updateSchedule(
            @PathVariable Long id,
            @RequestParam(defaultValue = "ONE") ScheduleService.Scope scope,
            @Valid @RequestBody ScheduleRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật lịch tập thành công", scheduleService.edit(id, request, scope)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Hủy lịch tập")
    public ResponseEntity<ApiResponse<ScheduleResponse>> cancelSchedule(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) CancelRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Hủy lịch tập thành công", scheduleService.cancelSchedule(id, request)));
    }
}
