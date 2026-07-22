import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { BrowserRouter, Navigate, Route, Routes, useLocation } from "react-router-dom";

import type { TraceApi } from "../shared/api/trace-api";
import { TraceDetailPage } from "../features/trace-detail/TraceDetailPage";
import { TraceListPage } from "../features/trace-list/TraceListPage";

export function App({ api }: { api: TraceApi }) {
  const [queryClient] = useState(() => new QueryClient({
    defaultOptions: {
      queries: { retry: false, staleTime: 0, gcTime: 0 },
    },
  }));

  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <ScrollToTop />
        <a className="skip-link" href="#main-content">Skip to trace data</a>
        <header className="masthead">
          <div className="brand-mark" aria-hidden="true"><span /><span /><span /></div>
          <div>
            <p className="eyebrow">SpringAgentOps</p>
            <p className="product-name">Trace signal console</p>
          </div>
          <div className="live-indicator"><span aria-hidden="true" /> Query surface</div>
        </header>
        <Routes>
          <Route path="/projects/:projectId/traces" element={<TraceListPage api={api} />} />
          <Route path="/projects/:projectId/traces/:traceId" element={<TraceDetailPage api={api} />} />
          <Route path="*" element={<Navigate to="/projects/project-alpha/traces" replace />} />
        </Routes>
      </BrowserRouter>
    </QueryClientProvider>
  );
}

function ScrollToTop() {
  const { pathname } = useLocation();
  useEffect(() => window.scrollTo({ top: 0, left: 0 }), [pathname]);
  return null;
}
