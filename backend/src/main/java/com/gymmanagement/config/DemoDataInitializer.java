package com.gymmanagement.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Profile("demo")
@Component
public class DemoDataInitializer implements CommandLineRunner {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final String employeePassword;
    private final String memberPassword;

    public DemoDataInitializer(JdbcTemplate jdbc, PasswordEncoder encoder,
                               @Value("${DEMO_EMPLOYEE_PASSWORD}") String employeePassword,
                               @Value("${DEMO_MEMBER_PASSWORD}") String memberPassword) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.employeePassword = employeePassword;
        this.memberPassword = memberPassword;
    }

    @Override
    @Transactional
    public void run(String... args) throws Exception {
        if (!"gym_management_demo".equals(jdbc.queryForObject("SELECT DB_NAME()", String.class))) {
            throw new IllegalStateException("Demo data requires gym_management_demo");
        }
        if (employeePassword.isBlank() || memberPassword.isBlank()) {
            throw new IllegalStateException("Missing local demo passwords");
        }
        String sql = new ClassPathResource("db/demo/seed.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.update(sql, encoder.encode(employeePassword), encoder.encode(memberPassword));
    }
}
