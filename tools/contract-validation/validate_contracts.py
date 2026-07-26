#!/usr/bin/env python3
"""Validate SpringAgentOps machine contracts and semantic test vectors."""

from __future__ import annotations

import copy
import json
import re
import sys
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path
from typing import Any, Iterable
from urllib.parse import unquote

import yaml
from jsonschema import Draft202012Validator, FormatChecker
from openapi_spec_validator import validate as validate_openapi
from openapi_spec_validator.readers import read_from_filename
from referencing import Registry
from referencing.jsonschema import DRAFT202012


DRAFT_2020_12 = "https://json-schema.org/draft/2020-12/schema"
MAX_BATCH_SPANS = 5_000
MAX_CONTENT_BYTES = 65_536
MAX_BATCH_CONTENT_BYTES = 1_048_576
EXPECTED_RESPONSES = {
    "202",
    "207",
    "400",
    "401",
    "409",
    "413",
    "415",
    "429",
    "500",
    "503",
}
SENSITIVE_RESOURCE_KEYS = {
    "password",
    "token",
    "authorization",
    "apikey",
    "secret",
    "cookie",
    "accesstoken",
    "refreshtoken",
}
MARKDOWN_LINK = re.compile(r"\[[^\]]+\]\(([^)]+)\)")
IGNORED_MARKDOWN_DIRECTORIES = {".git", "node_modules", "target"}


class ContractValidationError(RuntimeError):
    """Raised when a contract artifact violates the validation suite."""


@dataclass(frozen=True)
class Violation:
    code: str
    path: str
    message: str


def json_pointer(parts: Iterable[Any]) -> str:
    encoded = [str(part).replace("~", "~0").replace("/", "~1") for part in parts]
    return "" if not encoded else "/" + "/".join(encoded)


def pointer_parts(pointer: str) -> list[str]:
    if not pointer.startswith("/"):
        raise ContractValidationError(f"JSON Pointer must start with '/': {pointer}")
    if pointer == "/":
        return [""]
    return [part.replace("~1", "/").replace("~0", "~") for part in pointer[1:].split("/")]


def resolve_parent(document: Any, pointer: str) -> tuple[Any, str | int]:
    parts = pointer_parts(pointer)
    if not parts:
        raise ContractValidationError("Cannot mutate the document root")
    current = document
    for raw_part in parts[:-1]:
        part: str | int = int(raw_part) if isinstance(current, list) else raw_part
        current = current[part]
    leaf: str | int = int(parts[-1]) if isinstance(current, list) else parts[-1]
    return current, leaf


def apply_mutations(document: dict[str, Any], mutations: list[dict[str, Any]]) -> None:
    for mutation in mutations:
        operation = mutation["op"]
        parent, leaf = resolve_parent(document, mutation["path"])
        if operation in {"replace", "add"}:
            parent[leaf] = copy.deepcopy(mutation["value"])
        elif operation == "remove":
            del parent[leaf]
        elif operation == "generatedContent":
            parent[leaf] = {
                "state": "CAPTURED",
                "mediaType": "text/plain",
                "value": "x" * int(mutation["length"]),
            }
        else:
            raise ContractValidationError(f"Unknown mutation operation: {operation}")


def make_custom_span(index: int, *, content_length: int | None = None) -> dict[str, Any]:
    span: dict[str, Any] = {
        "spanId": f"{index + 1:016x}",
        "type": "CUSTOM",
        "kind": "INTERNAL",
        "name": "contract_test_span",
        "startedAt": "2026-07-20T10:00:00.000Z",
        "endedAt": "2026-07-20T10:00:00.001Z",
        "status": {"code": "OK"},
        "attributes": {},
        "events": [],
        "links": [],
    }
    if content_length is not None:
        span["input"] = {
            "state": "CAPTURED",
            "mediaType": "text/plain",
            "value": "x" * content_length,
        }
    return span


