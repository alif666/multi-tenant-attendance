package com.innovace.attendance_service.attendance.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.annotation.EnableKafka;

@Configuration
@EnableKafka
public class KafkaConfiguration {
    public static final String PUNCH_TOPIC = "attendance.punches";

    @Bean
    NewTopic attendancePunchTopic() {
        return TopicBuilder.name(PUNCH_TOPIC).partitions(1).replicas(1).build();
    }
}
