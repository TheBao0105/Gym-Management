package com.gymmanagement.dto.request;

import com.gymmanagement.enums.RoomStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateRoomStatusRequest(
        @NotNull(message = "Trạng thái phòng không được để trống")
        RoomStatus status
) {
}
