import createClient from "openapi-fetch";

import type { components, operations, paths } from "./schema";

export type TraceListResponse = components["schemas"]["TraceListResponse"];
export type TraceListItem = components["schemas"]["TraceListItem"];
export type TraceDetail = components["schemas"]["TraceDetail"];
export type SpanDetail = components["schemas"]["SpanDetail"];
export type ContentResponse = components["schemas"]["ContentResponse"];
export type ContentSlot = "input" | "output" | "stackTrace";
export type TraceListParameters = NonNullable<operations["listTraces"]["parameters"]["query"]>;

export interface TraceApi {
  listTraces(projectId: string, parameters: TraceListParameters, signal: AbortSignal): Promise<TraceListResponse>;
  getTraceDetail(projectId: string, traceId: string, signal: AbortSignal): Promise<TraceDetail>;
  getSpanContent(
    projectId: string,
    traceId: string,
    spanId: string,
    slot: ContentSlot,
    signal: AbortSignal,
  ): Promise<ContentResponse>;
}

export class TraceApiError extends Error {
  constructor(public readonly status: number, public readonly code?: string) {
    super(code ?? `Trace API request failed (${status})`);
  }
}

export function createTraceApi(baseUrl = ""): TraceApi {
  const client = createClient<paths>({ baseUrl });

  return {
    async listTraces(projectId, parameters, signal) {
      const result = await client.GET("/api/v1/projects/{projectId}/traces", {
        params: { path: { projectId }, query: parameters },
        signal,
      });
      return unwrap(result);
    },
    async getTraceDetail(projectId, traceId, signal) {
      const result = await client.GET("/api/v1/projects/{projectId}/traces/{traceId}", {
        params: { path: { projectId, traceId } },
        signal,
      });
      return unwrap(result);
    },
    async getSpanContent(projectId, traceId, spanId, slot, signal) {
      const result = await client.GET(
        "/api/v1/projects/{projectId}/traces/{traceId}/spans/{spanId}/contents/{slot}",
        { params: { path: { projectId, traceId, spanId, slot } }, signal },
      );
      return unwrap(result);
    },
  };
}

function unwrap<T extends { data?: unknown; error?: unknown; response: Response }>(result: T) {
  if (result.data !== undefined) return result.data as NonNullable<T["data"]>;
  const error = result.error as { code?: string } | undefined;
  throw new TraceApiError(result.response.status, error?.code);
}
