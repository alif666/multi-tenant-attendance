"use client";

import { useCallback, useEffect, useState } from "react";
import { StatusPill } from "@/components/ui/status-pill";
import { attendanceApi } from "@/lib/api/client";
import type { Identity, SchedulerMetadata, SchedulerRun } from "@/lib/api/types";

export function SchedulerConsole({ identity }: { identity: Identity }) {
  const [metadata, setMetadata] = useState<SchedulerMetadata | null>(null);
  const [runs, setRuns] = useState<SchedulerRun[]>([]);
  const [selected, setSelected] = useState<SchedulerRun | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const load = useCallback(async (preferredRunId?: number) => {
    setBusy(true);
    setError("");
    try {
      const [job, history] = await Promise.all([
        attendanceApi.schedulerMetadata(identity),
        attendanceApi.schedulerRuns(identity),
      ]);
      setMetadata(job);
      setRuns(history);
      const runId = preferredRunId ?? history[0]?.id;
      if (runId) {
        const detail = await attendanceApi.schedulerRun(identity, runId);
        setSelected(detail);
      } else {
        setSelected(null);
      }
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Could not load scheduler status.");
    } finally {
      setBusy(false);
    }
  }, [identity]);

  useEffect(() => {
    const timer = window.setTimeout(() => { void load(); }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  const trigger = async () => {
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const run = await attendanceApi.triggerSchedulerRun(identity);
      setNotice(`Run #${run.id} finished with status ${run.status.toLowerCase().replaceAll("_", " ")}.`);
      await load(run.id);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Could not start a scheduler run.");
    } finally {
      setBusy(false);
    }
  };

  const retry = async () => {
    if (!selected) return;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const run = await attendanceApi.retrySchedulerRun(identity, selected.id);
      setNotice(`Retry finished with status ${run.status.toLowerCase().replaceAll("_", " ")}.`);
      await load(run.id);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Could not retry failed work.");
    } finally {
      setBusy(false);
    }
  };

  const openRun = async (runId: number) => {
    setBusy(true);
    setError("");
    try {
      setSelected(await attendanceApi.schedulerRun(identity, runId));
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "Could not load this run.");
    } finally {
      setBusy(false);
    }
  };

  return <>
    <PageHeading
      eyebrow="OPERATIONS"
      title="Late detection"
      subtitle="Run the office-local attendance check and inspect its recovery history."
      action={<div className="scheduler-actions">
        <button className="button button-outline" onClick={() => void load()} disabled={busy}>Refresh</button>
        <button className="button button-primary" onClick={() => void trigger()} disabled={busy}>Run now</button>
      </div>}
    />

    {error && <div className="scheduler-message scheduler-message--error" role="alert">{error}</div>}
    {notice && <div className="scheduler-message scheduler-message--success" role="status">{notice}</div>}

    <section className="scheduler-metrics" aria-label="Scheduler configuration">
      <Metric label="Schedule" value={metadata?.schedule ?? "Loading…"} detail={`Timezone: ${metadata?.timezone ?? "—"}`} />
      <Metric label="Next scheduled run" value={metadata ? formatUtc(metadata.nextRunAtUtc) : "Loading…"} detail={metadata?.enabled ? "Scheduler enabled" : "Scheduler disabled"} />
      <Metric label="Retry policy" value={`${metadata?.maxAttempts ?? "—"} attempts`} detail={metadata ? `${metadata.retryDelaySeconds.join(" / ")} sec backoff · ${metadata.leaseSeconds} sec claim lease` : "Loading configuration"} />
    </section>

    <section className="card table-card scheduler-history">
      <div className="card-toolbar"><div><strong>Run history</strong><p className="muted toolbar-subtitle">Runs visible for your assigned offices.</p></div><span className="muted">{runs.length} recent runs</span></div>
      {runs.length === 0 ? <div className="empty-state"><span className="empty-icon">◷</span><strong>No scheduler runs yet</strong><p>Use Run now to check your assigned offices.</p></div> :
        <div className="table-scroll"><table><thead><tr><th>RUN</th><th>TRIGGER</th><th>SCHEDULED</th><th>STATUS</th><th>WORK</th></tr></thead><tbody>
          {runs.map(run => <tr key={run.id} className={selected?.id === run.id ? "scheduler-selected-row" : ""}>
            <td><button className="scheduler-run-link" onClick={() => void openRun(run.id)}>#{run.id}</button></td>
            <td>{run.trigger_type === "MANUAL" ? "Manual" : "Scheduled"}</td>
            <td>{formatUtc(run.scheduled_at_utc)}</td>
            <td><RunStatus status={run.status} /></td>
            <td>{run.completed_items}/{run.total_items} complete{run.failed_items ? ` · ${run.failed_items} failed` : ""}</td>
          </tr>)}
        </tbody></table></div>}
    </section>

    {selected && <section className="card scheduler-detail">
      <div className="card-heading"><div><h2>Run #{selected.id}</h2><p>{selected.run_key}</p></div><div className="scheduler-detail-actions"><RunStatus status={selected.status} />{selected.failed_items > 0 && <button className="button button-outline button-sm" onClick={() => void retry()} disabled={busy}>Retry failed items</button>}</div></div>
      <div className="scheduler-summary"><span><small>Started</small><strong>{formatUtc(selected.started_at_utc)}</strong></span><span><small>Completed</small><strong>{formatUtc(selected.completed_at_utc)}</strong></span><span><small>Instances</small><strong>{formatInstances(selected.instances)}</strong></span></div>
      {selected.items?.length ? <div className="table-scroll"><table><thead><tr><th>OFFICE</th><th>WORK DATE</th><th>STATUS</th><th>ATTEMPTS</th><th>LAST ERROR</th></tr></thead><tbody>
        {selected.items.map(item => <tr key={item.id}><td>{item.office_id}</td><td>{item.work_date}</td><td><RunStatus status={item.status} /></td><td>{item.attempt_count}</td><td className="scheduler-error-cell">{item.last_error || "—"}</td></tr>)}
      </tbody></table></div> : <div className="empty-state"><strong>No work items are available for this run.</strong></div>}
    </section>}
  </>;
}

function Metric({ label, value, detail }: { label: string; value: string; detail: string }) {
  return <article className="card scheduler-metric"><span>{label}</span><strong>{value}</strong><small>{detail}</small></article>;
}

function RunStatus({ status }: { status: SchedulerRun["status"] | NonNullable<SchedulerRun["items"]>[number]["status"] }) {
  const tone = status === "COMPLETED" ? "green" : status === "RUNNING" || status === "CLAIMED" || status === "PENDING" ? "amber" : status === "FAILED" || status === "PARTIAL_FAILED" ? "red" : "neutral";
  return <StatusPill tone={tone}>{status.toLowerCase().replaceAll("_", " ")}</StatusPill>;
}

function formatUtc(value: string | null) {
  if (!value) return "—";
  const normalized = value.endsWith("Z") ? value : `${value}Z`;
  const date = new Date(normalized);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

function formatInstances(value: SchedulerRun["instances"]) {
  if (!value) return "—";
  if (Array.isArray(value)) return value.join(", ") || "—";
  try {
    const parsed: unknown = JSON.parse(value);
    return Array.isArray(parsed) ? parsed.join(", ") || "—" : value;
  } catch {
    return value;
  }
}

function PageHeading({ eyebrow, title, subtitle, action }: { eyebrow: string; title: string; subtitle: string; action: React.ReactNode }) {
  return <div className="page-heading"><div><span className="eyebrow">{eyebrow}</span><h1>{title}</h1><p>{subtitle}</p></div>{action}</div>;
}