def build_special_case(base: dict[str, Any], builder: str) -> dict[str, Any]:
    payload = copy.deepcopy(base)
    if builder == "traceCountOverLimit":
        template = payload["traces"][0]
        payload["traces"] = []
        for trace_index in range(101):
            trace = copy.deepcopy(template)
            trace["traceId"] = f"{trace_index + 1:032x}"
            payload["traces"].append(trace)
        return payload
    if builder == "attributeCountOverLimit":
        payload["traces"][0]["spans"][0]["attributes"] = {
            f"vendor.attribute.{index}": index for index in range(129)
        }
        return payload
    if builder == "batchContentOverLimit":
        spans = [make_custom_span(index, content_length=65_530) for index in range(17)]
        payload["traces"][0]["spans"] = spans
        payload["traces"][0]["rootSpanId"] = spans[0]["spanId"]
        return payload
    if builder == "batchSpanCountOverLimit":
        traces: list[dict[str, Any]] = []
        template = payload["traces"][0]
        for trace_index in range(6):
            trace = copy.deepcopy(template)
            trace["traceId"] = f"{trace_index + 1:032x}"
            trace["spans"] = [make_custom_span(index) for index in range(1_000)]
            trace["rootSpanId"] = trace["spans"][0]["spanId"]
            traces.append(trace)
        payload["traces"] = traces
        return payload
    raise ContractValidationError(f"Unknown test-vector builder: {builder}")


def flatten_schema_errors(errors: Iterable[Any]) -> list[Any]:
    flattened: list[Any] = []
    for error in errors:
        flattened.append(error)
        flattened.extend(flatten_schema_errors(error.context))
    return flattened


def parse_timestamp(value: str) -> datetime:
    parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    if parsed.tzinfo is None:
        raise ValueError("timestamp must include timezone")
    return parsed


def normalized_credential_key(key: str) -> str:
    return re.sub(r"[^a-z0-9]", "", key.casefold())


def iter_contents(span: dict[str, Any], base_path: str) -> Iterable[tuple[str, dict[str, Any]]]:
    for field in ("input", "output"):
        content = span.get(field)
        if content is not None:
            yield f"{base_path}/{field}", content
    stack_trace = span.get("error", {}).get("stackTrace")
    if stack_trace is not None:
        yield f"{base_path}/error/stackTrace", stack_trace


def semantic_violations(payload: dict[str, Any]) -> list[Violation]:
    violations: list[Violation] = []
    total_spans = 0
    total_content_bytes = 0

    for key in payload["resource"]["attributes"]:
        if normalized_credential_key(key) in SENSITIVE_RESOURCE_KEYS:
            violations.append(
                Violation(
                    "SENSITIVE_RESOURCE_ATTRIBUTE",
                    f"/resource/attributes/{key.replace('~', '~0').replace('/', '~1')}",
                    "resource attributes must not contain credential fields",
                )
            )

    for trace_index, trace in enumerate(payload["traces"]):
        trace_path = f"/traces/{trace_index}"
        if parse_timestamp(trace["endedAt"]) < parse_timestamp(trace["startedAt"]):
            violations.append(
                Violation(
                    "INVALID_TRACE_TIME_RANGE",
                    f"{trace_path}/endedAt",
                    "trace endedAt must not be earlier than startedAt",
                )
            )

        span_ids: set[str] = set()
        submitted_ids = {span["spanId"] for span in trace["spans"]}
        if trace["completion"] == "COMPLETE" and trace["rootSpanId"] not in submitted_ids:
            violations.append(
                Violation(
                    "ROOT_SPAN_NOT_IN_ENVELOPE",
                    f"{trace_path}/rootSpanId",
                    "a COMPLETE envelope must contain its root span",
                )
            )

        for span_index, span in enumerate(trace["spans"]):
            total_spans += 1
            span_path = f"{trace_path}/spans/{span_index}"
            if span["spanId"] in span_ids:
                violations.append(
                    Violation(
                        "DUPLICATE_SPAN_ID_IN_TRACE",
                        f"{span_path}/spanId",
                        "spanId must be unique within a trace envelope",
                    )
                )
            span_ids.add(span["spanId"])

            if span.get("parentSpanId") == span["spanId"]:
                violations.append(
                    Violation(
                        "SPAN_SELF_PARENT",
                        f"{span_path}/parentSpanId",
                        "a span cannot reference itself as parent",
                    )
                )
            if parse_timestamp(span["endedAt"]) < parse_timestamp(span["startedAt"]):
                violations.append(
                    Violation(
                        "INVALID_SPAN_TIME_RANGE",
                        f"{span_path}/endedAt",
                        "span endedAt must not be earlier than startedAt",
                    )
                )

            for content_path, content in iter_contents(span, span_path):
                if content["state"] != "CAPTURED":
                    continue
                content_size = len(
                    json.dumps(
                        content["value"],
                        ensure_ascii=False,
                        separators=(",", ":"),
                    ).encode("utf-8")
                )
                total_content_bytes += content_size
                if content_size > MAX_CONTENT_BYTES:
                    violations.append(
                        Violation(
                            "CONTENT_LIMIT_EXCEEDED",
                            f"{content_path}/value",
                            "serialized content value exceeds 64 KiB",
                        )
                    )

    if total_spans > MAX_BATCH_SPANS:
        violations.append(
            Violation(
                "BATCH_SPAN_LIMIT_EXCEEDED",
                "/traces",
                "batch contains more than 5000 spans",
            )
        )
    if total_content_bytes > MAX_BATCH_CONTENT_BYTES:
        violations.append(
            Violation(
                "BATCH_CONTENT_LIMIT_EXCEEDED",
                "/traces",
                "batch contains more than 1 MiB of serialized content values",
            )
        )
    return violations


