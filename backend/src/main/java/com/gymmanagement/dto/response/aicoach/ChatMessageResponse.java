package com.gymmanagement.dto.response.aicoach;

import com.gymmanagement.entity.aicoach.ChatMessage;
import com.gymmanagement.enums.aicoach.ChatSender;

import java.time.LocalDateTime;
import java.util.List;

public record ChatMessageResponse(
        Long id,
        ChatSender sender,
        String content,
        LocalDateTime createdAt,
        List<String> sources
) {
    public static ChatMessageResponse from(ChatMessage msg) {
        return new ChatMessageResponse(msg.getId(), msg.getSender(), msg.getContent(), msg.getCreatedAt(),
                msg.getSources() == null ? List.of() : msg.getSources().lines().toList());
    }
}
