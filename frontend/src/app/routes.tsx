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

export function AppRoutes({ api }: { api: TraceApi }) {
  return (
    <Routes>
      <Route path="/projects/:projectId" element={<ProjectShell />}>
        <Route path="overview" element={<Suspense fallback={<PageState kind="loading" title="Loading project overview" />}><OverviewPage /></Suspense>} />
        <Route path="traces" element={<TraceListPage api={api} />} />
        <Route path="traces/:traceId" element={<TraceDetailPage api={api} />} />
        <Route path="datasets" element={<Suspense fallback={<PageState kind="loading" title="Loading datasets" />}><DatasetListPage /></Suspense>} />
        <Route path="datasets/:datasetId" element={<Suspense fallback={<PageState kind="loading" title="Loading dataset" />}><DatasetDetailPage /></Suspense>} />
        <Route path="*" element={<Navigate to="traces" replace />} />
      </Route>
      <Route path="*" element={<Navigate to="/projects/project-alpha/traces" replace />} />
    </Routes>
  );
}
