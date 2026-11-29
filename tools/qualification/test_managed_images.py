import errno
from datetime import date
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO
import json
from pathlib import Path
import subprocess
import ssl
import tempfile
import threading
import unittest
from urllib.error import HTTPError
from urllib.request import HTTPSHandler, ProxyHandler, build_opener
from unittest.mock import patch
import zipfile

from launch_plan import file_digest
from download_images import NoRedirect, download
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

    def test_signed_https_download_resumes_and_publishes_once(self):
        signed = self.signed(schema=2, source_url="https://publisher.example/image.zip")
        cache = self.root / "downloads"
        size = self.fields["size"]
        data = self.image.read_bytes()
        first = make_response(200, {"Content-Length": str(size)}, data[:17])
        second = make_response(206, {"Content-Length": str(size - 17), "Content-Range": f"bytes 17-{size - 1}/{size}"}, data[17:])
        args = cache, self.repository, signed, 4096, date(2026, 10, 1)
        with self.assertRaisesRegex(OSError, "retry to resume"):
            download(*args, opener=FixtureOpener(first))
        resumed = FixtureOpener(second)
        name = download(*args, opener=resumed)
        self.assertEqual("bytes=17-", resumed.request.get_header("Range"))
        self.assertEqual(file_digest(self.image), file_digest(self.repository / name / "image.bin"))
        self.assertEqual(name, download(*args, opener=FixtureOpener(None)))
        self.assertEqual([], list(cache.glob("*.part")))

    def test_bad_range_patch_or_manifest_url_never_publishes(self):
        with self.assertRaisesRegex(ValueError, "HTTPS URL"):
            self.signed(schema=2, source_url="http://publisher.example/image.zip")
        signed = self.signed(schema=2, source_url="https://publisher.example/image.zip")
        cache = self.root / "downloads"
        with self.assertRaisesRegex(ValueError, "patch date"):
            download(cache, self.repository, signed, 4096, date(2027, 1, 1), opener=FixtureOpener(None))
        cache.mkdir(mode=0o700)
        (cache / f"{signed['manifest_sha256']}.part").write_bytes(b"unfinished")
        bad_range = FixtureOpener(make_response(206, {"Content-Range": "bytes 0-10/11"}, b"incorrect"))
        with self.assertRaisesRegex(ValueError, "range"):
            download(cache, self.repository, signed, 4096, date(2026, 10, 1), opener=bad_range)
        self.assertFalse(self.repository.exists())

    def test_verified_loopback_https_transfer_rejects_redirect_before_publish(self):
        certificate = self.root / "https-fixture.pem"
        key = self.root / "https-fixture-key.pem"
        self.openssl("req", "-x509", "-newkey", "rsa:2048", "-noenc", "-days", "1", "-subj", "/CN=127.0.0.1",
                     "-addext", "subjectAltName=IP:127.0.0.1", "-keyout", key, "-out", certificate)
        data = self.image.read_bytes()

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                if self.path == "/redirect":
                    self.send_response(302)
                    self.send_header("Location", "/image")
                    self.end_headers()
                    return
                self.send_response(200)
                self.send_header("Content-Length", str(len(data)))
                self.end_headers()
                self.wfile.write(data)

            def log_message(self, format, *args):
                pass

        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
            tls.load_cert_chain(certificate, key)
            server.socket = tls.wrap_socket(server.socket, server_side=True)
            runner = threading.Thread(target=server.serve_forever, daemon=True)
            runner.start()
            try:
                source = f"https://127.0.0.1:{server.server_port}"
                context = ssl.create_default_context(cafile=str(certificate))
                opener = build_opener(ProxyHandler({}), HTTPSHandler(context=context), NoRedirect())
                cache, minimum = self.root / "downloads", date(2026, 10, 1)
                redirected = self.signed(schema=2, source_url=f"{source}/redirect")
                with self.assertRaises(HTTPError) as error:
                    download(cache, self.repository, redirected, 4096, minimum, opener=opener)
                self.assertEqual(302, error.exception.code)
                self.assertFalse(self.repository.exists())
                signed = self.signed(schema=2, source_url=f"{source}/image")
                name = download(cache, self.repository, signed, 4096, minimum, opener=opener)
                self.assertEqual(file_digest(self.image), file_digest(self.repository / name / "image.bin"))
            finally:
                server.shutdown()
                runner.join()


def make_response(status, headers, payload):
    response = BytesIO(payload)
    response.status = status
    response.headers = headers
    return response


class FixtureOpener:
    def __init__(self, response):
        self.response = response

    def open(self, request, timeout):
        assert self.response is not None, "Unexpected network request"
        self.request = request
        return self.response
