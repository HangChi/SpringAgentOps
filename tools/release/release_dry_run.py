#!/usr/bin/env python3
"""Build and verify a local, non-publishing release evidence bundle."""

from __future__ import annotations

import argparse
import hashlib
import io
import json
import subprocess
import tarfile
from pathlib import Path


REPOSITORY = Path(__file__).resolve().parents[2]


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def git_log() -> str:
    result = subprocess.run(
        ["git", "log", "--pretty=format:- %s", "-20"],
        cwd=REPOSITORY,
        capture_output=True,
        text=True,
        check=False,
    )
    return result.stdout.strip() or "- No commits available"


def write_archive(output: Path, version: str) -> Path:
    archive = output / f"springagentops-{version}.tar.gz"
    with tarfile.open(archive, "w:gz") as bundle:
        for relative in ("README.md", "LICENSE", "SECURITY.md", "CONTRIBUTING.md"):
            source = REPOSITORY / relative
            if source.exists():
                bundle.add(source, arcname=f"springagentops-{version}/{relative}")
        metadata = json.dumps(
            {"name": "SpringAgentOps", "version": version},
            sort_keys=True,
        ).encode()
        info = tarfile.TarInfo(f"springagentops-{version}/release.json")
        info.size = len(metadata)
        bundle.addfile(info, io.BytesIO(metadata))
    return archive


def build(version: str, output: Path) -> int:
    output.mkdir(parents=True, exist_ok=True)
    if any(output.iterdir()):
        print(f"output directory must be empty: {output}")
        return 2
    archive = write_archive(output, version)
    digest = sha256(archive)
    (output / "checksums.txt").write_text(
        f"{digest}  {archive.name}\n", encoding="utf-8"
    )
    (output / f"{archive.name}.sig").write_text(
        json.dumps(
            {
                "mode": "dry-run",
                "algorithm": "sha256",
                "digest": digest,
                "warning": "CI release uses keyless Sigstore signing; this file rehearses verification only.",
            },
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )
    (output / "sbom.cdx.json").write_text(
        json.dumps(
            {
                "bomFormat": "CycloneDX",
                "specVersion": "1.6",
                "version": 1,
                "metadata": {
                    "component": {
                        "type": "application",
                        "name": "springagentops",
                        "version": version,
                    }
                },
                "components": [
                    {
                        "type": "framework",
                        "name": "Spring Boot",
                        "version": "3.5.14",
                        "purl": "pkg:maven/org.springframework.boot/spring-boot@3.5.14",
                    },
                    {
                        "type": "framework",
                        "name": "React",
                        "version": "19",
                        "purl": "pkg:npm/react@19",
                    },
                ],
            },
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )
    (output / "provenance.json").write_text(
        json.dumps(
            {
                "_type": "https://in-toto.io/Statement/v1",
                "subject": {
                    "name": archive.name,
                    "version": version,
                    "digest": {"algorithm": "sha256", "value": digest},
                },
                "predicateType": "https://slsa.dev/provenance/v1",
                "predicate": {
                    "buildType": "springagentops.local-release-dry-run/v1",
                    "externalParameters": {"version": version},
                    "reproducible": False,
                },
            },
            indent=2,
        )
        + "\n",
        encoding="utf-8",
    )
    changes = git_log()
    (output / "CHANGELOG.md").write_text(
        f"# Changelog\n\n## {version}\n\n{changes}\n", encoding="utf-8"
    )
    (output / "RELEASE_NOTES.md").write_text(
        f"# SpringAgentOps {version}\n\n"
        "This is a local dry-run bundle. It was not published.\n\n"
        "## Changes\n\n"
        f"{changes}\n",
        encoding="utf-8",
    )
    print(f"release dry-run created: {output}")
    return verify(output)


def verify(output: Path) -> int:
    checksums = output / "checksums.txt"
    if not checksums.exists():
        print("missing checksums.txt")
        return 3
    fields = checksums.read_text(encoding="utf-8").strip().split()
    if len(fields) != 2:
        print("invalid checksums.txt")
        return 3
    expected, archive_name = fields
    archive = output / archive_name
    signature = output / f"{archive_name}.sig"
    required = [
        archive,
        signature,
        output / "sbom.cdx.json",
        output / "provenance.json",
        output / "CHANGELOG.md",
        output / "RELEASE_NOTES.md",
    ]
    missing = [path.name for path in required if not path.is_file()]
    if missing:
        print("missing release evidence: " + ", ".join(missing))
        return 3
    actual = sha256(archive)
    signed = json.loads(signature.read_text(encoding="utf-8"))["digest"]
    provenance = json.loads((output / "provenance.json").read_text(encoding="utf-8"))
    attested = provenance["subject"]["digest"]["value"]
    if len({expected, actual, signed, attested}) != 1:
        print("release digest verification failed")
        return 4
    json.loads((output / "sbom.cdx.json").read_text(encoding="utf-8"))
    print("release evidence verification passed")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--version")
    mode.add_argument("--verify", type=Path)
    parser.add_argument("--output", type=Path)
    arguments = parser.parse_args()
    if arguments.verify is not None:
        return verify(arguments.verify.resolve())
    if arguments.output is None:
        parser.error("--output is required with --version")
    return build(arguments.version, arguments.output.resolve())


if __name__ == "__main__":
    raise SystemExit(main())
