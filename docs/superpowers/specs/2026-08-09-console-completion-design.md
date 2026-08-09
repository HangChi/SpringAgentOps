# SpringAgentOps Console Completion Design

**Date:** 2026-08-09  
**Status:** Approved for implementation planning

## 1. Objective

Complete the project-centered SpringAgentOps console beyond the existing Trace list and detail
pages. Every delivered page must use real backend data and support the domain's permitted write
operations. Static placeholder data is not acceptable.

The completed console covers:

- project overview and operational dashboard;
- Dataset and immutable Dataset Version management;
- Evaluation Suite and Evaluation Run management;
- Baseline management and candidate comparisons;
- versioned Quality Gates and gate evaluations;
- GitHub App repository integration and PR-check status;
- Project and Environment settings;
- Project API Key lifecycle;
- capture, redaction, and retention policies; and
- append-only audit-log viewing.

This work preserves the existing bilingual Trace experience, local Quick Start data, and public
`project-alpha` URLs. It does not add OIDC login screens, Organization administration, user
invitations, or a new branch.

## 2. Decisions and Constraints

### 2.1 Delivery strategy

Implement vertical feature slices. Each slice includes its required backend API, OpenAPI contract,
typed frontend client, UI, tests, and documentation before the next slice begins.

Existing domain APIs remain authoritative. Add only the missing list, status, overview, and
security-control-plane APIs. Do not introduce a generic console BFF around APIs that already have
appropriate domain contracts.

### 2.2 Identity and local mode

Local mode remains login-free and supplies a stable local principal with OWNER permissions. All
backend authorization checks still run. Production OIDC behavior remains unchanged and is outside
the scope of this console completion.

The browser must never receive an ingestion key except for the one-time create or rotate response.
It must not place a Project API Key, GitHub secret, private key, or token in local storage, session
storage, logs, traces, metrics, or error details.

### 2.3 Project identity

Public URLs and business resources use a stable, human-readable Project slug such as
`project-alpha`. The security control plane continues to use an internal UUID.

Add a unique `project_slug` mapping to the security Project record. A resolver converts the public
slug to the internal UUID at the control-plane boundary. Trace, Dataset, Evaluation, Baseline,
Quality Gate, and GitHub resource records retain the public slug so existing local data remains
reachable.

Local startup idempotently ensures that the configured slug has:

- a security Project record;
- a local OWNER membership;
- the configured default Environment; and
- a default capture policy that keeps content capture disabled.

## 3. Information Architecture

### 3.1 Application shell

Introduce a shared `ProjectShell`. Desktop uses a fixed project navigation rail; mobile uses a
collapsible drawer. The header retains SpringAgentOps branding, project context, runtime status,
and the English/Chinese locale control.

Move the existing Trace routes under the shell without changing their query, waterfall, tree,
content, or URL-state behavior.

### 3.2 Routes

```text
/projects/:projectSlug/overview
/projects/:projectSlug/traces
/projects/:projectSlug/traces/:traceId

/projects/:projectSlug/datasets
/projects/:projectSlug/datasets/:datasetId

/projects/:projectSlug/evaluation/suites
/projects/:projectSlug/evaluation/suites/:suiteId
/projects/:projectSlug/evaluation/runs
/projects/:projectSlug/evaluation/runs/:runId
/projects/:projectSlug/evaluation/comparisons
/projects/:projectSlug/evaluation/comparisons/:comparisonId
/projects/:projectSlug/evaluation/quality-gates
/projects/:projectSlug/evaluation/quality-gates/:gateId

/projects/:projectSlug/integrations/github

/projects/:projectSlug/settings/project
/projects/:projectSlug/settings/api-keys
/projects/:projectSlug/settings/security
/projects/:projectSlug/settings/audit
```

The navigation groups are:

- **Overview**
- **Observability:** Traces
- **Evaluation:** Datasets, Suites, Runs, Comparisons, Quality Gates
- **Integrations:** GitHub
- **Governance:** Project Settings, API Keys, Security Policy, Audit Log

