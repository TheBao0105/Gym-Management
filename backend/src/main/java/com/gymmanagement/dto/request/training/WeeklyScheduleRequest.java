package com.gymmanagement.dto.request.training;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

public record WeeklyScheduleRequest(
        @Valid @NotNull ScheduleRequest schedule,
        @NotEmpty(message = "Chọn ít nhất một thứ trong tuần") Set<@NotNull DayOfWeek> daysOfWeek,
        @NotNull(message = "Chọn ngày kết thúc lặp") LocalDate repeatUntil) {
}
