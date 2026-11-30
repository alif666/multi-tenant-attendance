"use client";

import { useState } from "react";
import { attendanceApi } from "@/lib/api/client";
import type { Employee, Identity } from "@/lib/api/types";
import { StatusPill } from "@/components/ui/status-pill";

type Props = { section: "overview" | "team" | "attendance" | "profile"; setSection: (section: "overview" | "team" | "attendance" | "profile") => void; identity: Identity; employee: Employee | null; loading: boolean; runAction: (action: () => Promise<unknown>, success: string) => Promise<void> };

export function EmployeeWorkspace({ section, setSection, identity, employee, loading, runAction }: Props) {
  const [saving, setSaving] = useState(false);
  const [punching, setPunching] = useState(false);

  const punch = async (kind: "clock-in" | "clock-out") => {
    if (!employee) return;
    setPunching(true);
    const send = (latitude: number, longitude: number, accuracy: number) => runAction(
      () => attendanceApi.punch(identity, kind, employee.officeId, latitude, longitude, accuracy),
      `${kind === "clock-in" ? "Clock In" : "Clock Out"} submitted. Your attendance is being processed.`,
    );
    if (!navigator.geolocation) { await runAction(async () => { throw new Error("Your browser does not support location, which is required to submit attendance."); }, ""); setPunching(false); return; }
    navigator.geolocation.getCurrentPosition(position => {
      void send(position.coords.latitude, position.coords.longitude, position.coords.accuracy).finally(() => setPunching(false));
    }, () => { void runAction(async () => { throw new Error("Location permission is needed to submit attendance. Please allow location access and try again."); }, "").finally(() => setPunching(false)); }, { enableHighAccuracy: true, timeout: 10000 });
  };

  if (section === "profile") return <>
    <div className="page-heading"><div><div className="eyebrow">YOUR ACCOUNT</div><h1>My profile</h1><p>Keep your personal details up to date.</p></div></div>
    {employee ? <div className="profile-layout"><section className="card profile-card"><div className="profile-hero"><span className="profile-avatar">{employee.firstName[0]}{employee.lastName[0]}</span><div><h2>{employee.firstName} {employee.lastName}</h2><p>{employee.employeeNumber} · Office {employee.officeId}</p></div><StatusPill tone={employee.active ? "green" : "neutral"}>{employee.active ? "Active" : "Inactive"}</StatusPill></div><form onSubmit={async event => { event.preventDefault(); setSaving(true); const data = new FormData(event.currentTarget); await runAction(() => attendanceApi.updateSelf(identity, { firstName: String(data.get("firstName")), lastName: String(data.get("lastName")), phone: String(data.get("phone")) }), "Profile saved successfully."); setSaving(false); }} className="profile-form"><div className="profile-section-label">PERSONAL INFORMATION</div><div className="form-grid"><label className="field-label">First name<input name="firstName" defaultValue={employee.firstName} maxLength={100} required/></label><label className="field-label">Last name<input name="lastName" defaultValue={employee.lastName} maxLength={100} required/></label><label className="field-label">Email address<input value={employee.email} disabled/><small>Email changes are managed by your administrator.</small></label><label className="field-label">Phone number<input name="phone" defaultValue={employee.phone || ""} maxLength={40} placeholder="Add a phone number"/><small>Use a number where your team can reach you.</small></label></div><div className="profile-actions"><button className="button button-primary" disabled={saving}>{saving ? "Saving…" : "Save changes"}</button></div></form></section><aside className="card profile-aside"><span className="profile-aside-icon">♙</span><h3>Employee details</h3><div className="detail-item"><small>Employee ID</small><strong>{employee.employeeNumber}</strong></div><div className="detail-item"><small>Office</small><strong>Office {employee.officeId}</strong></div><div className="detail-item"><small>Member since</small><strong>{new Date(employee.createdAt).toLocaleDateString(undefined, { month: "long", year: "numeric" })}</strong></div></aside></div> : <div className="card empty-state"><span className="empty-icon">{loading ? "◌" : "!"}</span><strong>{loading ? "Loading your profile…" : "Profile unavailable"}</strong><p>Check the employee identity in the top bar and try again.</p></div>}
  </>;

  return <>
    <div className="welcome-row"><div><div className="eyebrow">MONDAY, MAY 26, 2025 <span className="live-dot"/> YOUR WORKSPACE</div><h1>Good morning, {employee?.firstName || "there"} <span className="wave">✳</span></h1><p>Ready to make today count?</p></div><button className="button button-outline" onClick={() => setSection("profile")}>Edit profile <span>↗</span></button></div>
    <section className="employee-hero card"><div className="employee-hero-copy"><span className="employee-kicker">TODAY · OFFICE {employee?.officeId ?? "—"}</span><h2>Make today<br/>a great one.</h2><p>Your attendance helps your team stay in sync. Remember to clock out when you wrap up.</p><div className="punch-actions"><button className="button button-primary punch-button" disabled={!employee || punching || !employee.active} onClick={() => void punch("clock-in")}>{punching ? "Submitting…" : "↗  Clock in"}</button><button className="button button-outline punch-button" disabled={!employee || punching || !employee.active} onClick={() => void punch("clock-out")}>◷  Clock out</button></div><small className="location-note">⌖ Location is attached to your attendance entry.</small></div><div className="clock-illustration"><div className="sun-disc"/><div className="clock-face"><span className="clock-hand hour-hand"/><span className="clock-hand minute-hand"/><span className="clock-center"/></div><span className="illustration-spark spark-one">✳</span><span className="illustration-spark spark-two">✦</span><span className="illustration-cloud">〰</span></div></section>
    <section className="employee-info-grid"><div className="card employee-info"><div className="info-icon mint">◷</div><div><small>YOUR STATUS</small><strong>Ready to clock in</strong><p>We’ll record your office-local work date.</p></div><span className="info-arrow">→</span></div><div className="card employee-info"><div className="info-icon violet">♙</div><div><small>PROFILE</small><strong>{employee ? `${employee.firstName} ${employee.lastName}` : loading ? "Loading…" : "Unavailable"}</strong><p>{employee?.employeeNumber ?? "Update your profile details"}</p></div><button className="info-arrow" onClick={() => setSection("profile")}>→</button></div></section>
  </>;
}
