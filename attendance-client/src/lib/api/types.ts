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
