"use client";

import { useCallback, useEffect, useState } from "react";
import { attendanceApi } from "@/lib/api/client";
import type { AuditEntry, AuditFilters, AuditPage, Identity } from "@/lib/api/types";

export function AuditExplorer({ identity, initialRecordId, onRefresh }: { identity: Identity; initialRecordId: string; onRefresh: () => void }) {
  const [draft, setDraft] = useState({ entityType: initialRecordId ? "EMPLOYEE" : "", recordId: initialRecordId, actorId: "", fromUtc: "", toUtc: "" });
  const [filters, setFilters] = useState<AuditFilters>({ entityType: initialRecordId ? "EMPLOYEE" : undefined, recordId: initialRecordId || undefined, page: 0, size: 20 });
  const [result, setResult] = useState<AuditPage | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const load = useCallback(async (query: AuditFilters) => {
    setLoading(true); setError("");
    try { setResult(await attendanceApi.audit(identity, query)); }
    catch (cause) { setError(cause instanceof Error ? cause.message : "Could not load audit history."); }
    finally { setLoading(false); }
  }, [identity]);

  useEffect(() => { const timer = window.setTimeout(() => { void load(filters); }, 0); return () => window.clearTimeout(timer); }, [filters, load]);

  const apply = (event: React.FormEvent) => {
    event.preventDefault();
    setFilters({ entityType: draft.entityType || undefined, recordId: draft.recordId || undefined,
      actorId: draft.actorId || undefined, fromUtc: toUtcParam(draft.fromUtc), toUtc: toUtcParam(draft.toUtc), page: 0, size: 20 });
  };
  const page = (next: number) => setFilters(current => ({ ...current, page: next }));
  const refresh = () => { void load(filters); onRefresh(); };

  return <>
    <div className="page-heading"><div><div className="eyebrow">COMPLIANCE</div><h1>Audit log</h1><p>Review changes made across your assigned offices.</p></div><button className="button button-outline" onClick={refresh} disabled={loading}>Refresh</button></div>
    <form className="card audit-filters" onSubmit={apply}>
      <label>Entity<select value={draft.entityType} onChange={e => setDraft({ ...draft, entityType: e.target.value })}><option value="">All entities</option><option value="EMPLOYEE">Employee</option><option value="ATTENDANCE">Attendance</option></select></label>
      <label>Record ID<input value={draft.recordId} onChange={e => setDraft({ ...draft, recordId: e.target.value })} inputMode="numeric" placeholder="Any record"/></label>
      <label>Actor ID<input value={draft.actorId} onChange={e => setDraft({ ...draft, actorId: e.target.value })} placeholder="Any actor"/></label>
      <label>From (your local time)<input type="datetime-local" value={draft.fromUtc} onChange={e => setDraft({ ...draft, fromUtc: e.target.value })}/></label>
      <label>To (your local time)<input type="datetime-local" value={draft.toUtc} onChange={e => setDraft({ ...draft, toUtc: e.target.value })}/></label>
      <button className="button button-primary" type="submit">Apply filters</button>
    </form>
    {error && <div className="alert alert-error" role="alert">{error}<button onClick={() => void load(filters)}>Retry</button></div>}
    <div className="card table-card audit-table-card"><div className="card-toolbar"><strong>{result?.totalElements ?? 0} changes</strong><span className="muted">Times shown in your local timezone</span></div>
      <div className="table-scroll"><table><thead><tr><th>CHANGE</th><th>ACTOR</th><th>CHANNEL</th><th>TIME</th><th>CORRELATION</th><th>FIELD CHANGES</th></tr></thead><tbody>
        {result?.items.map(entry => <AuditRow key={entry.id} entry={entry}/>)}
      </tbody></table>{loading && <div className="empty-state" role="status">Loading audit history…</div>}{!loading && !error && result?.items.length === 0 && <div className="empty-state"><strong>No audit entries found</strong><p>Try changing or clearing the filters.</p></div>}</div>
      <div className="audit-pagination"><span>Page {result ? result.page + 1 : 1} of {Math.max(result?.totalPages ?? 0, 1)} · {result?.totalElements ?? 0} total</span><div><button className="button button-outline button-sm" disabled={!result || result.page <= 0 || loading} onClick={() => page((result?.page ?? 1) - 1)}>Previous</button><button className="button button-outline button-sm" disabled={!result || result.page + 1 >= result.totalPages || loading} onClick={() => page((result?.page ?? 0) + 1)}>Next</button></div></div>
    </div>
  </>;
}

function AuditRow({ entry }: { entry: AuditEntry }) {
  let fields: Record<string, { old?: unknown; new?: unknown }> = {};
  try { fields = JSON.parse(entry.changedFields) as typeof fields; } catch { /* Keep malformed legacy values readable below. */ }
  const when = new Date(`${entry.occurredAtUtc}Z`).toLocaleString();
  return <tr><td><strong>{entry.action}</strong><small className="audit-secondary">{entry.entityType} · #{entry.recordId}</small></td>
    <td>{entry.actorId}<small className="audit-secondary">{entry.actorRole} · {entry.actorType}</small></td><td>{entry.channel}</td>
    <td><time dateTime={`${entry.occurredAtUtc}Z`}>{when}</time><small className="audit-secondary">UTC {entry.occurredAtUtc}</small></td>
    <td className="audit-correlation">{entry.correlationId}</td><td><div className="audit-changes">{Object.entries(fields).length ? Object.entries(fields).map(([key, value]) => <div key={key}><strong>{key}</strong><span>{display(value.old)} → {display(value.new)}</span></div>) : <code>{entry.changedFields}</code>}</div></td>
  </tr>;
}

function display(value: unknown) { return value === null || value === undefined || value === "" ? "—" : typeof value === "string" ? value : JSON.stringify(value); }
function toUtcParam(localValue: string) { return localValue ? new Date(localValue).toISOString().slice(0, 19) : undefined; }
