package com.gymmanagement.integration.account;

import com.gymmanagement.entity.account.User;
import com.gymmanagement.entity.staff.Trainer;
import com.gymmanagement.enums.account.Role;
import com.gymmanagement.enums.account.UserStatus;
import com.gymmanagement.repository.account.UserRepository;
import com.gymmanagement.repository.staff.TrainerRepository;
import com.gymmanagement.repository.training.BookingRepository;
import com.gymmanagement.security.CustomUserDetails;
import com.gymmanagement.security.jwt.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import jakarta.servlet.AsyncEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SecurityMatrixIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private TrainerRepository trainers;
    @MockitoSpyBean
    private BookingRepository bookings;

    @Autowired
    private EntityManager entityManager;

    private String adminToken;
    private String employeeToken;
    private String memberToken;

    @BeforeEach
    void setUp() {
        adminToken = tokenFor("sec.admin@apex.gym", "0900001401", Role.ADMIN);
        employeeToken = tokenFor("sec.emp@apex.gym", "0900001402", Role.EMPLOYEE);
        memberToken = tokenFor("sec.mem@apex.gym", "0900001403", Role.MEMBER);
    }

    @Test
    void unauthenticatedRequestsAreRejectedAcrossProtectedModules() throws Exception {
        for (String path : new String[]{
                "/auth/me", "/users", "/employees", "/members", "/packages",
                "/memberships", "/rooms", "/trainers", "/schedules",
                "/bookings", "/payments/history", "/checkin/history",
                "/ai-coach/history", "/statistics/dashboard"
        }) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void roleBoundariesEnforcedAcrossAdminEmployeeMember() throws Exception {
        // Admin-only endpoints reject EMPLOYEE and MEMBER
        for (String adminOnlyPath : new String[]{"/users", "/employees", "/statistics/revenue"}) {
            mockMvc.perform(get(adminOnlyPath).header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk());
            mockMvc.perform(get(adminOnlyPath).header("Authorization", "Bearer " + employeeToken))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get(adminOnlyPath).header("Authorization", "Bearer " + memberToken))
                    .andExpect(status().isForbidden());
        }

        // Staff+Admin endpoints reject MEMBER
        for (String staffPath : new String[]{
                "/members", "/memberships", "/bookings", "/statistics/members", "/statistics/checkins"
        }) {
            mockMvc.perform(get(staffPath).header("Authorization", "Bearer " + employeeToken))
                    .andExpect(status().isOk());
            mockMvc.perform(get(staffPath).header("Authorization", "Bearer " + memberToken))
                    .andExpect(status().isForbidden());
        }

        for (String path : new String[]{"/sepay/webhook", "/payments/webhook/sepay"}) {
            mockMvc.perform(post(path)
                            .header("Authorization", "Apikey it_test_sepay_hmac_secret_key")
                            .header("X-Api-Key", "it_test_sepay_hmac_secret_key")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"id\":1,\"transferType\":\"in\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false));
        }
        mockMvc.perform(get("/payments/sepay")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/payments/sepay").header("Authorization", "Bearer " + memberToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("TEST"))
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.reconciliationEnabled").value(false))
                .andExpect(jsonPath("$.data.testWebhookSecret").doesNotExist())
                .andExpect(jsonPath("$.data.apiToken").doesNotExist());
    }

    @Test
    void trainerCalendarRetriesADeadlockedReadForTheSameTrainer() throws Exception {
        String token = tokenFor("sec.trainer@apex.gym", "0900001404", Role.TRAINER);
        Trainer trainer = new Trainer();
        trainer.setCode("PT-SEC");
        trainer.setFullName("Sec Trainer");
        trainer.setUserId(jwtTokenProvider.getUserIdFromToken(token));
        Long id = trainers.save(trainer).getId();
        var from = LocalDateTime.of(2026, 12, 1, 0, 0);
        doThrow(new CannotAcquireLockException("Roster deadlock")).doReturn(List.of())
                .when(bookings).findTeachingRoster(id, from, from.plusMonths(1));

        mockMvc.perform(get("/pt/my").param("month", "2026-12").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.trainerId").value(id));
        verify(bookings, times(2)).findTeachingRoster(id, from, from.plusMonths(1));
    }

    @Test
    void completingAnAuthenticatedStreamDoesNotRequireANewTokenOrAuthenticateOtherRequests() throws Exception {
        MvcResult stream = mockMvc.perform(get("/activity/events").header("Authorization", "Bearer " + memberToken))
                .andExpect(request().asyncStarted()).andReturn();
        MockAsyncContext context = (MockAsyncContext) stream.getRequest().getAsyncContext();
        for (var listener : context.getListeners()) {
            listener.onTimeout(new AsyncEvent(context));
        }
        // The original token can become unusable while the stream is open.
        stream.getRequest().removeHeader("Authorization");
        mockMvc.perform(asyncDispatch(stream)).andExpect(status().isOk());
        mockMvc.perform(get("/activity/events")).andExpect(status().isUnauthorized());
    }

    @Test
    void bookingAndPaymentAccessIsScopedByRole() throws Exception {
        String trainer = tokenFor("sec.trainer@apex.gym", "0900001404", Role.TRAINER);
        for (String token : new String[]{adminToken, employeeToken, trainer}) {
            for (String path : new String[]{"/members/me", "/memberships/my", "/bookings/my", "/checkin/my-qr"}) {
                mockMvc.perform(get(path).header("Authorization", "Bearer " + token))
                        .andExpect(status().isForbidden());
            }
        }
        for (String path : new String[]{"/members", "/memberships", "/bookings", "/schedules", "/packages", "/payments/history"}) {
            mockMvc.perform(get(path).header("Authorization", "Bearer " + trainer))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(post("/bookings").header("Authorization", "Bearer " + trainer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scheduleId\":1,\"membershipId\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanSetAnExplicitPasswordForEachNonAdminRole() throws Exception {
        String trainer = tokenFor("sec.trainer@apex.gym", "0900001404", Role.TRAINER);
        for (String token : List.of(employeeToken, memberToken, trainer)) {
            Long id = jwtTokenProvider.getUserIdFromToken(token);
            User user = userRepository.findById(id).orElseThrow();
            String email = user.getEmail();
            String chosen = "Chosen-" + user.getRole();
            mockMvc.perform(put("/auth/users/{id}/password", id).header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"" + chosen + "\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data").doesNotExist());
            entityManager.flush();
            entityManager.clear();
            mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"password\":\"" + chosen + "\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.user.role").value(user.getRole().name()));
            mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"password\":\"Test@1234\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void changingOwnPasswordInvalidatesOutstandingResetCodesAndRefreshTokens() throws Exception {
        long id = jwtTokenProvider.getUserIdFromToken(employeeToken);
        verifyLogin("sec.emp@apex.gym", Role.EMPLOYEE);
        mockMvc.perform(post("/auth/reset-code/{id}", id).header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());
        entityManager.flush();
        assertThat(activeCredentials(id)).isEqualTo(2);
        mockMvc.perform(put("/auth/change-password").header("Authorization", "Bearer " + employeeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Test@1234\",\"newPassword\":\"Chosen-employee\"}"))
                .andExpect(status().isOk());
        entityManager.flush();
        entityManager.clear();
        assertThat(activeCredentials(id)).isZero();
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"sec.emp@apex.gym\",\"password\":\"Chosen-employee\"}"))
                .andExpect(status().isOk());
    }

    private int activeCredentials(long id) {
        return ((Number) entityManager.createNativeQuery("""
                SELECT (SELECT count(*) FROM password_resets WHERE user_id = :id) +
                       (SELECT count(*) FROM refresh_tokens WHERE user_id = :id AND revoked_at IS NULL)
                """).setParameter("id", id).getSingleResult()).intValue();
    }

    @Test
    void directPasswordAssignmentRejectsNonAdminsAdminsLockedTargetsAndInvalidInput() throws Exception {
        String trainer = tokenFor("sec.trainer@apex.gym", "0900001404", Role.TRAINER);
        String otherAdmin = tokenFor("sec.other@apex.gym", "0900001405", Role.ADMIN);
        long member = jwtTokenProvider.getUserIdFromToken(memberToken);
        String path = "/auth/users/{id}/password";
        String valid = "{\"newPassword\":\"Chosen-password\"}";
        for (String token : List.of(employeeToken, memberToken, trainer)) {
            mockMvc.perform(put(path, member).header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content(valid))
                    .andExpect(status().isForbidden());
        }
        for (String token : List.of(adminToken, otherAdmin)) {
            mockMvc.perform(put(path, jwtTokenProvider.getUserIdFromToken(token))
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON).content(valid))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(put(path, member).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"short\"}"))
                .andExpect(status().isBadRequest());
        verifyLogin("sec.mem@apex.gym", Role.MEMBER);
        userRepository.findById(member).orElseThrow().setStatus(UserStatus.LOCKED);
        mockMvc.perform(put(path, member).header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(valid))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fourRolesSignInButOnlyAdminCanReadTrainerPayAndRevenue() throws Exception {
        String trainer = tokenFor("sec.trainer@apex.gym", "0900001404", Role.TRAINER);
        for (String token : new String[]{employeeToken, memberToken, trainer}) {
            for (String path : new String[]{"/statistics/revenue", "/statistics/operations", "/pt/trainers/1?month=2026-12"}) {
                mockMvc.perform(get(path).header("Authorization", "Bearer " + token))
                        .andExpect(status().isForbidden());
            }
        }
        for (String token : new String[]{adminToken, employeeToken, memberToken}) {
            mockMvc.perform(get("/pt/my").param("month", "2026-12").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        verifyLogin("sec.admin@apex.gym", Role.ADMIN);
        verifyLogin("sec.emp@apex.gym", Role.EMPLOYEE);
        verifyLogin("sec.mem@apex.gym", Role.MEMBER);
        verifyLogin("sec.trainer@apex.gym", Role.TRAINER);
    }

    private void verifyLogin(String email, Role role) throws Exception {
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Test@1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.role").value(role.name()));
    }

    @Test
    void swaggerOpenApiDocsContainAllModules() throws Exception {
        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();

        String json = result.getResponse().getContentAsString();
        assertThat(json).contains("/auth/login");
        assertThat(json).contains("/users");
        assertThat(json).contains("/employees");
        assertThat(json).contains("/members");
        assertThat(json).contains("/packages");
        assertThat(json).contains("/memberships");
        assertThat(json).contains("/rooms");
        assertThat(json).contains("/trainers");
        assertThat(json).contains("/schedules");
        assertThat(json).contains("/bookings");
        assertThat(json).contains("/payments/create-qr");
        assertThat(json).contains("/payments/webhook/sepay", "/sepay/webhook");
        assertThat(json).contains("/checkin/scan");
        assertThat(json).contains("/ai-coach/chat");
        assertThat(json).contains("/statistics/dashboard");
    }

    private String tokenFor(String email, String phone, Role role) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode("Test@1234"));
        u.setFullName("Sec " + role.name());
        u.setPhone(phone);
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        return jwtTokenProvider.generateAccessToken(new CustomUserDetails(userRepository.save(u)));
    }
}
