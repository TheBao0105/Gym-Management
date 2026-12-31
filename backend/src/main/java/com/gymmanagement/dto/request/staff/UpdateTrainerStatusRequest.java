package com.gymmanagement.dto.request.staff;

import com.gymmanagement.enums.staff.TrainerStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateTrainerStatusRequest(
        @NotNull(message = "Trạng thái HLV không được để trống")
        TrainerStatus status
) {
}
