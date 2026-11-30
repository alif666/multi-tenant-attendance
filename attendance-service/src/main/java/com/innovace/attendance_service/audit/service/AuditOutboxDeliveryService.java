package com.innovace.attendance_service.audit.service;

public interface AuditOutboxDeliveryService {
    boolean deliverNext();
    void recordFailure(long id, String message);
    void replayFailed(long id);
}
