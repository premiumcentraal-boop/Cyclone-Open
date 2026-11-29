import errno
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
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

    def test_quota_and_disk_full_preserve_previous_files_and_archive(self):
        other = self.root / "committed.img"
        other.write_bytes(b"retain")
        with self.assertRaisesRegex(ValueError, "quota"):
            restore(self.archive, self.target, self.certificate, self.key, self.pin, self.instance, self.base, quota=1)

        def fail_after_partial_write(source, output, size):
            output.write(source.read(min(size, 16)))
            raise OSError(errno.ENOSPC, "fixture disk full")

        with patch("cold_backup.copy_exact", side_effect=fail_after_partial_write), self.assertRaises(OSError):
            self.recover()
        self.assertFalse(self.target.exists())
        self.assertEqual(b"retain", other.read_bytes())
        self.assertEqual(self.pin, file_digest(self.archive))
        self.assertEqual([], list(self.root.glob(".backup-stage-*")))
        self.recover()
        self.assertEqual(self.source.read_bytes(), self.target.read_bytes())

    def test_abrupt_writer_exit_leaves_no_committed_target_and_releases_lock(self):
        program = """
import os
from pathlib import Path
import sys
from cold_backup import atomic_output

with atomic_output(Path(sys.argv[1])) as output:
    output.write(b"Interrupted restore fixture")
    output.flush()
    os.fsync(output.fileno())
    os._exit(86)
"""
        result = subprocess.run([sys.executable, "-B", "-c", program, self.target], cwd=Path(__file__).parent, timeout=15)
        self.assertEqual(86, result.returncode)
        self.assertFalse(self.target.exists())
        self.assertEqual(1, len(list(self.root.glob(".backup-stage-*"))))
        self.recover()
        self.assertEqual([], list(self.root.glob(".backup-stage-*")))
        self.assertEqual(self.source.read_bytes(), self.target.read_bytes())
        self.assertEqual(self.pin, file_digest(self.archive))
