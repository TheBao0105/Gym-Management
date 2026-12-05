package com.gymmanagement.dto.request;

import com.gymmanagement.enums.MemberStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateMemberStatusRequest(
        @NotNull(message = "Trạng thái hội viên không được để trống")
        MemberStatus status,

        Boolean lockUserAccount
) {
}