def validate_schema_and_request(
    schema_path: Path,
    request_path: Path,
) -> tuple[dict[str, Any], dict[str, Any], Draft202012Validator]:
    schema = json.loads(schema_path.read_text(encoding="utf-8"))
    Draft202012Validator.check_schema(schema)
    request = json.loads(request_path.read_text(encoding="utf-8"))
    validator = Draft202012Validator(schema, format_checker=FormatChecker())
    errors = sorted(validator.iter_errors(request), key=lambda error: list(error.path))
    if errors:
        details = "\n".join(
            f"  {json_pointer(error.path)} [{error.validator}]: {error.message}"
            for error in errors
        )
        raise ContractValidationError(f"Valid request fixture failed schema validation:\n{details}")
    semantic_errors = semantic_violations(request)
    if semantic_errors:
        details = "\n".join(
            f"  {error.path} [{error.code}]: {error.message}" for error in semantic_errors
        )
        raise ContractValidationError(f"Valid request fixture failed semantic validation:\n{details}")
    return schema, request, validator


def validate_schema_vectors(
    base_request: dict[str, Any],
    validator: Draft202012Validator,
    cases: list[dict[str, Any]],
) -> None:
    for case in cases:
        if "builder" in case:
            payload = build_special_case(base_request, case["builder"])
        else:
            payload = copy.deepcopy(base_request)
            apply_mutations(payload, case["mutations"])
        errors = flatten_schema_errors(validator.iter_errors(payload))
        if not errors:
            raise ContractValidationError(f"Schema-negative case unexpectedly passed: {case['name']}")
        matched = any(
            error.validator == case["expectedKeyword"]
            and json_pointer(error.path) == case["expectedPath"]
            for error in errors
        )
        if not matched:
            observed = sorted(
                {f"{json_pointer(error.path)} [{error.validator}]" for error in errors}
            )
            raise ContractValidationError(
                f"Schema-negative case {case['name']} did not produce "
                f"{case['expectedPath']} [{case['expectedKeyword']}]. "
                f"Observed: {observed}"
            )


def validate_positive_vectors(
    base_request: dict[str, Any],
    validator: Draft202012Validator,
    cases: list[dict[str, Any]],
) -> None:
    for case in cases:
        payload = copy.deepcopy(base_request)
        apply_mutations(payload, case["mutations"])
        errors = list(validator.iter_errors(payload))
        if errors:
            first = errors[0]
            raise ContractValidationError(
                f"Positive case {case['name']} failed at {json_pointer(first.path)} "
                f"[{first.validator}]: {first.message}"
            )
        semantic_errors = semantic_violations(payload)
        if semantic_errors:
            first = semantic_errors[0]
            raise ContractValidationError(
                f"Positive case {case['name']} failed at {first.path} "
                f"[{first.code}]: {first.message}"
            )


def validate_semantic_vectors(
    base_request: dict[str, Any],
    validator: Draft202012Validator,
    cases: list[dict[str, Any]],
) -> None:
    for case in cases:
        if "builder" in case:
            payload = build_special_case(base_request, case["builder"])
        else:
            payload = copy.deepcopy(base_request)
            apply_mutations(payload, case["mutations"])

        schema_errors = list(validator.iter_errors(payload))
        if schema_errors:
            first = schema_errors[0]
            raise ContractValidationError(
                f"Semantic case {case['name']} must remain schema-valid, but failed at "
                f"{json_pointer(first.path)} [{first.validator}]: {first.message}"
            )
        violations = semantic_violations(payload)
        matched = any(
            violation.code == case["expectedCode"]
            and violation.path == case["expectedPath"]
            for violation in violations
        )
        if not matched:
            observed = sorted({f"{v.path} [{v.code}]" for v in violations})
            raise ContractValidationError(
                f"Semantic case {case['name']} did not produce "
                f"{case['expectedPath']} [{case['expectedCode']}]. Observed: {observed}"
            )


