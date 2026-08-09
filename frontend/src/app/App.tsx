import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { BrowserRouter, useLocation } from "react-router-dom";

import type { TraceApi } from "../shared/api/trace-api";
import { I18nProvider } from "../shared/i18n/I18nProvider";
import { AppRoutes } from "./routes";

export function App({ api }: { api: TraceApi }) {
  return (
    <I18nProvider>
      <AppProviders api={api} />
    </I18nProvider>
  );
}

function AppProviders({ api }: { api: TraceApi }) {
  const [queryClient] = useState(() => new QueryClient({
    defaultOptions: {
      queries: { retry: false, staleTime: 0, gcTime: 0 },
    },
  }));

  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <ScrollToTop />
        <AppRoutes api={api} />
      </BrowserRouter>
    </QueryClientProvider>
  );
}

function ScrollToTop() {
  const { pathname } = useLocation();
  useEffect(() => {
    window.scrollTo({ top: 0, left: 0 });
  }, [pathname]);
  return null;
}
