import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useParams } from "react-router-dom";

import { useProject } from "../../app/project-context";
import { DataTable } from "../../shared/ui/DataTable";
import { PageState } from "../../shared/ui/PageState";
import { StatusBadge } from "../../shared/ui/StatusBadge";
import { createEvaluationApi, evaluationKeys, type EvaluationApi, type EvaluationRun } from "./evaluation-api";

const defaultApi = createEvaluationApi();
export function runRefetchInterval(query: { state: { data?: Pick<EvaluationRun, "status"> } }): number | false {
  const status = query.state.data?.status;
  return status === "PENDING" || status === "RUNNING" ? 5000 : false;
}

export function RunDetailPage({ api = defaultApi }: { api?: EvaluationApi }) {
  const { projectSlug } = useProject(); const { runId = "" } = useParams(); const queryClient = useQueryClient();
  const run = useQuery({ queryKey: evaluationKeys.run(projectSlug, runId), queryFn: ({ signal }) => api.getRun(projectSlug, runId, signal), refetchInterval: runRefetchInterval });
  const cases = useQuery({ queryKey: evaluationKeys.cases(projectSlug, runId), queryFn: ({ signal }) => api.listCases(projectSlug, runId, signal), refetchInterval: () => run.data?.status === "PENDING" || run.data?.status === "RUNNING" ? 5000 : false });
  const cancel = useMutation({ mutationFn: () => api.cancelRun(projectSlug, runId), onSuccess: (value) => queryClient.setQueryData(evaluationKeys.run(projectSlug, runId), value) });
  if (run.isPending) return <main id="main-content" className="page-shell"><PageState kind="loading" title="Loading evaluation run" /></main>;
  if (!run.data) return <main id="main-content" className="page-shell"><PageState kind="error" title="Run is unavailable" /></main>;
  const value = run.data; const complete = value.progress.passed + value.progress.failed + value.progress.error + value.progress.cancelled; const percent = value.progress.total === 0 ? 100 : Math.round(complete * 100 / value.progress.total); const cancellable = value.status === "PENDING" || value.status === "RUNNING";
  return <main id="main-content" className="page-shell entity-page"><nav className="detail-breadcrumb"><Link to={`/projects/${projectSlug}/evaluation/runs`}>Runs</Link><span>/</span><span className="mono">{runId}</span></nav><section className="detail-hero"><div><p className="eyebrow">Suite revision {String((value.snapshot as { suiteRevision?: number }).suiteRevision ?? "—")}</p><h1>Evaluation run</h1><div className="run-status-line"><StatusBadge tone={value.status === "COMPLETED" ? "success" : value.status === "FAILED" ? "danger" : "info"}>{value.status}</StatusBadge><span className="mono">{runId}</span></div></div>{cancellable ? <button className="danger-action" disabled={cancel.isPending || value.cancellationRequested} onClick={() => cancel.mutate()}>{value.cancellationRequested ? "Cancellation requested" : "Cancel run"}</button> : null}</section>
    <section className="run-progress" aria-label="Run progress"><div className="progress-track"><span style={{ width: `${percent}%` }} /></div><strong>{percent}%</strong><div className="progress-counts"><span>Passed {value.progress.passed}</span><span>Failed {value.progress.failed}</span><span>Errors {value.progress.error}</span><span>Running {value.progress.running}</span><span>Pending {value.progress.pending}</span></div></section>
    {cases.isPending ? <PageState kind="loading" title="Loading case results" /> : cases.data?.length === 0 ? <PageState kind="empty" title="No case results" /> : null}
    {cases.data?.length ? <section className="entity-panel"><DataTable label="Evaluation case results"><thead><tr><th>Case</th><th>Status</th><th>Attempts</th><th>Latency</th><th>Tokens</th><th>Trace</th></tr></thead><tbody>{cases.data.map((item) => <tr key={item.caseId}><td className="mono">{item.caseId}</td><td><StatusBadge tone={item.status === "PASSED" ? "success" : item.status === "FAILED" || item.status === "ERROR" ? "danger" : "info"}>{item.status}</StatusBadge></td><td>{item.attempts}</td><td className="mono">{item.durationMs == null ? "—" : `${item.durationMs} ms`}</td><td className="mono">{item.tokens ?? "—"}</td><td>{item.traceId ? <Link className="data-link mono" to={`/projects/${projectSlug}/traces/${item.traceId}`}>{item.traceId.slice(0, 8)}</Link> : "—"}</td></tr>)}</tbody></DataTable></section> : null}
  </main>;
}
