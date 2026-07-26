from __future__ import annotations

import os

from trace_client import publish_and_verify, request_json


if __name__ == "__main__":
    ollama = os.environ["OLLAMA_URL"].rstrip("/")
    model = os.environ["OLLAMA_MODEL"]
    request_json(f"{ollama}/api/pull", {"name": model, "stream": False})
    request_json(
        f"{ollama}/api/generate",
        {
            "model": model,
            "prompt": "Reply with the single word ready.",
            "stream": False,
        },
    )
    publish_and_verify("ollama", model)
