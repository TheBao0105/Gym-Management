package com.gymmanagement.service;

import com.gymmanagement.dto.request.AiCoachChatRequest;
import com.gymmanagement.dto.response.AiCoachChatResponse;
import com.gymmanagement.dto.response.ChatMessageResponse;
import com.gymmanagement.dto.response.PageResponse;
import com.gymmanagement.entity.ChatMessage;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.ChatSender;
import com.gymmanagement.enums.PackageStatus;
import com.gymmanagement.exception.ResourceNotFoundException;
import com.gymmanagement.repository.ChatMessageRepository;
import com.gymmanagement.repository.PackageRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AiCoachService {

    private static final String SYSTEM_PROMPT_TEMPLATE = """
            Bạn là Apex AI Coach – trợ lý huấn luyện thông minh của phòng Gym duy nhất Apex Gym.
            Nhiệm vụ của bạn:
            - Tư vấn bài tập, giải thích kỹ thuật tập luyện an toàn và gợi ý lịch tập cơ bản.
            - Tư vấn dinh dưỡng thể thao ở mức thông tin chung (calo, macro, bữa ăn).
            - Giải đáp về các gói tập và dịch vụ hiện có tại phòng gym.

            QUY TẮC BẮT BUỘC:
            - Trả lời bằng tiếng Việt rõ ràng, súc tích, thân thiện.
            - TUYỆT ĐỐI KHÔNG đưa ra chẩn đoán y tế, không kê đơn thuốc và không thay thế tư vấn của bác sĩ.
              Nếu người dùng hỏi về bệnh lý, đau nhức nghiêm trọng hoặc chấn thương, hãy khuyên họ tham khảo ý kiến bác sĩ hoặc chuyên gia y tế.
            - Chỉ tư vấn dựa trên danh sách gói tập hiện có dưới đây (nếu được hỏi về gói tập):
            %s
            """;

    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final PackageRepository packageRepository;
    private final GeminiClient geminiClient;

    @Transactional
    public AiCoachChatResponse chat(AiCoachChatRequest request) {
        Long userId = SecurityUtils.getCurrentUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản"));

        String prompt = request.message().trim();

        List<ChatMessage> recentDesc = chatMessageRepository.findTop20ByUserIdOrderByCreatedAtDesc(userId);
        List<ChatMessage> historyAsc = new ArrayList<>(recentDesc);
        Collections.reverse(historyAsc);

        String systemInstruction = buildSystemInstruction();
        String aiReplyText = geminiClient.generateReply(systemInstruction, historyAsc, prompt);

        ChatMessage userMsg = new ChatMessage();
        userMsg.setUser(user);
        userMsg.setSender(ChatSender.USER);
        userMsg.setContent(prompt);
        ChatMessage savedUserMsg = chatMessageRepository.save(userMsg);

        ChatMessage aiMsg = new ChatMessage();
        aiMsg.setUser(user);
        aiMsg.setSender(ChatSender.AI);
        aiMsg.setContent(aiReplyText);
        ChatMessage savedAiMsg = chatMessageRepository.save(aiMsg);

        return new AiCoachChatResponse(
                ChatMessageResponse.from(savedUserMsg),
                ChatMessageResponse.from(savedAiMsg)
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<ChatMessageResponse> getHistory(int page, int size) {
        Long userId = SecurityUtils.getCurrentUserId();
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100));
        Page<ChatMessageResponse> result = chatMessageRepository
                .findByUserIdOrderByCreatedAtDesc(userId, pageable)
                .map(ChatMessageResponse::from);
        return PageResponse.from(result);
    }

    @Transactional
    public void clearHistory() {
        chatMessageRepository.deleteByUserId(SecurityUtils.getCurrentUserId());
    }

    private String buildSystemInstruction() {
        List<GymPackage> activePackages = packageRepository
                .searchPackages(null, PackageStatus.ACTIVE, null, PageRequest.of(0, 20))
                .getContent();

        String packageSummary = activePackages.isEmpty()
                ? "(Hiện chưa có gói tập nào)"
                : activePackages.stream()
                        .map(p -> String.format("- %s (%s): %s VND / %d ngày (%d tháng), %d buổi PT",
                                p.getName(), p.getCode(), p.getPrice().toPlainString(),
                                p.getDurationDays(), p.getDurationMonths(), p.getPtSessionsIncluded()))
                        .collect(Collectors.joining("\n"));

        return String.format(SYSTEM_PROMPT_TEMPLATE, packageSummary);
    }
}
