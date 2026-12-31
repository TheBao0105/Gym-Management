package com.gymmanagement.dto.response;

import com.gymmanagement.enums.TrainerLevel;
import com.gymmanagement.entity.Trainer;
import com.gymmanagement.enums.TrainerStatus;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

public record TrainerResponse(
        Long id,
        String code,
        String fullName,
        String nickname,
        String phone,
        String email,
        List<String> specialties,
        List<String> certifications,
        String bio,
        Integer experienceYears,
        TrainerLevel trainerLevel,
        String avatarUrl,
        TrainerStatus status,
        boolean ptBookingReady,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static TrainerResponse from(Trainer t) {
        return new TrainerResponse(
                t.getId(),
                t.getCode(),
                t.getFullName(),
                t.getNickname(),
                t.getPhone(),
                t.getEmail(),
                splitLines(t.getSpecialties()),
                splitLines(t.getCertifications()),
                t.getBio(),
                t.getExperienceYears(),
                t.getTrainerLevel(),
                t.getAvatarUrl(),
                t.getStatus(),
                t.canTakePersonalBookings(),
                t.getCreatedAt(),
                t.getUpdatedAt()
        );
    }

    private static List<String> splitLines(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split("\\r?\\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
