package com.gymmanagement.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GymManagementApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void integrationTestsUseAnIsolatedDatabase(@Autowired JdbcTemplate jdbc, @Autowired Environment environment) {
        assertThat(jdbc.queryForObject("SELECT DB_NAME()", String.class)).isEqualTo("gym_management_test");
        assertThat(environment.getProperty("gym.sepay.mode")).isEqualTo("TEST");
        assertThat(environment.getProperty("GYM_SEPAY_RECONCILIATION_ENABLED", Boolean.class)).isFalse();
        assertThat(environment.getProperty("gym.sepay.ngrok-domain")).isEmpty();
    }

    @Test
    void contextLoadsAndHealthEndpointWorks() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("UP"));
    }

    @Test
    void protectedEndpointReturns401WithoutToken() throws Exception {
        mockMvc.perform(get("/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }
}
