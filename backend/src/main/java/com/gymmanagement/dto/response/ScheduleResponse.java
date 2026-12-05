package com.gymmanagement.dto.response;

import com.gymmanagement.entity.Room;
import com.gymmanagement.entity.Schedule;
import com.gymmanagement.entity.Trainer;
import com.gymmanagement.enums.ScheduleIntensity;
import com.gymmanagement.enums.ScheduleStatus;

import java.time.LocalDateTime;

public record ScheduleResponse(
        Long id,
        String title,
        String category,
        ScheduleIntensity intensity,
        String description,
        Long roomId,
        String roomCode,
        String roomName,
        Long trainerId,
        String trainerCode,
        String trainerName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Integer capacity,
        Integer bookedCount,
        int availableSpots,
        ScheduleStatus status,
        String cancelReason,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ScheduleResponse from(Schedule s) {
        Room room = s.getRoom();
        Trainer trainer = s.getTrainer();
        int available = Math.max(0, s.getCapacity() - s.getBookedCount());
        return new ScheduleResponse(
                s.getId(),
                s.getTitle(),
                s.getCategory(),
                s.getIntensity(),
                s.getDescription(),
                room.getId(),
                room.getCode(),
                room.getName(),
                trainer != null ? trainer.getId() : null,
                trainer != null ? trainer.getCode() : null,
                trainer != null ? trainer.getFullName() : null,
                s.getStartTime(),
                s.getEndTime(),
                s.getCapacity(),
                s.getBookedCount(),
                available,
                s.getStatus(),
                s.getCancelReason(),
                s.getCreatedAt(),
                s.getUpdatedAt()
        );
    }
}
