from pathlib import Path
import subprocess
import tempfile
import unittest
from uuid import uuid4

from cold_backup import export, restore
from launch_plan import file_digest


class ColdBackupTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        directory = tempfile.TemporaryDirectory()
        cls.addClassCleanup(directory.cleanup)
        cls.certificate = Path(directory.name) / "fixture-cert.pem"
        cls.key = Path(directory.name) / "fixture-key.pem"
        subprocess.run([
            "openssl", "req", "-x509", "-newkey", "rsa:2048", "-noenc", "-days", "1", "-subj", "/CN=Fixture",
            "-keyout", cls.key, "-out", cls.certificate,
        ], check=True, capture_output=True)

    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.root = Path(directory.name)
        self.instance = str(uuid4())
        self.base = "a" * 64
        self.source = self.root / "source.img"
        self.target = self.root / "target.img"
        self.archive = self.root / "cold.der"
        self.source.write_bytes(b"Synthetic private marker\x00\xff" * 16384)
        self.pin = export(self.source, self.archive, self.certificate, self.instance, self.base)

    def recover(self, pin=None, base=None):
        restore(self.archive, self.target, self.certificate, self.key, pin or self.pin, self.instance, base or self.base)

    def test_restores_exact_bytes_to_a_new_file_and_clears_private_staging(self):
        orphan = self.root / ".backup-stage-abcdef00"
        orphan.touch(mode=0o600)
        self.assertNotIn(b"Synthetic private marker", self.archive.read_bytes())
        self.recover()
        self.assertFalse(orphan.exists())
        self.assertEqual(self.source.read_bytes(), self.target.read_bytes())
        with self.assertRaises(FileExistsError):
            self.recover()
        self.assertEqual(self.source.read_bytes(), self.target.read_bytes())

    def test_rejects_wrong_scope_and_tampering_without_publish(self):
        with self.assertRaisesRegex(ValueError, "authorized instance and base image"):
            self.recover(base="b" * 64)
        encoded = bytearray(self.archive.read_bytes())
        encoded[len(encoded) // 2] ^= 1
        self.archive.write_bytes(encoded)
        with self.assertRaisesRegex(ValueError, "trusted pin"):
            self.recover()
        with self.assertRaises(ValueError):
            self.recover(pin=file_digest(self.archive))
        self.assertFalse(self.target.exists())
        self.assertEqual([], list(self.root.glob(".backup-stage-*")))
