package com.gymmanagement.dto.request.training;

import com.gymmanagement.enums.training.RoomStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateRoomStatusRequest(
        @NotNull(message = "Trạng thái phòng không được để trống")
        RoomStatus status
) {
}
