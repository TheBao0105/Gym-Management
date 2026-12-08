package com.gymmanagement.service;

import com.gymmanagement.dto.request.AiCoachChatRequest;
import com.gymmanagement.dto.response.AiCoachChatResponse;
import com.gymmanagement.entity.ChatMessage;
import com.gymmanagement.entity.GymPackage;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.ChatSender;
import com.gymmanagement.enums.PackageStatus;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.repository.ChatMessageRepository;
import com.gymmanagement.repository.MemberRepository;
import com.gymmanagement.repository.MembershipRepository;
import com.gymmanagement.repository.PackageRepository;
import com.gymmanagement.repository.ScheduleRepository;
import com.gymmanagement.repository.TrainerRepository;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiCoachServiceTest {

    @Mock
    private ChatMessageRepository chatMessageRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private PackageRepository packageRepository;
    @Mock
    private GeminiClient geminiClient;

    @InjectMocks
    private AiCoachService aiCoachService;

    private User memberUser;

    @BeforeEach
    void setUp() {
        memberUser = new User();
        memberUser.setId(3L);
        memberUser.setEmail("m@apex.gym");
        memberUser.setPasswordHash("h");
        memberUser.setFullName("Member");
        memberUser.setRole(Role.MEMBER);
        memberUser.setStatus(UserStatus.ACTIVE);

        CustomUserDetails details = new CustomUserDetails(memberUser);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void chatCallsGeminiWithMedicalDisclaimerPromptAndSavesBothMessages() {
        GymPackage pkg = new GymPackage();
        pkg.setCode("FIT-03M");
        pkg.setName("Standard Fit");
        pkg.setPrice(new BigDecimal("2400000"));
        pkg.setDurationDays(90);
        pkg.setDurationMonths(3);
        pkg.setPtSessionsIncluded(1);

        when(userRepository.findById(3L)).thenReturn(Optional.of(memberUser));
        when(chatMessageRepository.findTop20ByUserIdOrderByCreatedAtDesc(3L)).thenReturn(List.of());
        when(packageRepository.searchPackages(isNull(), eq(PackageStatus.ACTIVE), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(pkg)));
        when(geminiClient.generateReply(anyString(), anyList(), eq("Gợi ý lịch tập 4 ngày/tuần")))
                .thenReturn("Bạn có thể tập Upper/Lower 4 ngày/tuần.");
        when(chatMessageRepository.save(any(ChatMessage.class))).thenAnswer(inv -> {
            ChatMessage m = inv.getArgument(0);
            m.setId(m.getSender() == ChatSender.USER ? 1L : 2L);
            return m;
        });

        AiCoachChatResponse res = aiCoachService.chat(new AiCoachChatRequest("Gợi ý lịch tập 4 ngày/tuần"));

        assertThat(res.userMessage().sender()).isEqualTo(ChatSender.USER);
        assertThat(res.aiMessage().sender()).isEqualTo(ChatSender.AI);
        assertThat(res.aiMessage().content()).contains("Upper/Lower");

        ArgumentCaptor<String> sysCaptor = ArgumentCaptor.forClass(String.class);
        verify(geminiClient).generateReply(sysCaptor.capture(), anyList(), anyString());
        assertThat(sysCaptor.getValue()).contains("TUYỆT ĐỐI KHÔNG đưa ra chẩn đoán y tế");
        assertThat(sysCaptor.getValue()).contains("Standard Fit");
    }

    @Test
    void chatLimitsHistoryToSixMessagesAndSkipsScheduleQueriesForNonSchedulePrompts() {
        ScheduleRepository scheduleRepo = mock(ScheduleRepository.class);
        TrainerRepository trainerRepo = mock(TrainerRepository.class);
        MemberRepository memberRepo = mock(MemberRepository.class);
        MembershipRepository membershipRepo = mock(MembershipRepository.class);

        AiKnowledgeRagService rag = new AiKnowledgeRagService(geminiClient);
        rag.ingestKnowledgeFiles();

        AiCoachService fullService = new AiCoachService(
                chatMessageRepository, userRepository, packageRepository, geminiClient,
                rag, memberRepo, membershipRepo, scheduleRepo, trainerRepo, null
        );

        List<ChatMessage> tenMessages = java.util.stream.IntStream.rangeClosed(1, 10)
                .mapToObj(i -> {
                    ChatMessage m = new ChatMessage();
                    m.setId((long) i);
                    m.setSender(i % 2 == 0 ? ChatSender.AI : ChatSender.USER);
                    m.setContent("msg-" + i);
                    return m;
                })
                .toList();

        when(userRepository.findById(3L)).thenReturn(Optional.of(memberUser));
        when(memberRepo.findByUserIdWithUser(3L)).thenReturn(Optional.empty());
        when(chatMessageRepository.findTop20ByUserIdOrderByCreatedAtDesc(3L)).thenReturn(tenMessages);
        when(packageRepository.searchPackages(isNull(), eq(PackageStatus.ACTIVE), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
        when(geminiClient.generateReply(anyString(), anyList(), anyString())).thenReturn("Nên ăn đủ đạm.");
        when(chatMessageRepository.save(any(ChatMessage.class))).thenAnswer(inv -> inv.getArgument(0));

        fullService.chat(new AiCoachChatRequest("Chế độ ăn giảm mỡ tăng cơ như thế nào?"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> historyCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<String> sysCaptor = ArgumentCaptor.forClass(String.class);
        verify(geminiClient).generateReply(sysCaptor.capture(), historyCaptor.capture(), anyString());

        assertThat(historyCaptor.getValue()).hasSize(6);
        verifyNoInteractions(scheduleRepo, trainerRepo);
        verify(geminiClient, never()).embedDocumentForCache(anyString());
        assertThat(sysCaptor.getValue()).containsIgnoringCase("protein");
    }
}
