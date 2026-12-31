package com.gymmanagement.controller.staff;

import com.gymmanagement.dto.request.staff.CreateTrainerRequest;
import com.gymmanagement.dto.request.staff.UpdateTrainerRequest;
import com.gymmanagement.dto.request.staff.UpdateTrainerStatusRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.staff.TrainerResponse;
import com.gymmanagement.dto.response.staff.TrainerScheduleItemResponse;
import com.gymmanagement.enums.staff.TrainerStatus;
import com.gymmanagement.service.staff.TrainerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/trainers")
@RequiredArgsConstructor
@Tag(name = "Trainers", description = "Quản lý huấn luyện viên")
public class TrainerController {

    private final TrainerService trainerService;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Danh sách huấn luyện viên có tìm kiếm, lọc và phân trang")
    public ResponseEntity<ApiResponse<PageResponse<TrainerResponse>>> getTrainers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String specialty,
            @RequestParam(required = false) TrainerStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
                trainerService.getTrainers(keyword, specialty, status, page, size, sortBy, sortDir)
        ));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Xem chi tiết huấn luyện viên")
    public ResponseEntity<ApiResponse<TrainerResponse>> getTrainerById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(trainerService.getTrainerById(id)));
    }

    @GetMapping("/{id}/schedules")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE', 'MEMBER')")
    @Operation(summary = "Xem lịch làm việc / lịch dạy của huấn luyện viên")
    public ResponseEntity<ApiResponse<List<TrainerScheduleItemResponse>>> getTrainerSchedules(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok(trainerService.getTrainerSchedules(id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Tạo huấn luyện viên mới")
    public ResponseEntity<ApiResponse<TrainerResponse>> createTrainer(@Valid @RequestBody CreateTrainerRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Tạo huấn luyện viên thành công", trainerService.createTrainer(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Cập nhật thông tin huấn luyện viên")
    public ResponseEntity<ApiResponse<TrainerResponse>> updateTrainer(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTrainerRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật huấn luyện viên thành công", trainerService.updateTrainer(id, request)));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'EMPLOYEE')")
    @Operation(summary = "Cập nhật trạng thái làm việc của huấn luyện viên")
    public ResponseEntity<ApiResponse<TrainerResponse>> updateTrainerStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTrainerStatusRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("Cập nhật trạng thái huấn luyện viên thành công", trainerService.updateTrainerStatus(id, request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Xóa mềm huấn luyện viên (ADMIN)")
    public ResponseEntity<ApiResponse<Void>> deleteTrainer(@PathVariable Long id) {
        trainerService.deleteTrainer(id);
        return ResponseEntity.ok(ApiResponse.ok("Xóa huấn luyện viên thành công"));
    }
}
