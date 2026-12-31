package com.gymmanagement.controller.aicoach;

import com.gymmanagement.dto.request.aicoach.AiCoachChatRequest;
import com.gymmanagement.dto.response.ApiResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.dto.response.aicoach.AiCoachChatResponse;
import com.gymmanagement.dto.response.aicoach.ChatMessageResponse;
import com.gymmanagement.service.aicoach.AiCoachService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/ai-coach")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
@Tag(name = "AI Coach", description = "Chatbot tư vấn tập luyện & dinh dưỡng tích hợp Google Gemini")
public class AiCoachController {

    private final AiCoachService aiCoachService;

    @PostMapping("/chat")
    @Operation(summary = "Gửi câu hỏi tới AI Coach và lưu lịch sử trò chuyện")
    public ResponseEntity<ApiResponse<AiCoachChatResponse>> chat(@Valid @RequestBody AiCoachChatRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(aiCoachService.chat(request)));
    }

    @GetMapping("/history")
    @Operation(summary = "Xem lịch sử trò chuyện AI Coach của tài khoản hiện tại")
    public ResponseEntity<ApiResponse<PageResponse<ChatMessageResponse>>> getHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.ok(aiCoachService.getHistory(page, size)));
    }

    @DeleteMapping("/history")
    @Operation(summary = "Xóa lịch sử trò chuyện AI Coach của tài khoản hiện tại")
    public ResponseEntity<ApiResponse<Void>> clearHistory() {
        aiCoachService.clearHistory();
        return ResponseEntity.ok(ApiResponse.ok("Đã xóa lịch sử trò chuyện"));
    }
}