def response_validator(
    openapi_document: dict[str, Any],
    openapi_uri: str,
    schema_name: str,
) -> Draft202012Validator:
    document = copy.deepcopy(openapi_document)
    document["$schema"] = DRAFT_2020_12
    document["$id"] = openapi_uri
    registry = Registry().with_resource(openapi_uri, DRAFT202012.create_resource(document))
    schema = {"$ref": f"{openapi_uri}#/components/schemas/{schema_name}"}
    return Draft202012Validator(schema, registry=registry, format_checker=FormatChecker())


def validate_response_fixture(
    fixture_path: Path,
    validator: Draft202012Validator,
) -> None:
    instance = json.loads(fixture_path.read_text(encoding="utf-8"))
    errors = sorted(validator.iter_errors(instance), key=lambda error: list(error.path))
    if errors:
        details = "\n".join(
            f"  {json_pointer(error.path)} [{error.validator}]: {error.message}"
            for error in errors
        )
        raise ContractValidationError(f"{fixture_path.name} failed response validation:\n{details}")


def validate_openapi_contract(openapi_path: Path, contracts_dir: Path) -> None:
    document, base_uri = read_from_filename(str(openapi_path))
    validate_openapi(document, base_uri=base_uri)

    if document.get("openapi") != "3.1.1":
        raise ContractValidationError("OpenAPI version must be 3.1.1")
    if document.get("jsonSchemaDialect") != DRAFT_2020_12:
        raise ContractValidationError("OpenAPI JSON Schema dialect must be Draft 2020-12")

    operation = document["paths"]["/api/v1/ingestion/traces:batch"]["post"]
    security_scheme = document["components"]["securitySchemes"].get("projectApiKey", {})
    if security_scheme != {
        "type": "apiKey",
        "in": "header",
        "name": "X-SpringAgentOps-Api-Key",
        "description": security_scheme.get("description"),
    }:
        raise ContractValidationError("OpenAPI must define the Project API Key header scheme")
    if {"projectApiKey": []} not in operation.get("security", []):
        raise ContractValidationError("Ingestion operation must require the Project API Key")

    parameter_refs = {parameter.get("$ref") for parameter in operation.get("parameters", [])}
    required_parameter_refs = {
        "#/components/parameters/IdempotencyKey",
        "#/components/parameters/ContentEncoding",
    }
    if not required_parameter_refs.issubset(parameter_refs):
        raise ContractValidationError("OpenAPI must declare idempotency and content-encoding headers")

    idempotency = document["components"]["parameters"]["IdempotencyKey"]
    if idempotency.get("in") != "header" or idempotency.get("required") is not True:
        raise ContractValidationError("Idempotency-Key must be a required header")
    content_encoding = document["components"]["parameters"]["ContentEncoding"]
    if content_encoding.get("schema", {}).get("enum") != ["gzip"]:
        raise ContractValidationError("Content-Encoding must only permit gzip when present")

    actual_responses = set(operation["responses"])
    missing_responses = EXPECTED_RESPONSES - actual_responses
    if missing_responses:
        raise ContractValidationError(f"OpenAPI is missing responses: {sorted(missing_responses)}")

    request_schema_ref = operation["requestBody"]["content"]["application/json"]["schema"]["$ref"]
    referenced_schema = (openapi_path.parent / request_schema_ref).resolve()
    expected_schema = (contracts_dir / "trace.schema.json").resolve()
    if referenced_schema != expected_schema or not referenced_schema.is_file():
        raise ContractValidationError("OpenAPI request body must reference trace.schema.json")

    openapi_uri = openapi_path.resolve().as_uri()
    ingestion_validator = response_validator(document, openapi_uri, "IngestionResponse")
    error_validator = response_validator(document, openapi_uri, "ErrorResponse")
    examples_dir = contracts_dir / "examples"
    validate_response_fixture(examples_dir / "accepted-response.json", ingestion_validator)
    validate_response_fixture(examples_dir / "partial-response.json", ingestion_validator)
    validate_response_fixture(examples_dir / "idempotency-conflict.json", error_validator)


