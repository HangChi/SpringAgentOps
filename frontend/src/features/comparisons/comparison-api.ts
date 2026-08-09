import createClient from "openapi-fetch";
import type { components, paths } from "../../shared/api/generated/comparison-schema";
import { ApiProblemError } from "../../shared/api/problem";

export type Comparison = components["schemas"]["Comparison"];
export type ComparisonPage = components["schemas"]["ComparisonPage"];
export type Baseline = components["schemas"]["Baseline"];

export interface ComparisonApi {
  list(project: string, cursor: string | undefined, signal: AbortSignal): Promise<ComparisonPage>;
  get(project: string, id: string, signal: AbortSignal): Promise<Comparison>;
  getBaseline(project: string, suiteId: string, channel: string, signal: AbortSignal): Promise<Baseline | null>;
  setBaseline(project: string, suiteId: string, channel: string, runId: string, expectedVersion: number): Promise<Baseline>;
  compare(project: string, suiteId: string, channel: string, candidateRunId: string): Promise<Comparison>;
}

export const comparisonKeys = { all: (project: string) => ["projects", project, "comparisons"] as const, detail: (project: string, id: string) => ["projects", project, "comparison", id] as const };

export function createComparisonApi(baseUrl = typeof window === "undefined" ? "" : window.location.origin): ComparisonApi {
  const client = createClient<paths>({ baseUrl });
  return {
    list: async (project, cursor, signal) => unwrap(await client.GET("/api/v1/projects/{projectId}/evaluation-comparisons", { params: { path: { projectId: project }, query: { limit: 50, cursor } }, signal })),
    get: async (project, id, signal) => unwrap(await client.GET("/api/v1/projects/{projectId}/evaluation-comparisons/{comparisonId}", { params: { path: { projectId: project, comparisonId: id } }, signal })),
    async getBaseline(project, suiteId, channel, signal) {
      const result = await client.GET("/api/v1/projects/{projectId}/evaluation-suites/{suiteId}/baselines/{channel}", { params: { path: { projectId: project, suiteId, channel } }, signal });
      if (result.response.status === 404) return null;
      return unwrap(result);
    },
    setBaseline: async (project, suiteId, channel, runId, expectedVersion) => unwrap(await client.PUT("/api/v1/projects/{projectId}/evaluation-suites/{suiteId}/baselines/{channel}", { params: { path: { projectId: project, suiteId, channel } }, body: { runId, expectedVersion } })),
    compare: async (project, suiteId, channel, candidateRunId) => unwrap(await client.POST("/api/v1/projects/{projectId}/evaluation-comparisons", { params: { path: { projectId: project }, header: { "Idempotency-Key": crypto.randomUUID() } }, body: { suiteId, channel, candidateRunId } })),
  };
}

function unwrap<T extends { data?: unknown; error?: unknown; response: Response }>(result: T) {
  if (result.data !== undefined) return result.data as NonNullable<T["data"]>;
  const error = result.error as components["schemas"]["Problem"] | undefined;
  throw new ApiProblemError({ status: result.response.status, code: error?.code ?? "REQUEST_FAILED", message: error?.message ?? "Comparison request failed", fields: [] });
}
