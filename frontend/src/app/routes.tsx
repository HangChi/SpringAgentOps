import { lazy, Suspense } from "react";
import { Navigate, Route, Routes } from "react-router-dom";

import { TraceDetailPage } from "../features/trace-detail/TraceDetailPage";
import { TraceListPage } from "../features/trace-list/TraceListPage";
import type { TraceApi } from "../shared/api/trace-api";
import { PageState } from "../shared/ui/PageState";
import { ProjectShell } from "./ProjectShell";

const OverviewPage = lazy(() => import("../features/overview/OverviewPage")
  .then((module) => ({ default: module.OverviewPage })));
const DatasetListPage = lazy(() => import("../features/datasets/DatasetListPage")
  .then((module) => ({ default: module.DatasetListPage })));
const DatasetDetailPage = lazy(() => import("../features/datasets/DatasetDetailPage")
  .then((module) => ({ default: module.DatasetDetailPage })));
const SuiteListPage = lazy(() => import("../features/evaluation/SuiteListPage").then((module) => ({ default: module.SuiteListPage })));
const SuiteDetailPage = lazy(() => import("../features/evaluation/SuiteDetailPage").then((module) => ({ default: module.SuiteDetailPage })));
const RunListPage = lazy(() => import("../features/evaluation/RunListPage").then((module) => ({ default: module.RunListPage })));
const RunDetailPage = lazy(() => import("../features/evaluation/RunDetailPage").then((module) => ({ default: module.RunDetailPage })));
const ComparisonListPage = lazy(() => import("../features/comparisons/ComparisonListPage").then((module) => ({ default: module.ComparisonListPage })));
const ComparisonDetailPage = lazy(() => import("../features/comparisons/ComparisonDetailPage").then((module) => ({ default: module.ComparisonDetailPage })));
const QualityGateListPage = lazy(() => import("../features/quality-gates/QualityGateListPage").then((module) => ({ default: module.QualityGateListPage })));
const QualityGateDetailPage = lazy(() => import("../features/quality-gates/QualityGateDetailPage").then((module) => ({ default: module.QualityGateDetailPage })));
const GitHubIntegrationPage = lazy(() => import("../features/github/GitHubIntegrationPage").then((module) => ({ default: module.GitHubIntegrationPage })));
const ProjectSettingsPage = lazy(() => import("../features/settings/ProjectSettingsPage").then((module) => ({ default: module.ProjectSettingsPage })));
const ApiKeysPage = lazy(() => import("../features/settings/ApiKeysPage").then((module) => ({ default: module.ApiKeysPage })));
const SecurityPolicyPage = lazy(() => import("../features/settings/SecurityPolicyPage").then((module) => ({ default: module.SecurityPolicyPage })));
const AuditLogPage = lazy(() => import("../features/settings/AuditLogPage").then((module) => ({ default: module.AuditLogPage })));

export function AppRoutes({ api }: { api: TraceApi }) {
  return (
    <Routes>
      <Route path="/projects/:projectId" element={<ProjectShell />}>
        <Route path="overview" element={<Suspense fallback={<PageState kind="loading" title="Loading project overview" />}><OverviewPage /></Suspense>} />
        <Route path="traces" element={<TraceListPage api={api} />} />
        <Route path="traces/:traceId" element={<TraceDetailPage api={api} />} />
        <Route path="datasets" element={<Suspense fallback={<PageState kind="loading" title="Loading datasets" />}><DatasetListPage /></Suspense>} />
        <Route path="datasets/:datasetId" element={<Suspense fallback={<PageState kind="loading" title="Loading dataset" />}><DatasetDetailPage /></Suspense>} />
        <Route path="evaluation/suites" element={<Suspense fallback={<PageState kind="loading" title="Loading suites" />}><SuiteListPage /></Suspense>} />
        <Route path="evaluation/suites/:suiteId" element={<Suspense fallback={<PageState kind="loading" title="Loading suite" />}><SuiteDetailPage /></Suspense>} />
        <Route path="evaluation/runs" element={<Suspense fallback={<PageState kind="loading" title="Loading runs" />}><RunListPage /></Suspense>} />
        <Route path="evaluation/runs/:runId" element={<Suspense fallback={<PageState kind="loading" title="Loading run" />}><RunDetailPage /></Suspense>} />
        <Route path="evaluation/comparisons" element={<Suspense fallback={<PageState kind="loading" title="Loading comparisons" />}><ComparisonListPage /></Suspense>} />
        <Route path="evaluation/comparisons/:comparisonId" element={<Suspense fallback={<PageState kind="loading" title="Loading comparison" />}><ComparisonDetailPage /></Suspense>} />
        <Route path="evaluation/quality-gates" element={<Suspense fallback={<PageState kind="loading" title="Loading quality gates" />}><QualityGateListPage /></Suspense>} />
        <Route path="evaluation/quality-gates/:gateId" element={<Suspense fallback={<PageState kind="loading" title="Loading quality gate" />}><QualityGateDetailPage /></Suspense>} />
        <Route path="integrations/github" element={<Suspense fallback={<PageState kind="loading" title="Loading GitHub integration" />}><GitHubIntegrationPage /></Suspense>} />
        <Route path="settings/project" element={<Suspense fallback={<PageState kind="loading" title="Loading project settings" />}><ProjectSettingsPage /></Suspense>} />
        <Route path="settings/api-keys" element={<Suspense fallback={<PageState kind="loading" title="Loading API keys" />}><ApiKeysPage /></Suspense>} />
        <Route path="settings/security" element={<Suspense fallback={<PageState kind="loading" title="Loading security policy" />}><SecurityPolicyPage /></Suspense>} />
        <Route path="settings/audit" element={<Suspense fallback={<PageState kind="loading" title="Loading audit log" />}><AuditLogPage /></Suspense>} />
        <Route path="*" element={<Navigate to="traces" replace />} />
      </Route>
      <Route path="*" element={<Navigate to="/projects/project-alpha/traces" replace />} />
    </Routes>
  );
}
