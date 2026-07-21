# Starter Lifecycle and Complete Auto-configuration Design

## Goal

Complete feature 002 tasks T080-T082 by turning the existing queue, batch
assembler, retry worker, Spring AI observation handlers, and public extension
points into one safely managed Starter runtime. The runtime must drain only for
a configured bounded period during shutdown, respect user-provided extension
beans, validate the full configuration contract, and keep the Project API Key
out of diagnostics and redirects.

## Scope

This slice includes:

- a framework-neutral HTTP `TraceTransport` implementation;
- a single-worker lifecycle that schedules export, performs a bounded shutdown
  flush, drops remaining queue entries on timeout, and closes idempotently;
- complete Starter configuration properties and validation;
- default beans for `ContentRedactor`, `TraceTransport`, and
  `TelemetryIdGenerator`, each with user-bean back-off;
- complete assembly of queue, serializer, assembler, worker, lifecycle, and
  Spring AI ChatModel/Tool observation handlers;
- configuration metadata for every property added by this slice;
- security tests for HTTPS, redirect refusal, and API Key non-disclosure.

This slice does not add disk persistence, dynamic API Key rotation, proxy
configuration, Spring AI 2.x support, Actuator endpoints, or compatibility and
performance work reserved for T090-T093.

## Architecture

The core module owns two framework-neutral internal components:

1. `HttpTraceTransport` sends an immutable `ExportRequest` with the JDK HTTP
   client. It uses `HttpClient.Redirect.NEVER`, validates TLS through the JDK
   defaults, and adds the API Key only when building the outbound request.
2. `TelemetryRuntime` owns exactly one worker thread. It exports on the
   configured interval while running. Closing first closes the queue to new
   producers, then gives the worker at most `shutdown-timeout` to drain, and
   finally discards any remaining records and stops. Repeated close calls do
   nothing after the first transition.

The Starter remains the composition root. It validates bound properties before
creating the runtime, supplies default extension beans only when the application
does not provide an equivalent bean, and wires all internal collaborators. The
Spring AI module is added as a Starter dependency so the configured ChatModel
and Tool observation handlers are automatically available to the application's
Micrometer observation registry.

## Configuration and Validation

The existing approved configuration contract is implemented in full:

- `endpoint`, `api-key`, `environment`, and a resolvable `service-name` are
  required when enabled;
- `service-name` falls back to `spring.application.name`;
- batch, interval, retry, queue, and shutdown values use their approved ranges;
- API keys must contain 16-512 characters;
- endpoint user-info is rejected;
- when `environment` equals `production`, ignoring case, non-loopback endpoints
  must use HTTPS;
- loopback HTTP is permitted outside production for local development and tests;
- redirect following is never enabled;
- redaction rules continue to compile at startup.

Validation failures expose only an approved code and property name. They never
include the rejected value, API Key, endpoint, or a nested exception message
that could contain one. `SpringAgentOpsProperties` continues to avoid generated
value-based `toString`, `equals`, and `hashCode` methods.

## Lifecycle and Data Flow

When enabled, completed ChatModel and Tool observations are converted to
immutable, redacted records and offered to the bounded queue. The runtime's sole
worker periodically asks `BatchExportWorker` to export batches until the queue
is empty for that cycle. All serialization, compression, retry sleeping, DNS,
and HTTP work remains off the observation thread.

Shutdown is a one-way `RUNNING -> DRAINING -> STOPPED` transition. Entering
`DRAINING` prevents new records from entering the queue. The worker attempts to
finish queued records until the timeout expires. Any entries still present at
the deadline are removed and counted with the fixed diagnostic reason
`SHUTDOWN_TIMEOUT`; no record data becomes a metric tag. A zero timeout performs
no blocking flush. Interrupted shutdown preserves the interrupt flag and moves
to the same safe terminal state.

## Error Handling and Security

Runtime mapping, serialization, scheduling, and transport failures do not
escape into host business calls. HTTP responses retain the existing terminal
and retry classifications. Redirect responses are terminal because the client
does not follow them, preventing credential forwarding to another origin.

The default transport stores the API Key in a dedicated holder without a
value-revealing string representation. Logs, exception messages, bean names,
thread names, metrics, condition reports, and configuration metadata contain no
secret. Tests use a distinctive canary and scan failures and observable
diagnostics for it.

## Testing Strategy

Implementation follows three vertical RED-GREEN cycles:

- T080: real queue records plus a controllable transport prove normal drain,
  timeout-bounded shutdown, timeout drop metrics, and idempotent close.
- T081: `ApplicationContextRunner` proves defaults exist, custom redactor,
  transport, and ID generator beans each replace only their default, and the
  assembled runtime uses those beans.
- T082: configuration tests prove required/range failures, production HTTPS,
  loopback development HTTP, forbidden endpoint user-info, redirect refusal,
  TLS defaults, metadata completeness, and API Key non-disclosure.

A final enabled-context integration test proves the Starter assembles one
working runtime and both Spring AI observation handlers. The focused module
tests run after each slice, followed by the entire Maven reactor.

## Compatibility

No new public extension interface is introduced. `ContentRedactor`,
`TraceTransport`, and `TelemetryIdGenerator` keep their approved signatures.
New runtime, HTTP, validation, and assembly types are internal implementation
details. The promised auto-configuration class name remains unchanged.
