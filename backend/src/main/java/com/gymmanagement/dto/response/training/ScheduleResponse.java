package com.gymmanagement.dto.response.training;

import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.entity.training.Room;
import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.enums.membership.PackageCategory;
import com.gymmanagement.enums.staff.TrainerLevel;
import com.gymmanagement.enums.training.ScheduleIntensity;
import com.gymmanagement.enums.training.ScheduleStatus;
import java.util.Arrays;
import java.util.List;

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
        List<PackageCategory> eligibleCategories,
        List<Long> ptPackageIds,
        boolean ptBookingReady,
        TrainerLevel trainerLevel,
        Long trainerId,
        String trainerCode,
        String trainerName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Integer capacity,
        boolean personalTraining,
        Integer bookedCount,
        int availableSpots,
        ScheduleStatus status,
        String cancelReason,
        LocalDateTime createdAt,
        LocalDateTime updatedAt, String seriesId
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
                Arrays.stream(PackageCategory.values()).filter(c -> c.permits(room.getRoomType(),
                        s.isPersonalTraining(), trainer == null ? null : trainer.getTrainerLevel())).toList(),
                s.isPersonalTraining() && trainer != null && !trainer.isAllPtPackages()
                        ? trainer.getPtPackageIds().stream().sorted().toList() : null,
                s.isPersonalTraining() && trainer != null && trainer.canTakePersonalBookings(),
                trainer == null ? null : trainer.getTrainerLevel(),
                trainer != null ? trainer.getId() : null,
                trainer != null ? trainer.getCode() : null,
                trainer != null ? trainer.getFullName() : null,
                s.getStartTime(),
                s.getEndTime(),
                s.getCapacity(),
                s.isPersonalTraining(),
                s.getBookedCount(),
                available,
                s.getStatus(),
                s.getCancelReason(),
                s.getCreatedAt(),
                s.getUpdatedAt(), s.getSeriesId()
        );
    }
}
