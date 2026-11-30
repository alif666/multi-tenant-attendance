package com.innovace.attendance_service.audit.service;

public class AuditOutboxDeliveryException extends RuntimeException {
    private final long outboxId;
    public AuditOutboxDeliveryException(long outboxId, Throwable cause) {
        super(cause.getMessage(), cause);
        this.outboxId = outboxId;
    }
    public long getOutboxId() { return outboxId; }
}
