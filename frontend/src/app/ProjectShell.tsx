import { useState } from "react";
import { NavLink, Outlet } from "react-router-dom";

import { type Locale, useI18n } from "../shared/i18n/I18nProvider";
import { ProjectProvider, useProject } from "./project-context";

export function ProjectShell() {
  return (
    <ProjectProvider>
      <ProjectConsole />
    </ProjectProvider>
  );
}

function ProjectConsole() {
  const { projectSlug } = useProject();
  const { locale, setLocale, t } = useI18n();
  const [navigationOpen, setNavigationOpen] = useState(false);

  return (
    <div className="console-frame">
      <a className="skip-link" href="#main-content">{t("app.skip")}</a>
      <header className="masthead">
        <button
          className="navigation-toggle"
          type="button"
          aria-label={t(navigationOpen ? "nav.close" : "nav.menu")}
          aria-expanded={navigationOpen}
          aria-controls="project-navigation"
          onClick={() => setNavigationOpen((open) => !open)}
        >
          <span /><span /><span />
        </button>
        <Brand />
        <SignalPulse />
        <div className="live-indicator"><span aria-hidden="true" />{t("app.surface")}</div>
        <LocaleControl
          locale={locale}
          onChange={setLocale}
          label={t("app.language")}
          english={t("app.english")}
          chinese={t("app.chinese")}
        />
      </header>
      <div className="console-body">
        <aside
          id="project-navigation"
          className={`project-rail${navigationOpen ? " project-rail-open" : ""}`}
        >
          <div className="rail-project">
            <span className="rail-project-label">{t("nav.project")}</span>
            <strong className="mono">{projectSlug}</strong>
          </div>
          <nav aria-label={t("nav.label")} onClick={() => setNavigationOpen(false)}>
            <NavGroup label={t("nav.overview")} links={[
              [t("nav.overview"), `/projects/${projectSlug}/overview`],
            ]} />
            <NavGroup label={t("nav.observability")} links={[
              [t("nav.traces"), `/projects/${projectSlug}/traces`],
            ]} />
            <NavGroup label={t("nav.evaluation")} links={[
              [t("nav.datasets"), `/projects/${projectSlug}/datasets`],
              [t("nav.suites"), `/projects/${projectSlug}/evaluation/suites`],
              [t("nav.runs"), `/projects/${projectSlug}/evaluation/runs`],
              [t("nav.comparisons"), `/projects/${projectSlug}/evaluation/comparisons`],
              [t("nav.qualityGates"), `/projects/${projectSlug}/evaluation/quality-gates`],
            ]} />
            <NavGroup label={t("nav.integrations")} links={[
              [t("nav.github"), `/projects/${projectSlug}/integrations/github`],
            ]} />
            <NavGroup label={t("nav.governance")} links={[
              [t("nav.projectSettings"), `/projects/${projectSlug}/settings/project`],
              [t("nav.apiKeys"), `/projects/${projectSlug}/settings/api-keys`],
              [t("nav.securityPolicy"), `/projects/${projectSlug}/settings/security`],
              [t("nav.audit"), `/projects/${projectSlug}/settings/audit`],
            ]} />
          </nav>
        </aside>
        {navigationOpen ? (
          <button
            className="rail-scrim"
            type="button"
            aria-label={t("nav.close")}
            onClick={() => setNavigationOpen(false)}
          />
        ) : null}
        <div className="console-content"><Outlet /></div>
      </div>
    </div>
  );
}

function NavGroup({ label, links }: { label: string; links: Array<[string, string]> }) {
  return (
    <section className="rail-group" aria-label={label}>
      <p>{label}</p>
      {links.map(([name, to]) => (
        <NavLink key={to} to={to} className={({ isActive }) => isActive ? "rail-link active" : "rail-link"}>
          <span className="rail-signal" aria-hidden="true" />
          {name}
        </NavLink>
      ))}
    </section>
  );
}

function Brand() {
  const { t } = useI18n();
  return (
    <div className="brand-lockup">
      <div className="brand-mark" aria-hidden="true"><span /><span /><span /></div>
      <div><p className="eyebrow">SpringAgentOps</p><p className="product-name">{t("app.product")}</p></div>
    </div>
  );
}

function SignalPulse() {
  return (
    <div className="signal-pulse" aria-hidden="true">
      <svg viewBox="0 0 320 34" preserveAspectRatio="none">
        <path className="signal-grid" d="M0 17H320" />
        <path className="signal-path" d="M0 17h46l8-11 10 23 12-17 9 5h48l8-8 11 16 12-8h47l10-14 11 27 12-18 10 5h56" />
      </svg>
    </div>
  );
}

function LocaleControl({ locale, onChange, label, english, chinese }: {
  locale: Locale;
  onChange: (locale: Locale) => void;
  label: string;
  english: string;
  chinese: string;
}) {
  return (
    <div className="locale-control" role="group" aria-label={label}>
      <button type="button" aria-pressed={locale === "en"} onClick={() => onChange("en")}>{english}</button>
      <button type="button" aria-pressed={locale === "zh-CN"} onClick={() => onChange("zh-CN")}>{chinese}</button>
    </div>
  );
}
