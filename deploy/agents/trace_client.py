from __future__ import annotations

import json
import os
import secrets
import urllib.request
from datetime import datetime, timedelta, timezone


def timestamp(value: datetime) -> str:
    return value.isoformat(timespec="milliseconds").replace("+00:00", "Z")


def model_trace(provider: str, model: str) -> tuple[str, dict]:
    ended = datetime.now(timezone.utc)
    started = ended - timedelta(seconds=1)
    trace_id = secrets.token_hex(16)
    span_id = secrets.token_hex(8)
    return trace_id, {
        "schemaVersion": "1.0.0",
        "sentAt": timestamp(ended),
        "source": {
            "name": "springagentops-quickstart-agent",
            "version": "0.0.1",
            "language": "python",
            "semanticConventionVersion": "gen-ai-development-2026-07-20",
        },
        "resource": {
            "serviceName": "quickstart-agent",
            "environment": "development",
            "attributes": {},
        },
        "traces": [
            {
                "traceId": trace_id,
                "rootSpanId": span_id,
                "startedAt": timestamp(started),
                "endedAt": timestamp(ended),
                "status": {"code": "OK"},
                "completion": "COMPLETE",
                "attributes": {"springagentops.agent.version": "quickstart-v1"},
                "estimatedCost": {
                    "status": "UNAVAILABLE",
                    "reason": "PRICE_NOT_CONFIGURED",
                },
                "spans": [
                    {
                        "spanId": span_id,
                        "traceFlags": "01",
                        "type": "MODEL",
                        "kind": "CLIENT",
                        "name": f"chat {model}",
                        "startedAt": timestamp(started),
                        "endedAt": timestamp(ended),
                        "status": {"code": "OK"},
                        "attributes": {
                            "gen_ai.operation.name": "chat",
                            "gen_ai.provider.name": provider,
                            "gen_ai.request.model": model,
                        },
                        "events": [],
                        "links": [],
                        "input": {"state": "NOT_CAPTURED"},
                        "output": {"state": "NOT_CAPTURED"},
                    }
                ],
            }
        ],
    }


def request_json(url: str, payload: dict | None = None, headers: dict | None = None) -> dict:
    body = None if payload is None else json.dumps(payload).encode()
    request = urllib.request.Request(url, data=body, headers=headers or {})
    if body is not None:
        request.add_header("Content-Type", "application/json")
    with urllib.request.urlopen(request, timeout=120) as response:
        return json.load(response)


def publish_and_verify(provider: str, model: str) -> str:
    base_url = os.environ["SPRINGAGENTOPS_URL"].rstrip("/")
    project_id = os.environ["SPRINGAGENTOPS_PROJECT_ID"]
    trace_id, payload = model_trace(provider, model)
    receipt = request_json(
        f"{base_url}/api/v1/ingestion/traces:batch",
        payload,
        {
            "X-SpringAgentOps-Api-Key": os.environ["SPRINGAGENTOPS_API_KEY"],
            "Idempotency-Key": f"quickstart-{trace_id}",
        },
    )
    if receipt["summary"]["acceptedTraces"] != 1:
        raise RuntimeError(f"trace was not accepted: {receipt}")
    traces = request_json(
        f"{base_url}/api/v1/projects/{project_id}/traces?traceId={trace_id}"
    )
    if not traces.get("items") or traces["items"][0]["traceId"] != trace_id:
        raise RuntimeError(f"trace was not queryable: {traces}")
    print(f"MODEL trace verified: {trace_id}")
    return trace_id
