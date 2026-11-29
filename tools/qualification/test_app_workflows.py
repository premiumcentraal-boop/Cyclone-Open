from dataclasses import asdict
from hashlib import sha256
import json
from pathlib import Path
import tempfile
import unittest
from uuid import uuid4

from compatibility_harness import assess_app_matrix
from launch_plan import LaunchPlan


class AppWorkflowsTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.artifacts = Path(directory.name)
        self.plan = LaunchPlan(1, "cuttlefish", "fixture-build", "arm64", 35, "a" * 64, "b" * 64, "cyclone-smoke-v1")
        self.catalog = {"schema": 1, "workflows": {
            f"app-{index}": {"package": f"com.fixture.app{index}", "version": 1, "action": "launch"}
            for index in range(100)
        }}
        cases = {}
        for key in self.catalog["workflows"]:
            capture = f"synthetic evidence for {key}".encode()
            pin = sha256(capture).hexdigest()
            (self.artifacts / f"{pin}.blob").write_bytes(capture)
            cases[key] = {"status": "PASS", "sha256": pin}
        self.observed = {
            "schema": 1, "source": "fixture", "plan": asdict(self.plan), "instance": str(uuid4()), "generation": 1,
            "catalog_sha256": sha256(json.dumps(self.catalog, separators=(",", ":"), sort_keys=True).encode()).hexdigest(),
            "cases": cases,
        }

    def test_hundred_complete_fixtures_leave_runtime_and_licensing_open(self):
        result = assess_app_matrix(self.plan, self.catalog, self.observed, self.artifacts)
        self.assertTrue(result["coverage_met"])
        self.assertEqual("UNQUALIFIED", result["assessment"])
        self.assertEqual("NOT_RUN", result["guest_execution"])
        self.assertEqual("NOT_RUN", result["play_licensing"])
        self.assertEqual("NOT_RUN", result["certification"])
        self.observed["cases"].pop("app-99")
        result = assess_app_matrix(self.plan, self.catalog, self.observed, self.artifacts)
        self.assertFalse(result["coverage_met"])
        self.assertEqual("NOT_RUN", result["cases"]["app-99"])

    def test_workflow_duplication_and_capture_reuse_are_rejected(self):
        self.observed["cases"]["app-1"] = self.observed["cases"]["app-0"]
        with self.assertRaisesRegex(ValueError, "unique capture"):
            assess_app_matrix(self.plan, self.catalog, self.observed, self.artifacts)
        self.catalog["workflows"]["app-1"] = self.catalog["workflows"]["app-0"]
        with self.assertRaisesRegex(ValueError, "cannot count twice"):
            assess_app_matrix(self.plan, self.catalog, self.observed, self.artifacts)
