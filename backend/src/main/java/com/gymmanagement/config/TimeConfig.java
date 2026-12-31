package com.gymmanagement.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class TimeConfig {

    private static final String DEFAULT_ZONE_NAME = "Asia/Ho_Chi_Minh";
    public static final ZoneId DEFAULT_APP_ZONE = ZoneId.of(DEFAULT_ZONE_NAME);

    @Bean
    public ZoneId appZoneId(@Value("${app.timezone:" + DEFAULT_ZONE_NAME + "}") String timezone) {
        return ZoneId.of(timezone.trim());
    }

    @Bean
    public Clock appClock(ZoneId appZoneId) {
        return Clock.system(appZoneId);
    }
}
