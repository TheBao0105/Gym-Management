package com.gymmanagement.dto.response;

public record AiCoachChatResponse(
        ChatMessageResponse userMessage,
        ChatMessageResponse aiMessage
) {
}
