import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";

import { useProject } from "../../app/project-context";
import { useI18n } from "../../shared/i18n/I18nProvider";
import { DataTable } from "../../shared/ui/DataTable";
import { PageState } from "../../shared/ui/PageState";
import { StatusBadge } from "../../shared/ui/StatusBadge";
import { createOverviewApi, type OverviewApi, type ProjectOverview } from "./overview-api";

const defaultApi = createOverviewApi();

export function OverviewPage({ api = defaultApi }: { api?: OverviewApi }) {
  const { projectSlug } = useProject();
  const { formatDate, formatNumber, t } = useI18n();
  const query = useQuery({
    queryKey: ["project-overview", projectSlug, "PT24H"],
    queryFn: ({ signal }) => api.getProjectOverview(projectSlug, "PT24H", signal),
  });

  if (query.isPending) {
    return <main id="main-content" className="page-shell"><PageState kind="loading" title={t("overview.loading")} /></main>;
  }
  if (query.isError) {
    return <main id="main-content" className="page-shell"><PageState
      kind="error"
      title={t("overview.errorTitle")}
      body={t("overview.errorBody")}
      action={<button className="primary-action" onClick={() => query.refetch()}>{t("overview.retry")}</button>}
    /></main>;
  }

  const overview = query.data;
  const metrics = overview.traceMetrics;
  const traceHref = `/projects/${encodeURIComponent(projectSlug)}/traces`;

  return (
    <main id="main-content" className="page-shell overview-page">
      <section className="page-intro" aria-labelledby="overview-heading">
        <div>
          <p className="breadcrumb mono">{t("overview.project")} / {projectSlug}</p>
          <h1 id="overview-heading">{t("overview.title")}</h1>
          <p>{t("overview.subtitle")}</p>
        </div>
        <div className="window-stamp"><span>{t("overview.windowLabel")}</span><strong>{t("overview.windowValue")}</strong></div>
      </section>

      <section className="metric-grid" aria-label={t("overview.metricsLabel")}>
        <Metric label={t("overview.traceCount")} value={formatNumber(metrics.traceCount)} detail={t("overview.traceDetail")} />
        <Metric label={t("overview.successRate")} value={percent(metrics.successRate)} detail={t("overview.successDetail", { count: metrics.successfulCount })} tone="success" />
        <Metric label={t("overview.p95Latency")} value={duration(metrics.p95DurationMs)} detail={t("overview.latencyDetail")} />
        <Metric label={t("overview.tokens")} value={formatNumber(metrics.tokenCount)} detail={t("overview.tokensDetail")} />
        <Metric label={t("overview.cost")} value={`$${Number(metrics.estimatedCost).toFixed(2)}`} detail={t("overview.costDetail")} tone="accent" />
      </section>

      <section className="overview-signal" data-state={metrics.errorCount > 0 ? "attention" : "clear"}>
        <span className="overview-signal-mark" aria-hidden="true" />
        <div><p className="eyebrow">{t("overview.errorSignal")}</p><strong>{t("overview.errors", { count: metrics.errorCount })}</strong></div>
        <Link to={`${traceHref}?status=ERROR`}>{t("overview.inspectErrors")}</Link>
      </section>

      <div className="overview-layout">
        <section className="overview-panel overview-runs" aria-labelledby="recent-runs-heading">
          <PanelHeading id="recent-runs-heading" title={t("overview.recentRuns")} detail={t("overview.latestTen")} link={`/projects/${encodeURIComponent(projectSlug)}/evaluation/runs`} linkLabel={t("overview.allRuns")} />
          {overview.recentRuns.length === 0 ? <CompactEmpty copy={t("overview.noRuns")} /> : (
            <DataTable label={t("overview.recentRuns")}>
              <thead><tr><th>{t("overview.suite")}</th><th>{t("overview.status")}</th><th>{t("overview.cases")}</th><th>{t("overview.started")}</th></tr></thead>
              <tbody>{overview.recentRuns.map((run) => <tr key={run.id}>
                <td><Link className="data-link" aria-label={`${run.suiteName} run`} to={`/projects/${encodeURIComponent(projectSlug)}/evaluation/runs/${run.id}`}>{run.suiteName}</Link></td>
                <td><StatusBadge tone={run.failedCount + run.errorCount > 0 ? "danger" : run.status === "COMPLETED" ? "success" : "info"}>{run.status}</StatusBadge></td>
                <td className="mono">{run.passedCount}/{run.totalCount}</td>
                <td className="mono time-cell">{formatDate(run.createdAt)}</td>
              </tr>)}</tbody>
            </DataTable>
          )}
        </section>

        <div className="overview-side-stack">
          <OverviewListPanel title={t("overview.baselines")} detail={t("overview.baselinesDetail")} empty={t("overview.noBaselines")} items={overview.baselines.map((baseline) => ({
            key: `${baseline.suiteId}:${baseline.channel}`,
            title: baseline.channel,
            meta: baseline.suiteName,
            href: `/projects/${encodeURIComponent(projectSlug)}/evaluation/comparisons?view=baselines&suiteId=${baseline.suiteId}`,
          }))} />
          <OverviewListPanel title={t("overview.activeGates")} detail={t("overview.gatesDetail")} empty={t("overview.noGates")} items={overview.activeGates.map((gate) => ({
            key: gate.id,
            title: gate.name,
            meta: t("overview.version", { version: gate.version }),
            href: `/projects/${encodeURIComponent(projectSlug)}/evaluation/quality-gates/${gate.id}`,
          }))} />
          <GitHubPanel github={overview.github} projectSlug={projectSlug} />
        </div>
      </div>
    </main>
  );
}

