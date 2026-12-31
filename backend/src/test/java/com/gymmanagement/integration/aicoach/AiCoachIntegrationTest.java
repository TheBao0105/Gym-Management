package com.gymmanagement.integration.aicoach;

import com.gymmanagement.dto.request.aicoach.AiCoachChatRequest;
import com.gymmanagement.entity.account.User;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.aicoach.KnowledgeEmbeddingRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtTokenProvider;
import com.gymmanagement.service.aicoach.GeminiClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AiCoachIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private GeminiClient geminiClient;

    @Autowired
    private KnowledgeEmbeddingRepository embeddingRepository;

    private String memberToken;

    @Test
    void sqlCacheReusesVectorsOnlyForSameModelAndDocument() {
        String key = "model-a\nNội quy phòng tập";
        float[] vector = {0.125f, -0.372f, 1.0f};
        embeddingRepository.save(key, vector);
        embeddingRepository.save(key, new float[]{0.1f});
        assertThat(embeddingRepository.find(key).orElseThrow()).containsExactly(vector);
        assertThat(embeddingRepository.find("model-b\nNội quy phòng tập")).isEmpty();
        assertThat(embeddingRepository.find(key + " mới")).isEmpty();
    }

    @BeforeEach
    void setUp() {
        User u = new User();
        u.setEmail("ai.mem.test@apex.gym");
        u.setPasswordHash(passwordEncoder.encode("Test@1234"));
        u.setFullName("AI Test Member");
        u.setPhone("0900001201");
        u.setRole(Role.MEMBER);
        u.setStatus(UserStatus.ACTIVE);
        memberToken = jwtTokenProvider.generateAccessToken(new CustomUserDetails(userRepository.save(u)));
    }

    @Test
    void chatAndHistoryPersistenceFlow() throws Exception {
        when(geminiClient.isValidApiKeyConfigured()).thenReturn(true);
        when(geminiClient.generateReply(anyString(), anyList(), eq("Tư vấn dinh dưỡng tăng cơ")))
                .thenReturn("Hãy ăn đủ 1.8g-2.2g protein/kg cân nặng.");

        mockMvc.perform(post("/ai-coach/chat")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AiCoachChatRequest("Tư vấn dinh dưỡng tăng cơ"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userMessage.sender").value("USER"))
                .andExpect(jsonPath("$.data.aiMessage.sender").value("AI"))
                .andExpect(jsonPath("$.data.userMessage.sources").isEmpty())
                .andExpect(jsonPath("$.data.aiMessage.sources").isNotEmpty());

        mockMvc.perform(get("/ai-coach/history")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[?(@.sender == 'AI')].sources[0]").isNotEmpty());

        mockMvc.perform(delete("/ai-coach/history")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/ai-coach/history")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void generalExerciseSourcePersistsButDoesNotAuthorizeFacilityClaims() throws Exception {
        String question = "Kỹ thuật deadlift đúng cách?";
        when(geminiClient.isValidApiKeyConfigured()).thenReturn(true);
        when(geminiClient.generateReply(contains("kiến thức thể hình phổ thông"), anyList(), eq(question)))
                .thenReturn("Bạn muốn tập với tạ đòn hay tạ đơn?");
        mockMvc.perform(post("/ai-coach/chat")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AiCoachChatRequest(question))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.aiMessage.content").value("Bạn muốn tập với tạ đòn hay tạ đơn?"))
                .andExpect(jsonPath("$.data.aiMessage.sources[0]").value("Kiến thức thể hình phổ thông (Gemini)"));

        mockMvc.perform(post("/ai-coach/chat")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AiCoachChatRequest("GymPro có hồ bơi không?"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.aiMessage.content").value(org.hamcrest.Matchers.containsString("lễ tân")))
                .andExpect(jsonPath("$.data.aiMessage.sources").isEmpty());
        mockMvc.perform(get("/ai-coach/history").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.content[2].sources[0]").value("Kiến thức thể hình phổ thông (Gemini)"));
    }

    @Test
    void followUpUsesPersistedGoalUntilHistoryIsCleared() throws Exception {
        var goal = new AiCoachChatRequest("Tôi muốn giảm cân");
        var followUp = new AiCoachChatRequest("4 buổi, tôi mới bắt đầu");
        mockMvc.perform(post("/ai-coach/chat")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(goal)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.aiMessage.content").value(org.hamcrest.Matchers.containsString("mấy buổi")));

        String message = objectMapper.writeValueAsString(followUp);
        mockMvc.perform(post("/ai-coach/chat")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON).content(message))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userMessage.content").value(followUp.message()))
                .andExpect(jsonPath("$.data.aiMessage.content").value(org.hamcrest.Matchers.containsString("Full Body")))
                .andExpect(jsonPath("$.data.aiMessage.sources[0]").value(org.hamcrest.Matchers.startsWith("Gợi ý phân chia")));

        mockMvc.perform(delete("/ai-coach/history").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/ai-coach/chat")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON).content(message))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.aiMessage.content").value(org.hamcrest.Matchers.containsString("mục tiêu nào")))
                .andExpect(jsonPath("$.data.aiMessage.sources").isEmpty());
    }

    @Test
    void fastRefundAnswerSavesItsSourceWithTheQuestionEvenWhenGeminiIsOffline() throws Exception {
        String question = "Hủy gói thì hoàn tiền thế nào?";
        mockMvc.perform(post("/ai-coach/chat")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AiCoachChatRequest(question))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userMessage.content").value(question))
                .andExpect(jsonPath("$.data.aiMessage.content").value(org.hamcrest.Matchers.containsString("không hoàn tiền")))
                .andExpect(jsonPath("$.data.aiMessage.sources[0]").value("Hoàn tiền và đối soát giao dịch"));
        mockMvc.perform(get("/ai-coach/history")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].sources[0]").value("Hoàn tiền và đối soát giao dịch"))
                .andExpect(jsonPath("$.data.content[1].content").value(question));
    }

    @Test
    void unauthenticatedRejected401() throws Exception {
        mockMvc.perform(get("/ai-coach/history"))
                .andExpect(status().isUnauthorized());
    }
}
