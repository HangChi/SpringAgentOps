#!/usr/bin/env python3
"""Validate the repository's docs-as-code boundaries without network access."""

from __future__ import annotations

import json
import re
import subprocess
import sys
from pathlib import Path
from urllib.parse import unquote

import yaml


REPOSITORY = Path(__file__).resolve().parents[2]
LINK = re.compile(r"(?<!!)\[[^\]]+\]\(([^)]+)\)")
HEADING = re.compile(r"^#{1,6}\s+(.+?)\s*$")
IGNORED_SCHEMES = ("http://", "https://", "mailto:", "tel:", "data:")
REQUIRED = (
    "LICENSE",
    "compose.yaml",
    ".env.example",
    "docs/getting-started/quickstart.md",
    "docs/concepts/architecture.md",
    "docs/guides/features.md",
    "docs/reference/api-and-sdk.md",
    "docs/reference/compatibility.md",
    "docs/operations/runbook.md",
    "docs/contributing/development.md",
    "docs/contributing/good-first-issues.md",
    "docs/governance.md",
    "docs/support.md",
    "docs/releases/release-process.md",
)


def tracked_markdown() -> list[Path]:
    result = subprocess.run(
        ["git", "ls-files", "--cached", "--others", "--exclude-standard", "*.md"],
        cwd=REPOSITORY,
        check=True,
        capture_output=True,
        text=True,
    )
    return [REPOSITORY / line for line in result.stdout.splitlines() if line]


def slug(value: str) -> str:
    value = re.sub(r"<[^>]+>", "", value.strip().lower())
    value = re.sub(r"[^\w\u4e00-\u9fff -]", "", value)
    return re.sub(r"\s+", "-", value)


def anchors(path: Path) -> set[str]:
    found: set[str] = set()
    counts: dict[str, int] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        match = HEADING.match(line)
        if not match:
            continue
        base = slug(match.group(1))
        count = counts.get(base, 0)
        counts[base] = count + 1
        found.add(base if count == 0 else f"{base}-{count}")
    return found


def validate_links(files: list[Path]) -> list[str]:
    problems: list[str] = []
    anchor_cache: dict[Path, set[str]] = {}
    for source in files:
        text = source.read_text(encoding="utf-8")
        for raw in LINK.findall(text):
            target = raw.strip().split(maxsplit=1)[0].strip("<>")
            if not target or target.startswith(IGNORED_SCHEMES):
                continue
            path_part, separator, fragment = target.partition("#")
            destination = (
                source if not path_part else (source.parent / unquote(path_part)).resolve()
            )
            try:
                destination.relative_to(REPOSITORY)
            except ValueError:
                problems.append(f"{source.relative_to(REPOSITORY)}: link escapes repository: {target}")
                continue
            if not destination.exists():
                problems.append(f"{source.relative_to(REPOSITORY)}: missing link target: {target}")
                continue
            if separator and fragment and destination.suffix.lower() == ".md":
                available = anchor_cache.setdefault(destination, anchors(destination))
                if unquote(fragment).lower() not in available:
                    problems.append(
                        f"{source.relative_to(REPOSITORY)}: missing anchor: {target}"
                    )
    return problems


def validate_fences(files: list[Path]) -> list[str]:
    problems: list[str] = []
    for source in files:
        open_fence = False
        for number, line in enumerate(
            source.read_text(encoding="utf-8").splitlines(), start=1
        ):
            if not line.startswith("```"):
                continue
            if not open_fence and line.strip() == "```":
                problems.append(
                    f"{source.relative_to(REPOSITORY)}:{number}: code fence needs a language"
                )
            open_fence = not open_fence
        if open_fence:
            problems.append(f"{source.relative_to(REPOSITORY)}: unclosed code fence")
    return problems


def validate_examples() -> list[str]:
    problems: list[str] = []
    for example in REPOSITORY.glob("specs/*/contracts/examples/**/*.json"):
        try:
            json.loads(example.read_text(encoding="utf-8"))
        except json.JSONDecodeError as exception:
            problems.append(f"{example.relative_to(REPOSITORY)}: {exception}")
    return problems


def validate_compose() -> list[str]:
    problems: list[str] = []
    compose = yaml.safe_load((REPOSITORY / "compose.yaml").read_text(encoding="utf-8"))
    services = compose.get("services", {})
    required_services = {"mysql", "app", "console", "mock-agent", "ollama", "ollama-agent"}
    missing = required_services - services.keys()
    if missing:
        problems.append("compose.yaml: missing services: " + ", ".join(sorted(missing)))
    exposed = {name for name, service in services.items() if service.get("ports")}
    if exposed != {"console"}:
        problems.append("compose.yaml: only console may publish a host port")
    for name in ("mysql", "app", "console"):
        if name in services and "healthcheck" not in services[name]:
            problems.append(f"compose.yaml: {name} needs a healthcheck")
    for name in ("mysql-data", "trace-content"):
        if name not in compose.get("volumes", {}):
            problems.append(f"compose.yaml: missing persistent volume {name}")
    if services.get("mock-agent", {}).get("profiles") != ["mock"]:
        problems.append("compose.yaml: mock-agent must be opt-in profile mock")
    if services.get("ollama", {}).get("profiles") != ["ollama"]:
        problems.append("compose.yaml: ollama must be opt-in profile ollama")
    return problems


def validate_sensitive_text(files: list[Path]) -> list[str]:
    patterns = {
        "private key": re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----"),
        "GitHub token": re.compile(r"\bgh[opusr]_[A-Za-z0-9]{30,}\b"),
        "AWS access key": re.compile(r"\bAKIA[A-Z0-9]{16}\b"),
        "personal Windows path": re.compile(r"\b[A-Za-z]:\\Users\\[^\\\s]+"),
        "personal Unix path": re.compile(r"/(?:home|Users)/[^/\s]+"),
    }
    problems: list[str] = []
    for source in files:
        text = source.read_text(encoding="utf-8")
        for label, pattern in patterns.items():
            if pattern.search(text):
                problems.append(f"{source.relative_to(REPOSITORY)}: contains {label}")
    return problems


def main() -> int:
    problems = [
        f"missing required artifact: {relative}"
        for relative in REQUIRED
        if not (REPOSITORY / relative).exists()
    ]
    files = tracked_markdown()
    problems.extend(validate_links(files))
    problems.extend(validate_fences(files))
    problems.extend(validate_examples())
    problems.extend(validate_compose())
    problems.extend(validate_sensitive_text(files))
    if problems:
        print("\n".join(f"ERROR: {problem}" for problem in problems))
        return 1
    print(
        "documentation validation passed "
        f"({len(files)} Markdown files, links, anchors, examples, Compose, secrets)"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
