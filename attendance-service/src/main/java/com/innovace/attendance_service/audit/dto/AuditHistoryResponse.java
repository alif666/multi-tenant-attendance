package com.innovace.attendance_service.audit.dto;

import java.util.List;

public record AuditHistoryResponse(List<AuditEntryResponse> items, int page, int size,
                                   long totalElements, int totalPages) {}
