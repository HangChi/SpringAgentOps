from __future__ import annotations

import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path


REPOSITORY = Path(__file__).resolve().parents[2]


class DocumentationDeliveryTest(unittest.TestCase):
    def run_tool(self, relative_path: str, *arguments: str) -> subprocess.CompletedProcess[str]:
        return subprocess.run(
            [sys.executable, str(REPOSITORY / relative_path), *arguments],
            cwd=REPOSITORY,
            capture_output=True,
            text=True,
            check=False,
        )

    def test_repository_documentation_is_internally_valid(self) -> None:
        result = self.run_tool("tools/docs/validate_docs.py")

        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertIn("documentation validation passed", result.stdout)

    def test_console_guide_covers_governance_and_show_once_keys(self) -> None:
        guide = (REPOSITORY / "docs/guides/console.md").read_text(encoding="utf-8")
        for topic in ("Overview", "Dataset", "Evaluation Suite", "Baseline", "Quality Gates",
                      "GitHub", "API Key", "retention", "audit"):
            self.assertIn(topic, guide)
        self.assertIn("shown in raw form exactly once", guide)
        self.assertIn("never written to local storage", guide)

    def test_quickstart_initializer_creates_secrets_once(self) -> None:
        with tempfile.TemporaryDirectory() as temporary_directory:
            env_file = Path(temporary_directory) / ".env"
            first = self.run_tool(
                "tools/quickstart/init_env.py", "--output", str(env_file)
            )
            self.assertEqual(0, first.returncode, first.stdout + first.stderr)
            values = dict(
                line.split("=", 1)
                for line in env_file.read_text(encoding="utf-8").splitlines()
                if line and not line.startswith("#")
            )
            self.assertEqual("springagentops", values["MYSQL_DATABASE"])
            self.assertGreaterEqual(len(values["MYSQL_PASSWORD"]), 32)
            self.assertGreaterEqual(len(values["SPRINGAGENTOPS_API_KEY"]), 32)
            self.assertGreaterEqual(len(values["SPRINGAGENTOPS_CURSOR_SECRET"]), 43)

            original = env_file.read_bytes()
            second = self.run_tool(
                "tools/quickstart/init_env.py", "--output", str(env_file)
            )
            self.assertNotEqual(0, second.returncode)
            self.assertEqual(original, env_file.read_bytes())

    def test_release_dry_run_produces_a_verifiable_bundle(self) -> None:
        with tempfile.TemporaryDirectory() as temporary_directory:
            output = Path(temporary_directory)
            result = self.run_tool(
                "tools/release/release_dry_run.py",
                "--version",
                "0.0.0-test",
                "--output",
                str(output),
            )
            self.assertEqual(0, result.returncode, result.stdout + result.stderr)

            expected = {
                "springagentops-0.0.0-test.tar.gz",
                "springagentops-0.0.0-test.tar.gz.sig",
                "checksums.txt",
                "sbom.cdx.json",
                "provenance.json",
                "CHANGELOG.md",
                "RELEASE_NOTES.md",
            }
            self.assertEqual(expected, {path.name for path in output.iterdir()})

            provenance = json.loads(
                (output / "provenance.json").read_text(encoding="utf-8")
            )
            self.assertEqual("0.0.0-test", provenance["subject"]["version"])
            self.assertEqual(
                "sha256", provenance["subject"]["digest"]["algorithm"]
            )

            verification = self.run_tool(
                "tools/release/release_dry_run.py",
                "--verify",
                str(output),
            )
            self.assertEqual(
                0, verification.returncode, verification.stdout + verification.stderr
            )


if __name__ == "__main__":
    unittest.main()
