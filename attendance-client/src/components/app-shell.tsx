"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { attendanceApi } from "@/lib/api/client";
import type { Attendance, Employee, Identity } from "@/lib/api/types";
import { AdminWorkspace } from "@/features/admin/admin-workspace";
import { EmployeeWorkspace } from "@/features/employee/employee-workspace";
import { AuditExplorer } from "@/features/admin/audit-explorer";

type Section = "overview" | "team" | "attendance" | "audit" | "scheduler" | "profile";

export function AppShell() {
  const [identity, setIdentity] = useState<Identity>({ tenantId: 1, actorId: 1, role: "ADMIN" });
  const [section, setSection] = useState<Section>("overview");
  const [employees, setEmployees] = useState<Employee[]>([]);
  const [pending, setPending] = useState<Attendance[]>([]);
  const [self, setSelf] = useState<Employee | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [auditRecordId, setAuditRecordId] = useState("");

  const load = useCallback(async (who = identity) => {
    setLoading(true); setError("");
    try {
      if (who.role === "ADMIN") {
        const [team, awaiting] = await Promise.all([attendanceApi.employees(who), attendanceApi.pending(who)]);
        setEmployees(team); setPending(awaiting); setSelf(null);
      } else {
        setSelf(await attendanceApi.getSelf(who)); setEmployees([]); setPending([]);
      }
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Could not load attendance data.");
    } finally { setLoading(false); }
  }, [identity]);

  useEffect(() => {
    const timer = window.setTimeout(() => { void load(); }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  const setActorRole = (role: Identity["role"]) => {
    const next = { ...identity, role, actorId: role === "ADMIN" ? 1 : 6 };
    setIdentity(next); setSection(role === "ADMIN" ? "overview" : "profile");
  };
  const refresh = () => load();
  const showEmployeeAudit = (recordId: number) => { setAuditRecordId(String(recordId)); setSection("audit"); };
  const runAction = async (action: () => Promise<unknown>, success: string) => {
    setError(""); setNotice("");
    try { await action(); setNotice(success); await load(); }
    catch (cause) { setError(cause instanceof Error ? cause.message : "That action could not be completed."); }
  };

  const nav = useMemo(() => identity.role === "ADMIN" ? [
    ["overview", "Overview", "⌂"], ["team", "People", "♙"], ["attendance", "Approvals", "◷"], ["audit", "Audit log", "◴"],
    ["scheduler", "Late detection", "◷"],
  ] as const : [["profile", "My profile", "♙"], ["overview", "Clock in / out", "◷"]] as const, [identity.role]);
  const activeEmployees = employees.filter(person => person.active).length;

  return <div className="app-frame">
    <aside className="sidebar">
      <a className="brand" href="#home"><span className="brand-mark">a<span>.</span></span><span>attend<span className="brand-light">ly</span></span></a>
      <div className="workspace-label">WORKSPACE</div>
      <div className="tenant-card"><span className="tenant-icon">N</span><span className="tenant-copy"><strong>Northstar Studio</strong><small>Workspace · {identity.tenantId}</small></span><span className="chevron">⌄</span></div>
      <div className="nav-label">MENU</div>
      <nav className="side-nav">{nav.map(([key, label, icon]) => <button className={`nav-item ${section === key ? "is-active" : ""}`} key={key} onClick={() => setSection(key)}><span className="nav-icon">{icon}</span>{label}{key === "attendance" && pending.length > 0 && <span className="nav-count">{pending.length}</span>}</button>)}</nav>
      <div className="sidebar-bottom"><div className="help-card"><span className="help-icon">✳</span><strong>Need a hand?</strong><p>Learn how to manage your attendance workspace.</p><button onClick={() => setNotice("Contact your workspace owner for help.")}>Visit help center <span>↗</span></button></div>
        <button className="nav-item settings-button" onClick={() => setNotice("Workspace settings are managed by your administrator.")}><span className="nav-icon">⚙</span>Settings</button>
        <div className="user-card"><span className="avatar">{identity.role === "ADMIN" ? "JD" : "AM"}</span><span className="user-copy"><strong>{identity.role === "ADMIN" ? "Jordan Davis" : self ? `${self.firstName} ${self.lastName}` : "Alex Morgan"}</strong><small>{identity.role === "ADMIN" ? "Workspace admin" : "Team member"}</small></span><button className="more-button" aria-label="Account options">···</button></div>
      </div>
    </aside>

    <main className="main-panel">
      <header className="topbar"><div className="breadcrumbs"><span>Workspace</span><span className="crumb-slash">/</span><strong>{section === "overview" ? "Overview" : section === "team" ? "People" : section === "attendance" ? "Approvals" : section === "audit" ? "Audit log" : section === "scheduler" ? "Late detection" : "My profile"}</strong></div><div className="topbar-actions"><label className="identity-control"><span>View as</span><select value={identity.role} onChange={event => setActorRole(event.target.value as Identity["role"])}><option value="ADMIN">Admin</option><option value="EMPLOYEE">Employee</option></select></label><button className="icon-button" aria-label="Notifications" onClick={() => setNotice("You’re all caught up.")}>♧<i /></button><span className="avatar avatar-small">{identity.role === "ADMIN" ? "JD" : "AM"}</span></div></header>
      <div className="content-area">
        {error && <div className="alert alert-error" role="alert"><span>!</span>{error}<button onClick={() => setError("")}>×</button></div>}
        {notice && <div className="alert alert-success" role="status"><span>✓</span>{notice}<button onClick={() => setNotice("")}>×</button></div>}
        {identity.role === "ADMIN" ? section === "audit" ? <AuditExplorer key={auditRecordId} identity={identity} initialRecordId={auditRecordId} onRefresh={refresh} /> : <AdminWorkspace section={section} setSection={setSection} identity={identity} employees={employees} pending={pending} activeEmployees={activeEmployees} loading={loading} refresh={refresh} runAction={runAction} onViewAudit={showEmployeeAudit} /> : <EmployeeWorkspace section={section === "audit" || section === "scheduler" ? "overview" : section} setSection={setSection} identity={identity} employee={self} loading={loading} runAction={runAction} />}
        <footer className="page-footer"><span>© 2025 Attendly, Inc.</span><span><a href="#privacy">Privacy</a><a href="#terms">Terms</a><a href="https://nextjs.org/docs" target="_blank" rel="noreferrer">Help center ↗</a></span></footer>
      </div>
    </main>
  </div>;
}