def validate_markdown_links(repo_root: Path) -> int:
    checked = 0
    failures: list[str] = []
    for markdown_path in sorted(repo_root.rglob("*.md")):
        if IGNORED_MARKDOWN_DIRECTORIES.intersection(markdown_path.parts):
            continue
        content = markdown_path.read_text(encoding="utf-8")
        for match in MARKDOWN_LINK.finditer(content):
            target = match.group(1).strip()
            if target.startswith(("http://", "https://", "mailto:", "#", "<")):
                continue
            target_path = unquote(target.split("#", 1)[0])
            if not target_path:
                continue
            checked += 1
            resolved = (markdown_path.parent / target_path).resolve()
            if not resolved.exists():
                failures.append(f"{markdown_path.relative_to(repo_root)} -> {target}")
    if failures:
        raise ContractValidationError("Broken local Markdown links:\n  " + "\n  ".join(failures))
    return checked


def validate_ci_workflow(workflow_path: Path) -> None:
    workflow = yaml.safe_load(workflow_path.read_text(encoding="utf-8"))
    if not isinstance(workflow, dict):
        raise ContractValidationError("Contract CI workflow must be a YAML mapping")

    triggers = workflow.get("on", {})
    required_triggers = {"push", "pull_request", "workflow_dispatch"}
    if not required_triggers.issubset(triggers):
        raise ContractValidationError("Contract CI must run on push, pull_request, and workflow_dispatch")
    if workflow.get("permissions") != {"contents": "read"}:
        raise ContractValidationError("Contract CI must use read-only repository contents permission")

    job = workflow.get("jobs", {}).get("validate-contracts", {})
    if job.get("runs-on") != "ubuntu-latest" or job.get("timeout-minutes") != 10:
        raise ContractValidationError("Contract CI must use ubuntu-latest with a 10-minute timeout")

    steps = job.get("steps", [])
    used_actions = {step.get("uses") for step in steps if isinstance(step, dict)}
    if not {"actions/checkout@v6", "actions/setup-python@v6"}.issubset(used_actions):
        raise ContractValidationError("Contract CI must pin checkout and setup-python to v6")

    setup_step = next(
        (step for step in steps if isinstance(step, dict) and step.get("uses") == "actions/setup-python@v6"),
        {},
    )
    if setup_step.get("with", {}).get("python-version") != "3.12":
        raise ContractValidationError("Contract CI must run on Python 3.12")

    commands = "\n".join(
        str(step.get("run", "")) for step in steps if isinstance(step, dict)
    )
    if "tools/contract-validation/requirements.txt" not in commands:
        raise ContractValidationError("Contract CI must install the pinned validator requirements")
    if "python tools/contract-validation/validate_contracts.py" not in commands:
        raise ContractValidationError("Contract CI must execute the canonical validator")


def validate_serialized_artifacts(paths: Iterable[Path]) -> int:
    checked = 0
    for root in paths:
        for artifact in sorted(root.rglob("*")):
            if artifact.suffix == ".json":
                json.loads(artifact.read_text(encoding="utf-8"))
                checked += 1
            elif artifact.suffix in {".yaml", ".yml"}:
                yaml.safe_load(artifact.read_text(encoding="utf-8"))
                checked += 1
    return checked


