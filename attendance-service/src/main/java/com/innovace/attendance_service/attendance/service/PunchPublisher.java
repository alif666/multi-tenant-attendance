package com.innovace.attendance_service.attendance.service;

import tools.jackson.databind.ObjectMapper;
import com.innovace.attendance_service.attendance.config.KafkaConfiguration;
import com.innovace.attendance_service.attendance.event.PunchEvent;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import com.innovace.attendance_service.common.ApiException;

@Component
public class PunchPublisher {
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public PunchPublisher(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    public void publish(PunchEvent event) {
        try {
            String payload = objectMapper.writeValueAsString(event);
            kafkaTemplate.send(KafkaConfiguration.PUNCH_TOPIC, event.employeeId() + ":" + event.workDate(), payload)
                    .get(5, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Attendance event publishing was interrupted");
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Attendance event could not be queued");
        }
    }
}
