package com.gymmanagement.dto.response.training;

import com.gymmanagement.entity.training.Room;
import com.gymmanagement.enums.training.RoomStatus;
import com.gymmanagement.enums.training.RoomType;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

public record RoomResponse(
        Long id,
        String code,
        String name,
        RoomType roomType,
        String description,
        Integer capacity,
        Integer equipmentCount,
        List<String> equipmentHighlights,
        RoomStatus status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static RoomResponse from(Room room) {
        List<String> highlights = room.getEquipmentHighlights() == null || room.getEquipmentHighlights().isBlank()
                ? List.of()
                : Arrays.stream(room.getEquipmentHighlights().split("\\r?\\n"))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();

        return new RoomResponse(
                room.getId(),
                room.getCode(),
                room.getName(),
                room.getRoomType(),
                room.getDescription(),
                room.getCapacity(),
                room.getEquipmentCount(),
                highlights,
                room.getStatus(),
                room.getCreatedAt(),
                room.getUpdatedAt()
        );
    }
}
