package com.innovace.attendance_service.common;

public record ActorContext(long tenantId, long actorId, ActorRole role) {
}
