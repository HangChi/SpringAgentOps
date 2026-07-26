import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { BrowserRouter, Navigate, Route, Routes, useLocation } from "react-router-dom";

import type { TraceApi } from "../shared/api/trace-api";
import { TraceDetailPage } from "../features/trace-detail/TraceDetailPage";
import { TraceListPage } from "../features/trace-list/TraceListPage";
import { I18nProvider, type Locale, useI18n } from "../shared/i18n/I18nProvider";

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
        <ApplicationHeader />
        <Routes>
          <Route path="/projects/:projectId/traces" element={<TraceListPage api={api} />} />
          <Route path="/projects/:projectId/traces/:traceId" element={<TraceDetailPage api={api} />} />
          <Route path="*" element={<Navigate to="/projects/project-alpha/traces" replace />} />
        </Routes>
      </BrowserRouter>
    </QueryClientProvider>
  );
}

function ApplicationHeader() {
  const { locale, setLocale, t } = useI18n();
  return <>
    <a className="skip-link" href="#main-content">{t("app.skip")}</a>
    <header className="masthead">
      <div className="brand-lockup">
        <div className="brand-mark" aria-hidden="true">
          <span />
          <span />
          <span />
        </div>
        <div>
          <p className="eyebrow">SpringAgentOps</p>
          <p className="product-name">{t("app.product")}</p>
        </div>
      </div>
      <div className="signal-pulse" aria-hidden="true">
        <svg viewBox="0 0 320 34" preserveAspectRatio="none">
          <path className="signal-grid" d="M0 17H320" />
          <path className="signal-path" d="M0 17h46l8-11 10 23 12-17 9 5h48l8-8 11 16 12-8h47l10-14 11 27 12-18 10 5h56" />
        </svg>
      </div>
      <div className="live-indicator"><span aria-hidden="true" />{t("app.surface")}</div>
      <LocaleControl locale={locale} onChange={setLocale} label={t("app.language")} english={t("app.english")} chinese={t("app.chinese")} />
    </header>
  </>;
}

function LocaleControl({ locale, onChange, label, english, chinese }: {
  locale: Locale;
  onChange: (locale: Locale) => void;
  label: string;
  english: string;
  chinese: string;
}) {
  return <div className="locale-control" role="group" aria-label={label}>
    <button type="button" aria-pressed={locale === "en"} onClick={() => onChange("en")}>{english}</button>
    <button type="button" aria-pressed={locale === "zh-CN"} onClick={() => onChange("zh-CN")}>{chinese}</button>
  </div>;
}

function ScrollToTop() {
  const { pathname } = useLocation();
  useEffect(() => {
    window.scrollTo({ top: 0, left: 0 });
  }, [pathname]);
  return null;
}