def validate_starter_contracts(starter_contracts_dir: Path) -> None:
    configuration = json.loads(
        (starter_contracts_dir / "configuration.schema.json").read_text(encoding="utf-8")
    )
    Draft202012Validator.check_schema(configuration)
    starter_properties = configuration["properties"]["springagentops"]["properties"]
    if starter_properties["enabled"].get("default") is not False:
        raise ContractValidationError("Starter must be disabled by default")
    api_key = starter_properties["api-key"]
    if api_key.get("writeOnly") is not True or "default" in api_key:
        raise ContractValidationError("Starter API key must be write-only with no default")

    public_api = json.loads(
        (starter_contracts_dir / "public-api.json").read_text(encoding="utf-8")
    )
    expected_interfaces = {"ContentRedactor", "TraceTransport", "TelemetryIdGenerator"}
    actual_interfaces = {item["name"] for item in public_api["interfaces"]}
    if actual_interfaces != expected_interfaces:
        raise ContractValidationError("Starter public API snapshot does not match approved interfaces")
    serialized_api = json.dumps(public_api, separators=(",", ":"))
    if "org.springframework.ai." in serialized_api.replace(
        '"forbiddenPublicTypePrefixes":["org.springframework.ai."]', ""
    ):
        raise ContractValidationError("Starter public API must not expose Spring AI types")

    compatibility = json.loads(
        (starter_contracts_dir / "compatibility-matrix.json").read_text(encoding="utf-8")
    )
    if compatibility["java"]["minimum"] != 21:
        raise ContractValidationError("Starter compatibility floor must be Java 21")
    if compatibility["springBoot"]["range"] != "[3.5.0,3.6.0)":
        raise ContractValidationError("Starter Spring Boot line must be 3.5.x")
    if compatibility["springAi"]["range"] != "[1.1.0,1.2.0)":
        raise ContractValidationError("Starter Spring AI line must be 1.1.x")
    if compatibility["build"] != {"tool": "Maven Wrapper", "javaRelease": 21}:
        raise ContractValidationError("Starter build contract must use Maven Wrapper and Java 21")

    mapping = json.loads(
        (starter_contracts_dir / "observation-mapping.json").read_text(encoding="utf-8")
    )
    mappings_by_source = {item["source"]: item for item in mapping["mappings"]}
    if mappings_by_source["ChatModel"]["spanType"] != "MODEL":
        raise ContractValidationError("ChatModel observations must map to MODEL spans")
    if mappings_by_source["ToolCalling"]["spanType"] != "TOOL":
        raise ContractValidationError("Tool Calling observations must map to TOOL spans")
    if mapping["contentPolicy"] != {
        "defaultState": "NOT_CAPTURED",
        "attributeBypassForbidden": True,
    }:
        raise ContractValidationError("Starter content must default to NOT_CAPTURED without bypass")
    if mapping.get("exportOnlyEndedSpans") is not True:
        raise ContractValidationError("Starter may only export ended spans")


def run() -> None:
    repo_root = Path(__file__).resolve().parents[2]
    feature_dir = repo_root / "specs" / "001-trace-event-contract"
    starter_feature_dir = repo_root / "specs" / "002-spring-boot-starter"
    contracts_dir = feature_dir / "contracts"
    examples_dir = contracts_dir / "examples"

    schema, base_request, validator = validate_schema_and_request(
        contracts_dir / "trace.schema.json",
        examples_dir / "valid-trace-batch.json",
    )
    if schema.get("$schema") != DRAFT_2020_12:
        raise ContractValidationError("Trace schema must declare Draft 2020-12")

    vectors = json.loads((contracts_dir / "test-vectors.json").read_text(encoding="utf-8"))
    validate_positive_vectors(base_request, validator, vectors["positiveCases"])
    validate_schema_vectors(base_request, validator, vectors["schemaCases"])
    validate_semantic_vectors(base_request, validator, vectors["semanticCases"])
    validate_openapi_contract(contracts_dir / "ingestion.openapi.yaml", contracts_dir)
    validate_starter_contracts(starter_feature_dir / "contracts")
    validate_ci_workflow(repo_root / ".github" / "workflows" / "contracts.yml")
    serialized_artifacts = validate_serialized_artifacts(
        [feature_dir, starter_feature_dir, repo_root / ".github" / "workflows"]
    )
    local_links = validate_markdown_links(repo_root)

    print("PASS  JSON Schema Draft 2020-12 metaschema")
    print("PASS  Valid request fixture and semantic invariants")
    print(f"PASS  Positive extension vectors: {len(vectors['positiveCases'])}")
    print(f"PASS  Schema-negative vectors: {len(vectors['schemaCases'])}")
    print(f"PASS  Semantic-negative vectors: {len(vectors['semanticCases'])}")
    print("PASS  OpenAPI 3.1.1 specification and external request schema")
    print("PASS  Accepted, partial, and idempotency response fixtures")
    print("PASS  Starter configuration, API, compatibility, and mapping contracts")
    print("PASS  GitHub Actions contract workflow")
    print(f"PASS  JSON/YAML parse: {serialized_artifacts}")
    print(f"PASS  Local Markdown links: {local_links}")
    print("Contract validation completed successfully.")


def main() -> int:
    try:
        run()
    except (ContractValidationError, KeyError, TypeError, ValueError) as error:
        print(f"FAIL  {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
