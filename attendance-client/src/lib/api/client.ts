import type { Attendance, AuditFilters, AuditPage, Employee, Identity, PunchResponse, SchedulerMetadata, SchedulerRun } from "./types";

async function request<T>(identity: Identity, path: string, init: RequestInit = {}): Promise<T> {
  const response = await fetch(path, {
    ...init,
    headers: {
      "Content-Type": "application/json",
      "X-Tenant-Id": String(identity.tenantId),
      "X-Actor-Id": String(identity.actorId),
      "X-Actor-Role": identity.role,
      ...init.headers,
    },
    cache: "no-store",
  });

  if (!response.ok) {
    const body = await response.json().catch(() => null);
    const message = body?.message || body?.detail || body?.error || `Request failed (${response.status})`;
    throw new Error(message);
  }
  if (response.status === 204) return undefined as T;
  return response.json() as Promise<T>;
}

export const attendanceApi = {
  getSelf: (identity: Identity) => request<Employee>(identity, "/api/v1/employees/me"),
  updateSelf: (identity: Identity, input: Pick<Employee, "firstName" | "lastName" | "phone">) =>
    request<Employee>(identity, "/api/v1/employees/me", { method: "PATCH", body: JSON.stringify(input) }),
  employees: (identity: Identity) => request<Employee[]>(identity, "/api/v1/employees"),
  createEmployee: (identity: Identity, input: Omit<Employee, "id" | "tenantId" | "createdAt" | "updatedAt">) =>
    request<Employee>(identity, "/api/v1/employees", { method: "POST", body: JSON.stringify(input) }),
  updateEmployee: (identity: Identity, employeeId: number, input: Omit<Employee, "id" | "tenantId" | "createdAt" | "updatedAt">) =>
    request<Employee>(identity, `/api/v1/employees/${employeeId}`, { method: "PUT", body: JSON.stringify(input) }),
  deactivateEmployee: (identity: Identity, employeeId: number) =>
    request<void>(identity, `/api/v1/employees/${employeeId}`, { method: "DELETE" }),
  pending: (identity: Identity) => request<Attendance[]>(identity, "/api/v1/attendance/pending"),
  decide: (identity: Identity, id: number, decision: "APPROVED" | "REJECTED") =>
    request<Attendance>(identity, `/api/v1/attendance/${id}/decision`, { method: "PATCH", body: JSON.stringify({ decision }) }),
  bulkApprove: (identity: Identity, attendanceIds: number[]) =>
    request<{ updated: number }>(identity, "/api/v1/attendance/bulk-approve", { method: "POST", body: JSON.stringify({ attendanceIds }) }),
  audit: (identity: Identity, filters: AuditFilters) => {
    const params = new URLSearchParams();
    Object.entries(filters).forEach(([key, value]) => { if (value !== undefined && value !== "") params.set(key, String(value)); });
    return request<AuditPage>(identity, `/api/v1/audit?${params.toString()}`);
  },
  punch: (identity: Identity, punch: "clock-in" | "clock-out", officeId: number, latitude: number, longitude: number, accuracyMeters: number) =>
    request<PunchResponse>(identity, `/api/v1/attendance/${punch}`, {
      method: "POST", body: JSON.stringify({ officeId, latitude, longitude, accuracyMeters }),
    }),
  schedulerMetadata: (identity: Identity) => request<SchedulerMetadata>(identity, "/api/v1/scheduler/late-detection/job"),
  schedulerRuns: (identity: Identity) => request<SchedulerRun[]>(identity, "/api/v1/scheduler/late-detection/runs"),
  schedulerRun: (identity: Identity, runId: number) => request<SchedulerRun>(identity, `/api/v1/scheduler/late-detection/runs/${runId}`),
  triggerSchedulerRun: (identity: Identity) => request<SchedulerRun>(identity, "/api/v1/scheduler/late-detection/runs", { method: "POST" }),
  retrySchedulerRun: (identity: Identity, runId: number) => request<SchedulerRun>(identity, `/api/v1/scheduler/late-detection/runs/${runId}/retry`, { method: "POST" }),
};
