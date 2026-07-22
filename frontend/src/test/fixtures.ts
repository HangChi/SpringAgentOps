export const traceOne = {
  traceId: "4bf92f3577b34da6a3ce929d0e0e4736",
  startedAt: "2026-07-20T10:00:00Z",
  serviceName: "checkout-service",
  environment: "production",
  agent: "checkout-agent",
  status: "ERROR",
  durationMs: 5_000,
  tokenCount: 1_248,
  estimatedCost: 0.0421,
  estimatedCostStatus: "ESTIMATED",
};

export const traceTwo = {
  ...traceOne,
  traceId: "5bf92f3577b34da6a3ce929d0e0e4736",
  startedAt: "2026-07-20T09:30:00Z",
  serviceName: "billing-service",
  agent: "refund-agent",
  status: "OK",
  durationMs: 1_240,
};

export const traceDetail = {
  trace: traceOne,
  rootSpanId: "00f067aa0ba902b7",
  completion: "COMPLETE",
  spans: [
    {
      spanId: "00f067aa0ba902b7",
      parentSpanId: null,
      relation: "ROOT",
      type: "AGENT",
      kind: "INTERNAL",
      name: "Checkout agent",
      startedAt: "2026-07-20T10:00:00Z",
      endedAt: "2026-07-20T10:00:05Z",
      status: { code: "ERROR" },
      attributes: { "gen_ai.agent.name": "checkout-agent" },
      events: [],
      links: [],
      contentAvailability: { input: "NOT_CAPTURED", output: "AVAILABLE", stackTrace: "NOT_CAPTURED" },
    },
    {
      spanId: "b7ad6b7169203331",
      parentSpanId: "00f067aa0ba902b7",
      relation: "CHILD",
      type: "MODEL",
      kind: "CLIENT",
      name: "Generate answer",
      startedAt: "2026-07-20T10:00:00.500Z",
      endedAt: "2026-07-20T10:00:03Z",
      status: { code: "OK" },
      attributes: { "gen_ai.request.model": "gpt-5", "gen_ai.usage.input_tokens": 1000 },
      events: [],
      links: [],
      contentAvailability: { input: "AVAILABLE", output: "CAPTURED_EMPTY", stackTrace: "NOT_CAPTURED" },
    },
    {
      spanId: "3c2f159ae72e4f10",
      parentSpanId: "ffffffffffffffff",
      relation: "ORPHAN",
      type: "TOOL",
      kind: "INTERNAL",
      name: "inventory.lookup",
      startedAt: "2026-07-20T10:00:03.250Z",
      endedAt: "2026-07-20T10:00:04.500Z",
      status: { code: "ERROR" },
      attributes: { "gen_ai.tool.name": "inventory.lookup" },
      events: [],
      links: [],
      contentAvailability: { input: "EXPIRED", output: "DELETED", stackTrace: "AVAILABLE" },
    },
  ],
};

export function tracePage(items = [traceOne], nextCursor: string | null = null) {
  return {
    items,
    nextCursor,
    queryWindow: { from: "2026-07-19T10:00:00Z", to: "2026-07-20T10:00:00Z" },
  };
}
