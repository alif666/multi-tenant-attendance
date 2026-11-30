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
