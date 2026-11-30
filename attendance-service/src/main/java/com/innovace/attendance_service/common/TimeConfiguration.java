package com.innovace.attendance_service.common;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfiguration {
    @Bean
    Clock utcClock() {
        return Clock.systemUTC();
    }
}
