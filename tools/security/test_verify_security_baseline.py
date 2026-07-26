import datetime as dt
import json
import tempfile
import unittest
from pathlib import Path

from tools.security import verify_security_baseline as baseline


class SecurityBaselineTest(unittest.TestCase):
    def test_rejects_expired_or_incomplete_accepted_risk(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "accepted-risks.json"
            path.write_text(json.dumps([{
                "riskId": "RISK-1",
                "owner": "security",
                "impact": "high",
                "compensatingControls": ["monitor"],
                "evidence": "ticket-1",
                "expiresAt": "2026-01-01",
            }]), encoding="utf-8")

            errors = baseline.validate_accepted_risks(path, dt.date(2026, 7, 26))

            self.assertTrue(any("expired" in error for error in errors))

    def test_rejects_broad_permissions_and_mutable_action_refs(self):
        with tempfile.TemporaryDirectory() as directory:
            workflows = Path(directory)
            (workflows / "unsafe.yml").write_text("""
name: Unsafe
on: [push]
permissions: write-all
jobs:
  scan:
    runs-on: ubuntu-latest
    steps:
      - uses: vendor/action@main
""", encoding="utf-8")

            errors = baseline.validate_workflows(workflows)

            self.assertTrue(any("write-all" in error for error in errors))
            self.assertTrue(any("mutable action reference" in error for error in errors))

    def test_accepts_least_privilege_workflow_and_empty_risk_register(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            workflows = root / "workflows"
            workflows.mkdir()
            (workflows / "safe.yml").write_text("""
name: Safe
"on": [push]
permissions:
  contents: read
jobs:
  scan:
    permissions:
      contents: read
      security-events: write
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v6
""", encoding="utf-8")
            risks = root / "accepted-risks.json"
            risks.write_text("[]\n", encoding="utf-8")

            self.assertEqual(baseline.validate_workflows(workflows), [])
            self.assertEqual(
                baseline.validate_accepted_risks(risks, dt.date(2026, 7, 26)),
                [],
            )

    def test_accepts_release_writes_only_on_the_release_job(self):
        with tempfile.TemporaryDirectory() as directory:
            workflows = Path(directory)
            (workflows / "release.yml").write_text("""
name: Release
"on": [workflow_dispatch]
permissions:
  contents: read
jobs:
  publish:
    permissions:
      contents: write
      packages: write
      id-token: write
      attestations: write
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v6
""", encoding="utf-8")

            self.assertEqual(baseline.validate_workflows(workflows), [])


if __name__ == "__main__":
    unittest.main()