function Metric({ label, value, detail, tone = "neutral" }: { label: string; value: string; detail: string; tone?: "neutral" | "success" | "accent" }) {
  return <article className="metric-card" data-tone={tone}><span>{label}</span><strong className="mono">{value}</strong><p>{detail}</p></article>;
}

function PanelHeading({ id, title, detail, link, linkLabel }: { id: string; title: string; detail: string; link: string; linkLabel: string }) {
  return <header className="panel-heading"><div><h2 id={id}>{title}</h2><p>{detail}</p></div><Link to={link}>{linkLabel}</Link></header>;
}

function CompactEmpty({ copy }: { copy: string }) {
  return <div className="compact-empty"><span aria-hidden="true" /><p>{copy}</p></div>;
}

type ListItem = { key: string; title: string; meta: string; href: string };

function OverviewListPanel({ title, detail, empty, items }: { title: string; detail: string; empty: string; items: ListItem[] }) {
  return <section className="overview-panel"><header className="panel-heading"><div><h2>{title}</h2><p>{detail}</p></div></header>{items.length === 0 ? <CompactEmpty copy={empty} /> : <ul className="overview-link-list">{items.map((item) => <li key={item.key}><Link to={item.href}><span>{item.title}</span><small>{item.meta}</small></Link></li>)}</ul>}</section>;
}

function GitHubPanel({ github, projectSlug }: { github: ProjectOverview["github"]; projectSlug: string }) {
  const { t } = useI18n();
  return <section className="overview-panel github-readiness" data-connected={github.connected}>
    <header className="panel-heading"><div><h2>{t("overview.github")}</h2><p>{github.connected ? t("overview.githubReady", { count: github.activeRepositoryCount }) : t("overview.githubNotReady")}</p></div><StatusBadge tone={github.connected ? "success" : "warning"}>{github.connected ? t("overview.connected") : t("overview.setupRequired")}</StatusBadge></header>
    {github.repositories.length > 0 ? <ul className="repository-list">{github.repositories.map((repository) => <li className="mono" key={repository}>{repository}</li>)}</ul> : null}
    <Link className="panel-action" to={`/projects/${encodeURIComponent(projectSlug)}/integrations/github`}>{t("overview.manageGithub")}</Link>
  </section>;
}

function percent(value: number | null) {
  return value == null ? "—" : `${value.toFixed(1)}%`;
}

function duration(value: number | null) {
  if (value == null) return "—";
  return value >= 1_000 ? `${(value / 1_000).toFixed(2)} s` : `${value} ms`;
}
