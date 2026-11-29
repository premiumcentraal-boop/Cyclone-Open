from datetime import datetime, timezone
import json
from pathlib import Path
import subprocess
import tempfile
import unittest

from launch_plan import LaunchPlan, file_digest
from play_rights import check_record
from signed_document import verify_signed_json


class SignedAcceptanceFixture:
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.private = self.root / "fixture-private.pem"
        self.public = self.root / "fixture-public.pem"
        self.record = self.root / "record.json"
        self.signature = self.root / "record.sig"
        self.openssl("genpkey", "-algorithm", "Ed25519", "-out", self.private)
        self.openssl("pkey", "-in", self.private, "-pubout", "-out", self.public)

    def openssl(self, *arguments):
        subprocess.run(["openssl", *arguments], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def sign(self, fields):
        self.record.write_text(json.dumps({**fields, "key_sha256": file_digest(self.public)}))
        self.openssl("pkeyutl", "-sign", "-inkey", self.private, "-rawin", "-in", self.record, "-out", self.signature)
        return verify_signed_json(self.record, self.signature, self.public, set())["record"]


class PlayRightsIntakeTest(SignedAcceptanceFixture, unittest.TestCase):
    def setUp(self):
        super().setUp()
        self.authority = self.root / "written-evidence.txt"
        self.authority.write_bytes(b"Synthetic authority fixture")
        self.plan = LaunchPlan(1, "cuttlefish", "lab-build", "arm64", 35, "a" * 64, "b" * 64, "cyclone-smoke-v1")
        self.fields = {
            "schema": 1, "backend": self.plan.backend, "image_sha256": self.plan.image_sha256,
            "backend_sha256": self.plan.host_sha256, "decision": "QUALIFICATION_ONLY",
            "authority_evidence_sha256": file_digest(self.authority), "reviewed_at": "2026-11-28T00:00:00Z",
            "valid_until": "2026-11-30T00:00:00Z",
        }
        self.now = datetime(2026, 11, 29, tzinfo=timezone.utc)

    def test_signed_intake_never_promotes_play_or_guest_acceptance(self):
        result = check_record(self.plan, self.sign(self.fields), self.authority, self.now)
        self.assertEqual("REVIEWED_RECORD_VERIFIED", result["record_status"])
        self.assertEqual("QUALIFICATION_ONLY", result["declared_decision"])
        self.assertEqual("NOT_RUN", result["play_licensing"])
        self.assertEqual("NOT_RUN", result["guest_execution"])
        self.assertEqual("NOT_RUN", result["certification"])

    def test_rejects_tampering_expiry_mismatched_runtime_or_authority_decision(self):
        verified = self.sign(self.fields)
        with self.assertRaisesRegex(ValueError, "validity"):
            check_record(self.plan, verified, self.authority, datetime(2026, 11, 30, tzinfo=timezone.utc))
        with self.assertRaisesRegex(ValueError, "pinned runtime"):
            check_record(self.plan, self.sign({**self.fields, "image_sha256": "e" * 64}), self.authority, self.now)
        self.authority.write_bytes(b"Changed authority evidence")
        with self.assertRaisesRegex(ValueError, "signed pin"):
            check_record(self.plan, verified, self.authority, self.now)
        self.record.write_bytes(self.record.read_bytes() + b"\n")
        with self.assertRaisesRegex(ValueError, "signature could not"):
            verify_signed_json(self.record, self.signature, self.public, set())
