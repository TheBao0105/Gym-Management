package com.gymmanagement.dto.request.training;

import com.gymmanagement.enums.training.RoomType;
import jakarta.validation.constraints.*;

import java.util.List;

public record CreateRoomRequest(
        @Size(max = 30, message = "Mã phòng tối đa 30 ký tự")
        String code,

        @NotBlank(message = "Tên phòng không được để trống")
        @Size(min = 2, max = 150, message = "Tên phòng phải từ 2 đến 150 ký tự")
        String name,

        RoomType roomType,

        @Size(max = 1000, message = "Mô tả tối đa 1000 ký tự")
        String description,

        @NotNull(message = "Sức chứa không được để trống")
        @Positive(message = "Sức chứa phải lớn hơn 0")
        Integer capacity,

        @Min(value = 0, message = "Số lượng thiết bị không được âm")
        Integer equipmentCount,

        List<String> equipmentHighlights
) {
}
