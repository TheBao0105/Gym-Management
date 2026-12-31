package com.gymmanagement.dto.response.aicoach;

public record AiCoachChatResponse(
        ChatMessageResponse userMessage,
        ChatMessageResponse aiMessage
) {
}
