import { useMutation, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";

import { useProject } from "../../app/project-context";
import { DataTable } from "../../shared/ui/DataTable";
import { Dialog } from "../../shared/ui/Dialog";
import { PageState } from "../../shared/ui/PageState";
import { StatusBadge } from "../../shared/ui/StatusBadge";
import { createEvaluationApi, evaluationKeys, type EvaluationApi, type RunStatus } from "./evaluation-api";

const defaultApi = createEvaluationApi();
export function RunListPage({ api = defaultApi }: { api?: EvaluationApi }) {
  const { projectSlug } = useProject(); const navigate = useNavigate(); const [search, setSearch] = useSearchParams(); const [open, setOpen] = useState(false); const [suiteToRun, setSuiteToRun] = useState("");
  const filters = { suiteId: search.get("suiteId") || undefined, status: (search.get("status") || undefined) as RunStatus | undefined, cursor: search.get("cursor") || undefined };
  const suites = useQuery({ queryKey: evaluationKeys.suites(projectSlug), queryFn: ({ signal }) => api.listSuites(projectSlug, undefined, undefined, signal) });
  const runs = useQuery({ queryKey: evaluationKeys.runs(projectSlug, filters), queryFn: ({ signal }) => api.listRuns(projectSlug, filters, signal) });
  const create = useMutation({ mutationFn: () => api.createRun(projectSlug, suiteToRun), onSuccess: (run) => navigate(`/projects/${projectSlug}/evaluation/runs/${run.id}`) });
  return <main id="main-content" className="page-shell entity-page"><section className="page-intro"><div><p className="breadcrumb mono">Project / {projectSlug}</p><h1>Evaluation runs</h1><p>Track durable case execution, resource budgets, evaluator outcomes, and cancellation.</p></div><button className="primary-action" onClick={() => setOpen(true)}>Start run</button></section>
    <div className="entity-filter"><label>Suite<select value={filters.suiteId ?? ""} onChange={(e) => { const next = new URLSearchParams(search); e.target.value ? next.set("suiteId", e.target.value) : next.delete("suiteId"); next.delete("cursor"); setSearch(next); }}><option value="">All suites</option>{suites.data?.items.map((suite) => <option key={suite.id} value={suite.id}>{suite.name}</option>)}</select></label><label>Status<select value={filters.status ?? ""} onChange={(e) => { const next = new URLSearchParams(search); e.target.value ? next.set("status", e.target.value) : next.delete("status"); next.delete("cursor"); setSearch(next); }}><option value="">All statuses</option>{["PENDING","RUNNING","COMPLETED","FAILED","CANCELLED"].map((status) => <option key={status}>{status}</option>)}</select></label></div>
    {runs.isPending ? <PageState kind="loading" title="Loading runs" /> : runs.data?.items.length === 0 ? <PageState kind="empty" title="No evaluation runs" /> : null}
    {runs.data?.items.length ? <section className="entity-panel"><DataTable label="Evaluation runs"><thead><tr><th>Run</th><th>Suite</th><th>Status</th><th>Progress</th><th>Created</th></tr></thead><tbody>{runs.data.items.map((run) => <tr key={run.id}><td><Link className="data-link mono" to={`/projects/${projectSlug}/evaluation/runs/${run.id}`}>{run.id.slice(0, 8)}</Link></td><td><Link to={`/projects/${projectSlug}/evaluation/suites/${run.suiteId}`}>{suites.data?.items.find((suite) => suite.id === run.suiteId)?.name ?? run.suiteId.slice(0, 8)}</Link></td><td><StatusBadge tone={run.status === "COMPLETED" ? "success" : run.status === "FAILED" ? "danger" : "info"}>{run.status}</StatusBadge></td><td className="mono">{run.progress.passed + run.progress.failed + run.progress.error + run.progress.cancelled}/{run.progress.total}</td><td className="mono time-cell">{new Date(run.createdAt).toISOString()}</td></tr>)}</tbody></DataTable>{runs.data.nextCursor ? <button className="next-page" onClick={() => { const next = new URLSearchParams(search); next.set("cursor", runs.data!.nextCursor!); setSearch(next); }}>Load more runs</button> : null}</section> : null}
    <Dialog open={open} title="Start evaluation run" description="The selected Suite revision is snapshotted into a durable Run." onClose={() => setOpen(false)}><label className="dialog-field">Suite<select aria-label="Suite" value={suiteToRun} onChange={(event) => setSuiteToRun(event.target.value)}><option value="">Select a suite</option>{suites.data?.items.map((suite) => <option key={suite.id} value={suite.id}>{suite.name}</option>)}</select></label><button className="primary-action" disabled={!suiteToRun || create.isPending} onClick={() => create.mutate()}>Start</button><button className="secondary-action" onClick={() => setOpen(false)}>Cancel</button></Dialog>
  </main>;
}
