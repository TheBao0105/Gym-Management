package com.gymmanagement.dto.response;

import java.time.LocalDateTime;

public record TrainerScheduleItemResponse(
        Long scheduleId,
        String title,
        String roomName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        int capacity,
        int bookedCount,
        String status,
        boolean personalTraining
) {
}
