export type ActorRole = "EMPLOYEE" | "ADMIN";

export type Identity = {
  tenantId: number;
  actorId: number;
  role: ActorRole;
};

export type Employee = {
  id: number;
  tenantId: number;
  officeId: number;
  employeeNumber: string;
  firstName: string;
  lastName: string;
  email: string;
  phone: string | null;
  active: boolean;
  createdAt: string;
  updatedAt: string;
};

export type Attendance = {
  id: number;
  tenantId: number;
  officeId: number;
  employeeId: number;
  workDate: string;
  status: string;
  clockInAt: string | null;
  clockOutAt: string | null;
  clockInLatitude: number | null;
  clockInLongitude: number | null;
  clockInAccuracyMeters: number | null;
  clockOutLatitude: number | null;
  clockOutLongitude: number | null;
  clockOutAccuracyMeters: number | null;
  decidedByEmployeeId: number | null;
  decidedAt: string | null;
};

export type PunchResponse = {
  eventId: string;
  punch: string;
  officeWorkDate: string;
  status: string;
};

export type AuditEntry = {
  id: number;
  entityType: string;
  recordId: string;
  action: string;
  changedFields: string;
  actorType: string;
  actorId: string;
  actorRole: string;
  occurredAtUtc: string;
  channel: string;
  correlationId: string;
};

export type AuditPage = { items: AuditEntry[]; page: number; size: number; totalElements: number; totalPages: number };
export type AuditFilters = { entityType?: string; recordId?: string; actorId?: string; fromUtc?: string; toUtc?: string; page?: number; size?: number };

export type SchedulerWorkItem = {
  id: number;
  office_id: number;
  work_date: string;
  status: "PENDING" | "CLAIMED" | "COMPLETED" | "FAILED";
  attempt_count: number;
  lease_owner: string | null;
  lease_until_utc: string | null;
  last_error: string | null;
  started_at_utc: string | null;
  completed_at_utc: string | null;
};

export type SchedulerRun = {
  id: number;
  run_key: string;
  trigger_type: "SCHEDULED" | "MANUAL";
  triggered_by: string;
  correlation_id?: string;
  scheduled_at_utc: string;
  started_at_utc: string | null;
  completed_at_utc: string | null;
  status: "PENDING" | "RUNNING" | "COMPLETED" | "FAILED" | "PARTIAL_FAILED";
  total_items: number;
  completed_items: number;
  failed_items: number;
  instances?: string | string[];
  items?: SchedulerWorkItem[];
};

export type SchedulerMetadata = {
  schedule: string;
  timezone: string;
  enabled: boolean;
  nextRunAtUtc: string;
  maxAttempts: number;
  retryDelaySeconds: number[];
  leaseSeconds: number;
  lastRuns: SchedulerRun[];
};