## 4. Functional Design

### 4.1 Project overview

The overview shows the last 24 hours of Trace count, success rate, average duration, Token usage,
and estimated cost. It also shows recent Evaluation Runs, current Baselines, active Quality Gates,
and GitHub binding status. Quick actions link to failed Traces and the primary creation workflows.

Add `GET /api/v1/projects/{projectSlug}/overview`. This endpoint performs bounded aggregate queries
and returns a purpose-built read model. It must not trigger an unbounded frontend fan-out or expose
secret configuration.

### 4.2 Datasets

The Dataset list supports search, status filters, create, copy, and archive. Dataset detail supports
metadata changes, version history, draft Test Case editing, JSONL import/export, and publishing.
Published versions are immutable. Destructive or irreversible actions require explicit
confirmation, and validation failures identify their relevant fields or cases.

### 4.3 Evaluation Suites and Runs

Suite forms select a published Dataset Version, Agent Endpoint, and evaluator definitions. Users
can create and update Suites.

Run pages support create, list, cancel, and detail. An active Run detail polls while mounted and
stops polling when the Run reaches a terminal state or the route unmounts. It shows progress,
success rate, score, average and P95 latency, average Tokens, average cost, per-Case results,
failure reasons, and Trace links.

### 4.4 Baselines and comparisons

Users can set or replace a Suite Baseline for a named channel. The comparison area supports a
history list, candidate Comparison creation, and Comparison detail. Detail emphasizes deltas and
classifies metrics and cases as Improved, Regressed, Unchanged, or Not Comparable.

Add the missing bounded Comparison list operation while retaining the existing create and detail
contracts.

### 4.5 Quality Gates

The Quality Gate area supports list, create, edit-as-new-version, version detail, activation, and
evaluation. Forms expose the existing success-rate, score, cost, latency, coverage, and regressed
Case rule types. Detail shows the active version, version history, and recent evaluation decisions.

Add bounded list and history operations; do not overload the existing single-resource endpoints.

### 4.6 GitHub integration

The GitHub page shows App configuration readiness, known Installation metadata, repository
bindings, and recent PR-check executions. Users can bind, update, and unbind a repository and
select its Suite, Baseline channel, and Quality Gate.

Add read-only status, Installation, binding-list, and recent-check queries required by the page.
Private keys, webhook secrets, and Installation tokens remain server-side and are represented only
by non-sensitive readiness states.

### 4.7 Project settings

Project settings show the project name, slug, state, and Environments. OWNER users can rename or
archive the Project and create, rename, or archive Environments. An archived Project remains
readable according to retention policy but rejects new writes. Project restoration is not part of
this scope because the current domain does not define it.

### 4.8 API Keys

The API Key page lists label, prefix, creation time, expiry, last-use time, scheduled revocation,
and status. OWNER users can create, rotate with a bounded overlap, and revoke keys.

Raw key material appears only in the immediate create or rotate response and only in an in-memory
dialog. Closing the dialog clears the value. The page explicitly warns that it cannot be recovered.

The environment-provided Quick Start key continues to work. Database-managed keys also authenticate
ingestion and resolve their internal Project UUID back to the public slug before a Trace is stored.

### 4.9 Security policy and retention

The security page manages:

- the content-capture switch;
- fixed sensitive-field names;
- safe regular-expression redaction rules;
- immutable policy version history;
- Trace, content, and GitHub-delivery retention periods; and
- recent retention-run summaries.

Capture remains disabled by default. In local mode, explicitly publishing an enabled policy makes
the real policy effective; local configuration must not permanently override it with a hard-coded
`NOT_CAPTURED` policy.

### 4.10 Audit log

Add a read-only, cursor-paginated audit query port and endpoint. The page filters by time, actor,
action, and target. Responses contain stable safety summaries rather than raw before/after values.
No update or delete endpoint exists.

## 5. Backend Architecture

Add a forward-only database migration for the Project slug and any indexes needed by bounded list
queries. Existing records and Quick Start volumes must remain usable.

