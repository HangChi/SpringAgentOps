# Project console

The local console opens at `/projects/project-alpha/overview`. Local mode has no sign-in screen: the configured local user is resolved as the Project `OWNER`, while the public `project-alpha` slug remains stable across the UI and ingestion APIs.

The fixed project navigation provides these real, API-backed workflows:

- Overview and Trace investigation
- Dataset creation, draft import/editing, immutable publication, export, copy, and archival
- Evaluation Suite creation/versioning and durable Run progress, cancellation, case results, and Trace links
- Baseline channels and signed Comparison deltas
- Versioned Quality Gates, explicit activation, and per-rule evaluation reasons
- GitHub App readiness, repository bindings, and recent PR checks
- Project and Environment settings
- Managed API Key create, rotate, and revoke operations
- Capture/redaction and retention policies
- Append-only, cursor-paged audit events

Managed API Keys are shown in raw form exactly once after creation or rotation. The browser keeps that value only in dialog state: it is never written to local storage, session storage, or a URL, and subsequent API responses contain metadata only.

Content capture is disabled by default. Enabling capture requires an explicit confirmation and publishes a new immutable policy; fixed-key and RE2 rules redact content before persistence. Audit events expose only a SHA-256 summary digest and have no mutation endpoint.

Every error response should include a request identifier when supplied by the server. Use that identifier with backend logs when troubleshooting authorization, stale versions, or invalid policy expressions.
