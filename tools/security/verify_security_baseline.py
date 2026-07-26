#!/usr/bin/env python3
"""Fail closed on expired risk exceptions and over-broad GitHub workflows."""

from __future__ import annotations

import argparse
import datetime as dt
import json
import re
import sys
from pathlib import Path
from typing import Any

import yaml


MUTABLE_ACTION_REF = re.compile(r"@(main|master|latest|head)$", re.IGNORECASE)
RISK_FIELDS = {
    "riskId",
    "owner",
    "impact",
    "compensatingControls",
    "evidence",
    "expiresAt",
}


def validate_accepted_risks(path: Path, today: dt.date) -> list[str]:
    errors: list[str] = []
    try:
        risks = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        return [f"{path}: cannot read accepted risk register: {error}"]
    if not isinstance(risks, list):
        return [f"{path}: accepted risk register must be a JSON array"]
    seen: set[str] = set()
    for index, risk in enumerate(risks):
        label = f"{path}: risk[{index}]"
        if not isinstance(risk, dict):
            errors.append(f"{label} must be an object")
            continue
        missing = sorted(RISK_FIELDS - set(risk))
        if missing:
            errors.append(f"{label} missing fields: {', '.join(missing)}")
            continue
        risk_id = risk["riskId"]
        if not isinstance(risk_id, str) or not risk_id.strip():
            errors.append(f"{label} riskId must be non-empty")
        elif risk_id in seen:
            errors.append(f"{label} duplicate riskId {risk_id}")
        else:
            seen.add(risk_id)
        for field in ("owner", "impact", "evidence"):
            if not isinstance(risk[field], str) or not risk[field].strip():
                errors.append(f"{label} {field} must be non-empty")
        controls = risk["compensatingControls"]
        if (not isinstance(controls, list) or not controls
                or any(not isinstance(item, str) or not item.strip() for item in controls)):
            errors.append(f"{label} compensatingControls must contain non-empty strings")
        try:
            expires = dt.date.fromisoformat(risk["expiresAt"])
        except (TypeError, ValueError):
            errors.append(f"{label} expiresAt must be an ISO date")
        else:
            if expires < today:
                errors.append(f"{label} expired on {expires.isoformat()}")
    return errors


def validate_workflows(directory: Path) -> list[str]:
    errors: list[str] = []
    paths = sorted((*directory.glob("*.yml"), *directory.glob("*.yaml")))
    if not paths:
        return [f"{directory}: no workflow files found"]
    for path in paths:
        try:
            workflow = yaml.safe_load(path.read_text(encoding="utf-8"))
        except (OSError, yaml.YAMLError) as error:
            errors.append(f"{path}: invalid workflow: {error}")
            continue
        if not isinstance(workflow, dict):
            errors.append(f"{path}: workflow root must be a mapping")
            continue
        permissions = workflow.get("permissions")
        if permissions is None:
            errors.append(f"{path}: top-level permissions must be explicit")
        errors.extend(_validate_permissions(path, "top-level", permissions))
        raw = path.read_text(encoding="utf-8")
        if re.search(r"(?m)^\s*pull_request_target\s*:", raw):
            errors.append(f"{path}: pull_request_target is forbidden")
        jobs = workflow.get("jobs", {})
        if not isinstance(jobs, dict):
            errors.append(f"{path}: jobs must be a mapping")
            continue
        for job_name, job in jobs.items():
            if not isinstance(job, dict):
                continue
            if "permissions" in job:
                errors.extend(_validate_permissions(
                    path, f"job {job_name}", job["permissions"]))
            steps = job.get("steps", [])
            if not isinstance(steps, list):
                continue
            for step in steps:
                if not isinstance(step, dict):
                    continue
                action = step.get("uses")
                if isinstance(action, str) and MUTABLE_ACTION_REF.search(action):
                    errors.append(
                        f"{path}: mutable action reference is forbidden: {action}")
    return errors


def _validate_permissions(path: Path, scope: str, permissions: Any) -> list[str]:
    if permissions == "write-all":
        return [f"{path}: {scope} permissions cannot use write-all"]
    if permissions in (None, "read-all", {}):
        return []
    if not isinstance(permissions, dict):
        return [f"{path}: {scope} permissions must be a mapping or read-all"]
    errors: list[str] = []
    allowed_writes = {"security-events"}
    if path.name == "release.yml" and scope == "job publish":
        allowed_writes.update({"contents", "packages", "id-token", "attestations"})
    for name, value in permissions.items():
        if value not in ("read", "write", "none"):
            errors.append(f"{path}: {scope} permission {name} has invalid value {value}")
        if value == "write" and name not in allowed_writes:
            errors.append(
                f"{path}: {scope} write permission is not allowlisted: {name}")
    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--workflows", type=Path, default=Path(".github/workflows"))
    parser.add_argument(
        "--risks",
        type=Path,
        default=Path("specs/014-security-hardening/accepted-risks.json"),
    )
    args = parser.parse_args(argv)
    errors = [
        *validate_workflows(args.workflows),
        *validate_accepted_risks(args.risks, dt.date.today()),
    ]
    if errors:
        for error in errors:
            print(f"ERROR: {error}", file=sys.stderr)
        return 1
    print("Security workflow permissions and accepted risks are valid.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