New control-plane controllers resolve `projectSlug` once and pass an authenticated
`ProjectPrincipal` plus internal UUID to application services. Authorization remains in services;
frontend visibility is never treated as authorization.

The ingestion authenticator becomes a safe composition of:

1. the environment-provided Quick Start key, scoped to the configured slug; and
2. hashed database-managed keys, mapped from their internal UUID to the public slug.

The overview read model has its own bounded query service. Domain write operations continue through
Dataset, Evaluation, Baseline, Quality Gate, GitHub, and Security application services so their
state transitions and audits remain authoritative.

All new APIs use Problem Details, stable error codes, request IDs, explicit Project scoping, and
bounded pagination.

## 6. Frontend Architecture

Use the existing React, React Router, TanStack Query, and OpenAPI tooling. Do not add a component
framework solely for this work.

```text
src/app/                 shell, routes, project context
src/features/overview/
src/features/datasets/
src/features/evaluation/
src/features/comparisons/
src/features/quality-gates/
src/features/github/
src/features/settings/
src/shared/api/          generated schemas and small domain clients
src/shared/ui/           tables, pagination, dialogs, fields, states, notices
```

Generate types independently from each domain OpenAPI document. Route-level code splitting keeps
the initial Trace experience small. Query keys begin with the Project slug, and successful
mutations invalidate only affected feature queries.

All new copy has matching English and Simplified Chinese entries. Forms have associated labels,
keyboard operation, visible focus, accessible errors, and no color-only status communication.

## 7. State and Error Handling

- Loading, empty, access-denied, unavailable, and retry states are explicit.
- Problem Details field errors map to their relevant controls.
- `409` conflicts prompt the user to reload current state before retrying.
- `401` and `403` distinguish unauthenticated and insufficient-permission outcomes.
- Mutation controls prevent duplicate submission.
- Irreversible actions use a targeted confirmation dialog.
- Active Evaluation polling stops on terminal state or component unmount.
- Filters and pagination that users may share are stored in the URL.
- One-time secrets stay only in component memory and are cleared when dismissed.

## 8. Verification

Implementation follows test-driven development.

Backend coverage includes:

- Project slug resolution and local bootstrap idempotency;
- cross-Project denial and archived-Project write denial;
- API Key list, create, rotate, revoke, show-once, and ingestion authentication;
- capture-policy publication and actual local enforcement;
- audit pagination and secret-free responses;
- bounded overview/list queries; and
- controller/OpenAPI contract agreement.

Frontend coverage includes:

- domain API clients and Problem Details mapping;
- form validation and mutation state;
- list, detail, empty, loading, and error states;
- run polling lifecycle;
- one-time API Key handling; and
- bilingual navigation and pages.

Playwright covers the primary workflow:

```text
create Dataset
-> edit and publish Dataset Version
-> create Evaluation Suite
-> start and inspect Evaluation Run
-> set Baseline
-> create Comparison
-> configure and evaluate Quality Gate
-> bind GitHub repository
```

Security checks verify that secrets never enter browser storage or rendered historical state, audit
records cannot be changed, and cross-Project requests fail. Existing Trace desktop/mobile visual
regressions remain in place; add snapshots and accessibility checks for the shell, overview, and
critical detail pages.

## 9. Delivery Order

1. Project slug migration, local bootstrap, shared Project resolver, and application shell.
2. Overview read model and Dashboard.
3. Dataset list/detail/version workflow.
4. Evaluation Suite and Run workflow.
5. Baseline and Comparison workflow.
6. Quality Gate workflow.
7. GitHub integration workflow.
8. Project/Environment, API Key, security policy, retention, and audit workflow.
9. Cross-feature Playwright flow, visual regression, accessibility, bundle, and documentation
   verification.

Each slice must have passing focused tests before the next slice begins. Final completion requires
the full backend and frontend suites, generated-contract checks, production build, bundle-size
check, and end-to-end workflow to pass.
