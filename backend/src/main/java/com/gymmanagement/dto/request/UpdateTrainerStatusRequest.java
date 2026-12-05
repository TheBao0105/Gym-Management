package com.gymmanagement.dto.request;

import com.gymmanagement.enums.TrainerStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateTrainerStatusRequest(
        @NotNull(message = "Trạng thái HLV không được để trống")
        TrainerStatus status
) {
}
