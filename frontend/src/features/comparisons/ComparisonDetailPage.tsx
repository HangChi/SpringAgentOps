import { useQuery } from "@tanstack/react-query";
import { Link, useParams } from "react-router-dom";
import { useProject } from "../../app/project-context";
import { PageState } from "../../shared/ui/PageState";
import { comparisonKeys, createComparisonApi } from "./comparison-api";
import { classifyComparison, signedDelta } from "./comparison-view";

const api = createComparisonApi();
const labels: Record<string,string> = { SUCCESS_RATE: "success rate", AVERAGE_SCORE: "average score", AVERAGE_COST_MICROS: "average cost", AVERAGE_LATENCY_MS: "latency", P95_LATENCY_MS: "p95 latency", TOOL_ERROR_RATE: "tool error rate" };
export function ComparisonDetailPage() {
  const { projectSlug } = useProject(); const { comparisonId = "" } = useParams();
  const query = useQuery({ queryKey: comparisonKeys.detail(projectSlug, comparisonId), queryFn: ({ signal }) => api.get(projectSlug, comparisonId, signal) });
  if (query.isPending) return <main id="main-content" className="page-shell"><PageState kind="loading" title="Loading comparison" /></main>;
  if (!query.data) return <main id="main-content" className="page-shell"><PageState kind="error" title="Comparison unavailable" /></main>;
  const value = query.data; const changes = value.result.caseChanges; const classification = classifyComparison(changes);
  return <main id="main-content" className="page-shell entity-page"><nav className="detail-breadcrumb"><Link to={`/projects/${projectSlug}/evaluation/comparisons`}>Comparisons</Link><span>/</span><span className="mono">{comparisonId}</span></nav><section className="detail-hero"><div><p className="eyebrow">Channel {value.channel}</p><h1>{classification}</h1><p>Candidate <span className="mono">{value.candidateRunId}</span> against baseline <span className="mono">{value.baselineRunId}</span>.</p></div><span className={`comparison-verdict status-${classification.toLowerCase()}`}>{classification}</span></section>
    <section className="delta-grid">{Object.entries(value.result.metrics).map(([key, metric]) => <article key={key} className="delta-card"><span>{labels[key] ?? key}</span><strong>{signedDelta(metric.relativeDelta, labels[key] ?? key)}</strong><small>{metric.availabilityReason ?? `${metric.baseline ?? "—"} → ${metric.candidate ?? "—"} ${metric.unit ?? ""}`}</small></article>)}</section>
    <section className="change-columns"><CaseGroup title="Regressed cases" items={changes.newFailures} tone="danger" project={projectSlug} /><CaseGroup title="Fixed cases" items={changes.fixed} tone="success" project={projectSlug} /><CaseGroup title="Not comparable" items={changes.incomparable} tone="neutral" project={projectSlug} /></section>
  </main>;
}
function CaseGroup({ title, items, tone, project }: { title: string; items: string[]; tone: string; project: string }) { return <article className={`change-group ${tone}`}><h2>{title}</h2>{items.length ? <ul>{items.map(item => <li key={item}><Link to={`/projects/${project}/datasets?case=${encodeURIComponent(item)}`}>Case {item}</Link></li>)}</ul> : <p>None</p>}</article>; }
