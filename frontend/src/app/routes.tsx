import { Navigate, Route, Routes } from "react-router-dom";

import { TraceDetailPage } from "../features/trace-detail/TraceDetailPage";
import { TraceListPage } from "../features/trace-list/TraceListPage";
import type { TraceApi } from "../shared/api/trace-api";
import { ProjectShell } from "./ProjectShell";

export function AppRoutes({ api }: { api: TraceApi }) {
  return (
    <Routes>
      <Route path="/projects/:projectId" element={<ProjectShell />}>
        <Route path="traces" element={<TraceListPage api={api} />} />
        <Route path="traces/:traceId" element={<TraceDetailPage api={api} />} />
        <Route path="*" element={<Navigate to="traces" replace />} />
      </Route>
      <Route path="*" element={<Navigate to="/projects/project-alpha/traces" replace />} />
    </Routes>
  );
}
