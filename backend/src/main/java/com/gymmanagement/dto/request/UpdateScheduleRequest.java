package com.gymmanagement.dto.request;

import com.gymmanagement.enums.ScheduleIntensity;
import jakarta.validation.constraints.*;

import java.time.LocalDateTime;

public record UpdateScheduleRequest(
        @NotBlank(message = "Tiêu đề lịch tập không được để trống")
        @Size(min = 2, max = 150, message = "Tiêu đề phải từ 2 đến 150 ký tự")
        String title,

        @Size(max = 30, message = "Danh mục tối đa 30 ký tự")
        String category,

        ScheduleIntensity intensity,

        @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự")
        String description,

        @NotNull(message = "Phòng tập không được để trống")
        Long roomId,

        Long trainerId,

        @NotNull(message = "Thời gian bắt đầu không được để trống")
        LocalDateTime startTime,

        @NotNull(message = "Thời gian kết thúc không được để trống")
        LocalDateTime endTime,

        @NotNull(message = "Sức chứa không được để trống")
        @Positive(message = "Sức chứa phải lớn hơn 0")
        Integer capacity
) {
}
