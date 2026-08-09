import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { useProject } from "../../app/project-context";
import { DataTable } from "../../shared/ui/DataTable";
import { PageState } from "../../shared/ui/PageState";
import { StatusBadge } from "../../shared/ui/StatusBadge";
import { createEvaluationApi, evaluationKeys } from "../evaluation/evaluation-api";
import { comparisonKeys, createComparisonApi } from "./comparison-api";

const api = createComparisonApi(); const evaluations = createEvaluationApi();
export function ComparisonListPage() {
  const { projectSlug } = useProject(); const navigate = useNavigate(); const qc = useQueryClient(); const [search, setSearch] = useSearchParams();
  const [suiteId, setSuiteId] = useState(""); const [channel, setChannel] = useState("main"); const [baselineRun, setBaselineRun] = useState(""); const [candidateRun, setCandidateRun] = useState("");
  const suites = useQuery({ queryKey: evaluationKeys.suites(projectSlug), queryFn: ({ signal }) => evaluations.listSuites(projectSlug, undefined, undefined, signal) });
  const runs = useQuery({ queryKey: evaluationKeys.runs(projectSlug, { suiteId }), enabled: Boolean(suiteId), queryFn: ({ signal }) => evaluations.listRuns(projectSlug, { suiteId, status: "COMPLETED" }, signal) });
  const baseline = useQuery({ queryKey: ["baseline", projectSlug, suiteId, channel], enabled: Boolean(suiteId && channel), queryFn: ({ signal }) => api.getBaseline(projectSlug, suiteId, channel, signal) });
  const history = useQuery({ queryKey: [...comparisonKeys.all(projectSlug), search.get("cursor")], queryFn: ({ signal }) => api.list(projectSlug, search.get("cursor") ?? undefined, signal) });
  const setBase = useMutation({ mutationFn: () => api.setBaseline(projectSlug, suiteId, channel, baselineRun, baseline.data?.version ?? 0), onSuccess: () => qc.invalidateQueries({ queryKey: ["baseline", projectSlug, suiteId, channel] }) });
  const compare = useMutation({ mutationFn: () => api.compare(projectSlug, suiteId, channel, candidateRun), onSuccess: (value) => navigate(`/projects/${projectSlug}/evaluation/comparisons/${value.id}`) });
  return <main id="main-content" className="page-shell entity-page"><section className="page-intro"><div><p className="breadcrumb mono">Project / {projectSlug}</p><h1>Baseline comparisons</h1><p>Pin a completed run as the baseline, then inspect signed deltas and changed cases.</p></div></section>
    <section className="comparison-workbench"><label>Suite<select value={suiteId} onChange={(e) => { setSuiteId(e.target.value); setBaselineRun(""); setCandidateRun(""); }}><option value="">Select a suite</option>{suites.data?.items.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}</select></label><label>Channel<input value={channel} onChange={e => setChannel(e.target.value)} /></label><label>Baseline run<select value={baselineRun} onChange={e => setBaselineRun(e.target.value)}><option value="">Select completed run</option>{runs.data?.items.map(r => <option key={r.id} value={r.id}>{r.id.slice(0,8)}</option>)}</select></label><button className="secondary-action" disabled={!baselineRun || setBase.isPending} onClick={() => setBase.mutate()}>{baseline.data ? "Replace baseline" : "Set baseline"}</button><label>Candidate run<select value={candidateRun} onChange={e => setCandidateRun(e.target.value)}><option value="">Select completed run</option>{runs.data?.items.map(r => <option key={r.id} value={r.id}>{r.id.slice(0,8)}</option>)}</select></label><button className="primary-action" disabled={!candidateRun || !baseline.data || compare.isPending} onClick={() => compare.mutate()}>Create comparison</button></section>
    {history.isPending ? <PageState kind="loading" title="Loading comparison history" /> : history.data?.items.length === 0 ? <PageState kind="empty" title="No comparisons yet" /> : null}
    {history.data?.items.length ? <section className="entity-panel"><DataTable label="Comparison history"><thead><tr><th>Comparison</th><th>Channel</th><th>Result</th><th>Candidate</th><th>Created</th></tr></thead><tbody>{history.data.items.map(item => <tr key={item.id}><td><Link className="data-link mono" to={`/projects/${projectSlug}/evaluation/comparisons/${item.id}`}>{item.id.slice(0,8)}</Link></td><td>{item.channel}</td><td><StatusBadge tone={item.classification === "REGRESSED" ? "danger" : item.classification === "IMPROVED" ? "success" : "neutral"}>{item.classification.replaceAll("_", " ")}</StatusBadge></td><td className="mono">{item.candidateRunId.slice(0,8)}</td><td className="mono">{new Date(item.createdAt).toISOString()}</td></tr>)}</tbody></DataTable>{history.data.nextCursor ? <button className="next-page" onClick={() => setSearch({ cursor: history.data!.nextCursor! })}>Load more</button> : null}</section> : null}
  </main>;
}
