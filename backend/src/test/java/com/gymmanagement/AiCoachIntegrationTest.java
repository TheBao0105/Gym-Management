package com.gymmanagement;

import com.gymmanagement.dto.request.AiCoachChatRequest;
import com.gymmanagement.entity.User;
import com.gymmanagement.enums.Role;
import com.gymmanagement.enums.UserStatus;
import com.gymmanagement.repository.UserRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.JwtTokenProvider;
import com.gymmanagement.service.GeminiClient;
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

    private String memberToken;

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
        when(geminiClient.generateReply(anyString(), anyList(), eq("Tư vấn dinh dưỡng tăng cơ")))
                .thenReturn("Hãy ăn đủ 1.8g-2.2g protein/kg cân nặng.");

        mockMvc.perform(post("/ai-coach/chat")
                        .header("Authorization", "Bearer " + memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AiCoachChatRequest("Tư vấn dinh dưỡng tăng cơ"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userMessage.sender").value("USER"))
                .andExpect(jsonPath("$.data.aiMessage.sender").value("AI"));

        mockMvc.perform(get("/ai-coach/history")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));

        mockMvc.perform(delete("/ai-coach/history")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/ai-coach/history")
                        .header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void unauthenticatedRejected401() throws Exception {
        mockMvc.perform(get("/ai-coach/history"))
                .andExpect(status().isUnauthorized());
    }
}
