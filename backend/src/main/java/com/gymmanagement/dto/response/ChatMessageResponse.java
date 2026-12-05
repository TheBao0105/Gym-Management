package com.gymmanagement.dto.response;

import com.gymmanagement.entity.ChatMessage;
import com.gymmanagement.enums.ChatSender;

import java.time.LocalDateTime;

public record ChatMessageResponse(
        Long id,
        ChatSender sender,
        String content,
        LocalDateTime createdAt
) {
    public static ChatMessageResponse from(ChatMessage msg) {
        return new ChatMessageResponse(msg.getId(), msg.getSender(), msg.getContent(), msg.getCreatedAt());
    }
}
