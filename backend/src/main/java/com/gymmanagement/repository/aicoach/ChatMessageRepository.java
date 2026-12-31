package com.gymmanagement.repository.aicoach;

import com.gymmanagement.entity.aicoach.ChatMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findTop6ByUserIdOrderByCreatedAtDescIdDesc(Long userId);

    Page<ChatMessage> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    void deleteByUserId(Long userId);
}
