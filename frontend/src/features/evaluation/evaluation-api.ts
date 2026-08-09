import createClient from "openapi-fetch";

import type { components, operations, paths } from "../../shared/api/generated/evaluation-schema";
import { ApiProblemError } from "../../shared/api/problem";
import { createDatasetApi } from "../datasets/dataset-api";

export type EvaluationSuite = components["schemas"]["Suite"];
export type EvaluationRun = components["schemas"]["Run"];
export type EvaluationCase = components["schemas"]["CaseResult"];
export type CreateSuite = components["schemas"]["CreateSuite"];
export type SuiteList = components["schemas"]["SuiteList"];
export type RunList = components["schemas"]["RunList"];
export type RunStatus = EvaluationRun["status"];
export type PublishedDatasetVersion = { id: string; datasetId: string; label: string; caseCount: number };

export const evaluationKeys = {
  all: (project: string) => ["projects", project, "evaluation"] as const,
  suites: (project: string, filters: object = {}) => ["projects", project, "evaluation", "suites", filters] as const,
  suite: (project: string, id: string) => ["projects", project, "evaluation", "suite", id] as const,
  runs: (project: string, filters: object = {}) => ["projects", project, "evaluation", "runs", filters] as const,
  run: (project: string, id: string) => ["projects", project, "evaluation", "run", id] as const,
  cases: (project: string, id: string) => ["projects", project, "evaluation", "cases", id] as const,
  publishedVersions: (project: string) => ["projects", project, "evaluation", "published-versions"] as const,
};

export interface EvaluationApi {
  listSuites(project: string, query: string | undefined, cursor: string | undefined, signal: AbortSignal): Promise<SuiteList>;
  getSuite(project: string, id: string, signal: AbortSignal): Promise<EvaluationSuite>;
  createSuite(project: string, command: CreateSuite): Promise<EvaluationSuite>;
  updateSuite(project: string, id: string, command: CreateSuite): Promise<EvaluationSuite>;
  listPublishedVersions(project: string, signal: AbortSignal): Promise<PublishedDatasetVersion[]>;
  listRuns(project: string, filters: { suiteId?: string; status?: RunStatus; cursor?: string }, signal: AbortSignal): Promise<RunList>;
  createRun(project: string, suiteId: string): Promise<EvaluationRun>;
  getRun(project: string, id: string, signal: AbortSignal): Promise<EvaluationRun>;
  listCases(project: string, id: string, signal: AbortSignal): Promise<EvaluationCase[]>;
  cancelRun(project: string, id: string): Promise<EvaluationRun>;
}

export function createEvaluationApi(baseUrl = typeof window === "undefined" ? "" : window.location.origin): EvaluationApi {
  const client = createClient<paths>({ baseUrl });
  const datasets = createDatasetApi(baseUrl);
  return {
    listSuites: async (project, query, cursor, signal) => unwrap(await client.GET("/api/v1/projects/{projectId}/evaluation-suites", { params: { path: { projectId: project }, query: { query, cursor, limit: 50 } }, signal })),
    getSuite: async (project, id, signal) => unwrap(await client.GET("/api/v1/projects/{projectId}/evaluation-suites/{suiteId}", { params: { path: { projectId: project, suiteId: id } }, signal })),
    createSuite: async (project, command) => unwrap(await client.POST("/api/v1/projects/{projectId}/evaluation-suites", { params: { path: { projectId: project } }, body: command })),
    updateSuite: async (project, id, command) => unwrap(await client.PATCH("/api/v1/projects/{projectId}/evaluation-suites/{suiteId}", { params: { path: { projectId: project, suiteId: id } }, body: command })),
    async listPublishedVersions(project, signal) {
      const listed = await datasets.list(project, { status: "ACTIVE", limit: 100 }, signal);
      const versions = await Promise.all(listed.items.map(async (dataset) => ({
        dataset,
        versions: await datasets.versions(project, dataset.id, signal),
      })));
      return versions.flatMap(({ dataset, versions: snapshots }) => snapshots
        .filter((version) => version.state === "PUBLISHED")
        .map((version) => ({ id: version.id, datasetId: dataset.id, label: `${dataset.name} · v${version.number}`, caseCount: version.caseCount })));
    },
    listRuns: async (project, filters, signal) => unwrap(await client.GET("/api/v1/projects/{projectId}/evaluation-runs", { params: { path: { projectId: project }, query: { ...filters, limit: 50 } }, signal })),
    createRun: async (project, suiteId) => unwrap(await client.POST("/api/v1/projects/{projectId}/evaluation-runs", { params: { path: { projectId: project }, header: { "Idempotency-Key": randomId() } }, body: { suiteId } })),
    getRun: async (project, id, signal) => unwrap(await client.GET("/api/v1/projects/{projectId}/evaluation-runs/{runId}", { params: { path: { projectId: project, runId: id } }, signal })),
    async listCases(project, id, signal) {
      return unwrap(await client.GET("/api/v1/projects/{projectId}/evaluation-runs/{runId}/cases", { params: { path: { projectId: project, runId: id } }, signal })).items;
    },
    cancelRun: async (project, id) => unwrap(await client.POST("/api/v1/projects/{projectId}/evaluation-runs/{runId}:cancel", { params: { path: { projectId: project, runId: id } } })),
  };
}

function unwrap<T extends { data?: unknown; error?: unknown; response: Response }>(result: T) {
  if (result.data !== undefined) return result.data as NonNullable<T["data"]>;
  const error = result.error as components["schemas"]["Problem"] | undefined;
  throw new ApiProblemError({ status: result.response.status, code: error?.code ?? "REQUEST_FAILED", message: error?.message ?? "Evaluation request failed", fields: [] });
}

function randomId() {
  return globalThis.crypto?.randomUUID?.() ?? `run-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}
