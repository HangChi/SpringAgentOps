#!/usr/bin/env python3
"""Create the ignored local Quick Start environment file exactly once."""

from __future__ import annotations

import argparse
import secrets
from pathlib import Path


def render() -> str:
    return "\n".join(
        (
            "# Generated locally by tools/quickstart/init_env.py.",
            "# Keep this file private. Delete it to rotate every local credential.",
            "MYSQL_DATABASE=springagentops",
            "MYSQL_USER=springagentops",
            f"MYSQL_PASSWORD={secrets.token_urlsafe(32)}",
            f"MYSQL_ROOT_PASSWORD={secrets.token_urlsafe(32)}",
            f"SPRINGAGENTOPS_API_KEY={secrets.token_urlsafe(32)}",
            f"SPRINGAGENTOPS_CURSOR_SECRET={secrets.token_urlsafe(48)}",
            "SPRINGAGENTOPS_LOCAL_PROJECT_ID=project-alpha",
            "",
        )
    )


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=Path(".env"))
    arguments = parser.parse_args()
    output = arguments.output.resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    try:
        with output.open("x", encoding="utf-8", newline="\n") as destination:
            destination.write(render())
    except FileExistsError:
        print(f"refusing to overwrite existing environment file: {output}")
        return 2
    print(f"created private Quick Start environment: {output}")
    print("values are stored only in that file and are not printed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
