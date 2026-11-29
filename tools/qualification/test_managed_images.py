import errno
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import zipfile

from launch_plan import file_digest
from managed_images import stage, verify_image, verify_manifest


class ManagedImagesTest(unittest.TestCase):
    def setUp(self):
        workspace = tempfile.TemporaryDirectory()
        self.addCleanup(workspace.cleanup)
        self.root = Path(workspace.name)
        self.private = self.root / "fixture-private.pem"
        self.public = self.root / "fixture-public.pem"
        self.manifest = self.root / "manifest.json"
        self.signature = self.root / "manifest.sig"
        self.image = self.root / "fixture.zip"
        self.repository = self.root / "repository"
        self.openssl("genpkey", "-algorithm", "Ed25519", "-out", self.private)
        self.openssl("pkey", "-in", self.private, "-pubout", "-out", self.public)
        with zipfile.ZipFile(self.image, "w") as archive:
            archive.writestr("fixture.txt", "Synthetic bytes only")
        self.fields = {
            "schema": 1, "id": "fixture", "api": 35, "abi": "arm64", "backend": "cuttlefish",
            "format": "cuttlefish-zip", "size": self.image.stat().st_size, "sha256": file_digest(self.image),
            "key_sha256": file_digest(self.public), "patch": "2026-11-05", "license": "Apache-2.0", "build": "fixture",
        }

    def openssl(self, *arguments):
        subprocess.run(["openssl", *arguments], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    def signed(self, **updates):
        self.manifest.write_text(json.dumps(self.fields | updates))
        self.openssl("pkeyutl", "-sign", "-inkey", self.private, "-rawin", "-in", self.manifest, "-out", self.signature)
        return verify_manifest(self.manifest, self.signature, self.public, set())

    def test_rejects_modified_revoked_or_incompatible_manifest(self):
        self.signed()
        self.manifest.write_text(self.manifest.read_text() + "\n")
        with self.assertRaisesRegex(ValueError, "signature"):
            verify_manifest(self.manifest, self.signature, self.public, set())
        self.signed()
        with self.assertRaisesRegex(ValueError, "publisher trust"):
            verify_manifest(self.manifest, self.signature, self.public, {file_digest(self.public)})
        with self.assertRaisesRegex(ValueError, "incompatible"):
            self.signed(backend="avf")

    def test_stages_valid_bytes_and_rechecks_existing_copy(self):
        manifest = self.signed()
        name = stage(self.repository, manifest, self.image, 4096)
        managed = self.repository / name / "image.bin"
        self.assertEqual(file_digest(managed), self.fields["sha256"])
        self.assertEqual(0, managed.stat().st_mode & 0o222)
        self.assertEqual(name, stage(self.repository, manifest, self.image, 4096))
        managed.chmod(0o600)
        managed.write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "digest"):
            stage(self.repository, manifest, self.image, 4096)

    def test_cleans_interrupted_staging_and_preserves_existing_record_on_disk_failure(self):
        original = stage(self.repository, self.signed(), self.image, 4096)
        pending = self.repository / ".pending-abcdef12"
        pending.mkdir()
        (pending / "image.bin").write_bytes(b"unfinished")
        manifest = self.signed(id="fixture-next")
        with self.assertRaisesRegex(ValueError, "quota"):
            stage(self.repository, manifest, self.image, 1)
        self.assertFalse(pending.exists())

        def disk_full(_, target, __):
            target.write_bytes(b"partial")
            raise OSError(errno.ENOSPC, "fixture disk full")

        with patch("managed_images.copy_image", side_effect=disk_full), self.assertRaises(OSError):
            stage(self.repository, manifest, self.image, 4096)
        self.assertEqual([".lock", original], sorted(path.name for path in self.repository.iterdir()))
        self.assertEqual(file_digest(self.repository / original / "image.bin"), self.fields["sha256"])

    def test_signature_cannot_make_mismatched_container_pass(self):
        self.image.write_bytes(b"plain bytes")
        manifest = self.signed(size=self.image.stat().st_size, sha256=file_digest(self.image))
        with self.assertRaisesRegex(ValueError, "container"):
            verify_image(self.image, manifest["record"])
