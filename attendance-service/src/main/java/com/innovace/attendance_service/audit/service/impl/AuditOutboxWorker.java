package com.innovace.attendance_service.audit.service.impl;

import com.innovace.attendance_service.audit.service.AuditOutboxDeliveryException;
import com.innovace.attendance_service.audit.service.AuditOutboxDeliveryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AuditOutboxWorker {
    private static final Logger log = LoggerFactory.getLogger(AuditOutboxWorker.class);
    private final AuditOutboxDeliveryService deliveryService;

    public AuditOutboxWorker(AuditOutboxDeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @Scheduled(fixedDelayString = "${attendance.audit-outbox.poll-interval-ms:1000}",
            initialDelayString = "${attendance.audit-outbox.initial-delay-ms:0}")
    public void drain() {
        for (int delivered = 0; delivered < 100; delivered++) {
            try {
                if (!deliveryService.deliverNext()) return;
            } catch (AuditOutboxDeliveryException failure) {
                try {
                    deliveryService.recordFailure(failure.getOutboxId(), failure.getMessage());
                } catch (RuntimeException retryFailure) {
                    log.error("Could not persist retry state for audit outbox event {}", failure.getOutboxId(), retryFailure);
                }
            } catch (RuntimeException failure) {
                log.error("Audit outbox worker failed before identifying an event", failure);
                return;
            }
        }
    }
}
