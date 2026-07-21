# ChatModel Observation Optional Metadata Refactor Design

**Date:** 2026-07-21
**Feature:** `002-spring-boot-starter`
**Task:** T022 REFACTOR
**Status:** Approved through the preceding T021 review and the user's request to complete T022

## Goal

Keep completed ChatModel observations schema-valid when optional Spring AI
response metadata is absent, while making the framework-neutral core boundary
an executable architectural invariant.

## Design

`ChatModelObservationHandler` remains the only Spring AI-aware component. It
always maps the required MODEL attributes and adds response model and token
attributes only when their public Spring AI accessors return meaningful
values. In Spring AI 1.1.7, an absent response model is exposed as an empty
string, so both null and blank optional strings are omitted. The adapter does
not use reflection and does not insert absent values into the core record.

`CompletedSpanRecord` keeps its strict immutable attribute copy. Relaxing the
record to accept null attribute values would permit payloads that violate the
001 AttributeValue contract and would move framework compatibility concerns
into core.

An integration test drives a real `ChatModelObservationContext` with response
metadata whose optional model and individual usage values are absent. It requires one emitted,
001 Schema-valid MODEL Span with the required request fields present and the
optional response/token fields omitted. A core contract test reflects over the
public cross-module boundary and rejects Spring AI types in constructors,
methods, and record components.

## Scope

- Include missing response model and individual usage metadata values.
- Include absent individual token values through the same null-safe mapper.
- Preserve `NOT_CAPTURED` content and the approved attribute whitelist.
- Exclude Tool observations, error mapping, telemetry failure isolation,
  streaming, and trace-context extraction; those remain later slices.

## Verification

- Observe the optional-metadata integration test fail before production edits.
- Make the focused Spring AI tests pass with the minimal handler refactor.
- Run the full Maven reactor and Python contract validation.
