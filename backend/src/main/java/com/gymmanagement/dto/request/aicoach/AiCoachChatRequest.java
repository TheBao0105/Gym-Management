package com.gymmanagement.dto.request.aicoach;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiCoachChatRequest(
        @NotBlank(message = "Nội dung câu hỏi không được để trống")
        @Size(max = 2000, message = "Nội dung câu hỏi tối đa 2000 ký tự")
        String message,
        Long memberId,
        @Size(max = 200, message = "Ngữ cảnh trang tối đa 200 ký tự")
        String currentRoute
) {
    public AiCoachChatRequest(String message) {
        this(message, null, null);
    }
}
