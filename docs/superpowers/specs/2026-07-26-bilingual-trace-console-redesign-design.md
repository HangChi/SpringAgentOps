# Bilingual Trace Console Redesign

## Goal

Turn the Trace Console into a bilingual investigation workspace that feels specific to AI telemetry work,
while preserving its current privacy, accessibility, URL, API, and keyboard-navigation behavior.

## Product focus

- Audience: Spring AI developers investigating failed or slow Agent executions.
- Primary job: find a trace, follow its causal timeline, and inspect the selected span.
- Languages: English and Simplified Chinese.
- Locale behavior: read a saved preference first, otherwise follow the browser language; persist only an
  explicit user choice.

## Visual direction

The interface uses a **signal workbench** direction instead of the existing dark hero and rectangular
dashboard treatment.

| Token | Value | Purpose |
| --- | --- | --- |
| Canvas | `#f4f7fb` | Cool calibration surface |
| Ink | `#15213b` | Primary text and navigation |
| Signal violet | `#625bf6` | Trace selection and primary action |
| Telemetry cyan | `#16a6b6` | Healthy activity and focus |
| Warning amber | `#e9a23b` | Diagnostics and cost |
| Fault rose | `#e25d71` | Errors |

Instrument Sans remains the display and body face to avoid a new runtime dependency. IBM Plex Mono is
reserved for IDs, timestamps, metrics, and signal labels.

The signature element is a compact telemetry pulse line in the masthead. A faint measurement grid repeats
through investigation surfaces, connecting the visual language to timelines rather than generic SaaS cards.

## Layout

```text
┌──────────────────────────────────────────────────────────────────┐
│ Brand + pulse                 project context    EN / 中文       │
├──────────────────────────────────────────────────────────────────┤
│ Page title and plain-language guidance          time window      │
├──────────────────────────────────────────────────────────────────┤
│ Filter workbench: compact responsive controls                    │
├──────────────────────────────────────────────────────────────────┤
│ Trace results / execution timeline                inspector      │
└──────────────────────────────────────────────────────────────────┘
```

Desktop keeps the existing wide investigation canvas. Mobile collapses the filter grid and continues to
open the span inspector as a full-height sheet. Rounded surfaces, quieter shadows, sentence-case labels,
and stronger spacing replace the current dense uppercase treatment.

## Internationalization

A dependency-free React context owns:

- `Locale` (`en` or `zh-CN`);
- the flat, typed message catalog;
- placeholder interpolation;
- localized date and number formatting;
- browser detection and explicit preference persistence;
- document `lang` synchronization.

Machine values, API requests, URL parameters, trace IDs, span types, status codes, and content availability
states remain unchanged. Only user-facing copy and accessibility labels are translated.

## Interaction and accessibility

- The language control is a two-button segmented control with an explicit group label.
- Visible keyboard focus remains high contrast.
- Skip links, landmarks, tree semantics, timeline synchronization, and arrow-key navigation remain intact.
- Reduced-motion rules disable the pulse animation and existing transitions.
- Content still loads only after an explicit action, and copying still requires a second confirmation.

## Scope

This redesign covers the masthead, trace list, trace detail, error, empty, loading, and captured-content
states. It does not add new routes, backend fields, product areas, themes, or third-party i18n dependencies.
