from datetime import datetime, timezone
import json
from pathlib import Path
import subprocess
import tempfile
import unittest

from launch_plan import LaunchPlan, file_digest
from play_rights import check_record
from release_manifest import PACKAGE, check_release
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


class ReleaseManifestTest(SignedAcceptanceFixture, unittest.TestCase):
    def setUp(self):
        super().setUp()
        self.signer = "d" * 64
        self.runtime = self.root / "runtime-evidence.blob"
        self.previous, self.previous_report, previous = self.candidate("previous", 3, "a" * 40)
        self.next, self.next_report, candidate = self.candidate("candidate", 4, "b" * 40)
        self.pins = {"image_sha256": "1" * 64, "backend_sha256": "2" * 64, "firmware_sha256": "3" * 64}
        self.runtime.write_text(json.dumps({"schema": 1, "source_sha": candidate["source_sha"],
                                            "apk_sha256": candidate["apk_sha256"], **self.pins}))
        self.fields = {"schema": 1, "package": PACKAGE, "min_sdk": 33, "signer_sha256": self.signer,
                       "previous": previous, "candidate": candidate, "runtime_evidence_sha256": file_digest(self.runtime),
                       **self.pins}

    def candidate(self, name, version, source):
        apk = self.root / f"{name}.apk"
        apk.write_bytes(f"Synthetic APK bytes {version}".encode())
        reports = self.root / f"{name}-report"
        reports.mkdir()
        fields = {"source_sha": source, "apk_sha256": file_digest(apk), "version_code": version}
        for filename, value in {"SOURCE_SHA": source, "APK_SHA256": fields["apk_sha256"],
                                "APK_SIGNER_SHA256": self.signer, "SIGNING_SCOPE": "OWNER_CI_KEY"}.items():
            (reports / filename).write_text(value + "\n")
        return apk, reports, fields

    def assess(self, fields=None, inspect=None):
        def inspection(apk):
            record = (fields or self.fields)["previous" if apk == self.previous else "candidate"]
            return PACKAGE, record["version_code"], 33, self.signer

        return check_release(self.sign(fields or self.fields), self.previous, self.next, self.previous_report,
                             self.next_report, self.runtime, self.signer, inspect or inspection)

    def test_verified_pair_is_review_evidence_and_does_not_publish(self):
        result = self.assess()
        self.assertEqual("VERIFIED_FOR_RELEASE_REVIEW", result["status"])
        self.assertEqual((3, 4), (result["previous_version"], result["candidate_version"]))
        self.assertEqual("NOT_RUN", result["guest_execution"])
        self.assertEqual("NOT_RUN", result["owner_install_acceptance"])
        self.assertEqual("NOT_RUN", result["publication"])

    def test_rejects_test_signer_changed_digest_and_downgrade(self):
        (self.next_report / "SIGNING_SCOPE").write_text("TEST_BUILD_KEY\n")
        with self.assertRaisesRegex(ValueError, "SIGNING_SCOPE"):
            self.assess()
        (self.next_report / "SIGNING_SCOPE").write_text("OWNER_CI_KEY\n")
        self.next.write_bytes(b"Changed APK")
        with self.assertRaisesRegex(ValueError, "APK bytes"):
            self.assess()
        self.next.write_bytes(b"Synthetic APK bytes 4")
        with self.assertRaisesRegex(ValueError, "version code"):
            self.assess({**self.fields, "candidate": {**self.fields["candidate"], "version_code": 2}})

    def test_real_package_signer_and_runtime_pins_are_separate(self):
        with self.assertRaisesRegex(ValueError, "Actual APK"):
            self.assess(inspect=lambda apk: (PACKAGE, 3, 33, "e" * 64))
        self.runtime.write_bytes(b"Different evidence")
        with self.assertRaisesRegex(ValueError, "Runtime evidence"):
            self.assess()
        self.runtime.write_text(json.dumps({"schema": 1, "source_sha": "a" * 40,
                                            "apk_sha256": self.fields["candidate"]["apk_sha256"], **self.pins}))
        with self.assertRaisesRegex(ValueError, "Runtime report scope"):
            self.assess({**self.fields, "runtime_evidence_sha256": file_digest(self.runtime)})
