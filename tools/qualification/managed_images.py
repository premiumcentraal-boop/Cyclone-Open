"""Verify owner-trusted signed image manifests and stage bounded, immutable local copies."""

import argparse
from contextlib import contextmanager
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile
from datetime import date
from urllib.parse import urlsplit

from launch_plan import digest, file_digest, strict_json


GIB = 1024 ** 3
MAX_IMAGE_BYTES = 16 * GIB
FORMATS = {"cuttlefish": {"cuttlefish-zip"}, "avf": {"android-boot"}}
RECORD_FILES = {"image.bin", "manifest.json", "manifest.sig"}


def bounded_file(path: Path, limit: int) -> bytes:
    if path.is_symlink() or not path.is_file():
        raise ValueError("Expected a regular file.")
    with path.open("rb") as source:
        data = source.read(limit + 1)
    if not data or len(data) > limit:
        raise ValueError("File size is outside the allowed range.")
    return data


def verify_manifest(manifest: Path, signature: Path, public_key: Path, revoked: set[str]) -> dict:
    raw = bounded_file(manifest, 65_536)
    sig = bounded_file(signature, 64)
    key = bounded_file(public_key, 8192)
    key_pin = hashlib.sha256(key).hexdigest()
    if len(sig) != 64 or key_pin in revoked:
        raise ValueError("Signature size or publisher trust is invalid.")
    # Check and parse the same immutable byte copies, including the configured trusted key.
    with tempfile.TemporaryDirectory(prefix="cyclone-manifest-") as directory:
        root = Path(directory)
        payload, detached, trusted = root / "manifest.json", root / "manifest.sig", root / "trusted.pem"
        payload.write_bytes(raw)
        detached.write_bytes(sig)
        trusted.write_bytes(key)
        verified = subprocess.run([
            "openssl", "pkeyutl", "-verify", "-pubin", "-rawin", "-inkey", trusted,
            "-in", payload, "-sigfile", detached,
        ], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=10, check=False)
        if verified.returncode:
            raise ValueError("The publisher signature could not be verified.")
        record = strict_json(payload)
    fields = {"schema", "id", "api", "abi", "backend", "format", "size", "sha256", "key_sha256", "patch", "license", "build"}
    schema = record.get("schema")
    if type(schema) is not int or schema not in (1, 2) or set(record) != (fields | {"source_url"} if schema == 2 else fields):
        raise ValueError("Unsupported manifest schema.")
    if schema == 2:
        source = record["source_url"]
        if not isinstance(source, str) or not source.isascii() or any(character.isspace() or ord(character) < 32 for character in source):
            raise ValueError("Invalid signed HTTPS source.")
        url = urlsplit(source)
        if url.scheme != "https" or not url.hostname or url.username is not None or url.query or url.fragment:
            raise ValueError("The signed source requires a direct HTTPS URL without credentials or a query.")
    if record["key_sha256"] != key_pin or not digest(record["sha256"]):
        raise ValueError("Manifest key or image digest is invalid.")
    backend = record["backend"]
    if not isinstance(backend, str) or backend not in FORMATS or record["format"] not in tuple(FORMATS[backend]):
        raise ValueError("Image format and backend are incompatible.")
    if record["abi"] not in ("arm64", "x86_64") or (backend == "avf" and record["abi"] != "arm64"):
        raise ValueError("Unsupported image ABI.")
    if type(record["api"]) is not int or not 33 <= record["api"] <= 36:
        raise ValueError("Unsupported Android API.")
    if type(record["size"]) is not int or not 1 <= record["size"] <= MAX_IMAGE_BYTES:
        raise ValueError("Invalid image size.")
    for name in ("id", "build", "license"):
        if not isinstance(record[name], str) or not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9.+_-]{0,79}", record[name]):
            raise ValueError(f"Invalid {name} field.")
    if not isinstance(record["patch"], str) or date.fromisoformat(record["patch"]).isoformat() != record["patch"]:
        raise ValueError("Invalid security patch date.")
    return {"record": record, "raw": raw, "signature": sig, "manifest_sha256": hashlib.sha256(raw).hexdigest()}


def verify_image(path: Path, record: dict) -> None:
    if path.is_symlink() or not path.is_file():
        raise ValueError("Expected a regular image file.")
    if path.stat().st_size != record["size"] or file_digest(path) != record["sha256"]:
        raise ValueError("Image size or digest does not match the manifest.")
    if record["format"] == "cuttlefish-zip":
        valid = zipfile.is_zipfile(path)
    else:
        with path.open("rb") as image:
            valid = record["size"] >= 4096 and image.read(8) == b"ANDROID!"
    if not valid:
        raise ValueError("Image container does not match its declared format.")


def sync_directory(path: Path) -> None:
    descriptor = os.open(path, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)
    try:
        os.fsync(descriptor)
    finally:
        os.close(descriptor)


@contextmanager
def locked(root: Path):
    root.mkdir(mode=0o700, exist_ok=True)
    if root.is_symlink() or not root.is_dir() or root.stat().st_mode & 0o077:
        raise ValueError("Use an app-private repository directory with mode 0700.")
    descriptor = os.open(root / ".lock", os.O_RDWR | os.O_CREAT | os.O_NOFOLLOW, 0o600)
    try:
        fcntl.flock(descriptor, fcntl.LOCK_EX)
        yield
    finally:
        os.close(descriptor)


def occupied_bytes(root: Path) -> int:
    total = 0
    for entry in root.iterdir():
        if entry.name == ".lock":
            continue
        if entry.is_symlink() or not entry.is_dir():
            raise ValueError("Unexpected entry in the image repository.")
        files = {path.name: path for path in entry.iterdir()}
        if any(path.is_symlink() or not path.is_file() for path in files.values()):
            raise ValueError("Unexpected image repository contents were preserved.")
        if re.fullmatch(r"\.pending-[a-z0-9_]{8}", entry.name) and files.keys() <= RECORD_FILES:
            shutil.rmtree(entry)
            sync_directory(root)
        elif digest(entry.name) and files.keys() == RECORD_FILES:
            total += files["image.bin"].stat().st_size
        else:
            raise ValueError("Unexpected image repository contents were preserved.")
    return total


def copy_image(source: Path, target: Path, expected_size: int) -> None:
    if source.is_symlink() or not source.is_file():
        raise ValueError("Expected a regular image file.")
    with source.open("rb") as stream, target.open("xb") as output:
        remaining = expected_size
        while chunk := stream.read(min(remaining + 1, 1024 * 1024)):
            remaining -= len(chunk)
            if remaining < 0:
                raise ValueError("Image exceeds its signed byte count.")
            output.write(chunk)
        if remaining:
            raise ValueError("Image is shorter than its signed byte count.")
        output.flush()
        os.fchmod(output.fileno(), 0o400)
        os.fsync(output.fileno())


def stage(root: Path, manifest: dict, image: Path, quota: int) -> str:
    record = manifest["record"]
    name = manifest["manifest_sha256"]
    if not digest(name) or hashlib.sha256(manifest["raw"]).hexdigest() != name:
        raise ValueError("Invalid managed manifest digest.")
    with locked(root):
        used = occupied_bytes(root)
        published = root / name
        if published.exists():
            saved_manifest = bounded_file(published / "manifest.json", 65_536)
            saved_signature = bounded_file(published / "manifest.sig", 64)
            if saved_manifest != manifest["raw"] or saved_signature != manifest["signature"]:
                raise ValueError("The existing managed manifest differs from the trusted record.")
            verify_image(published / "image.bin", record)
            return name
        if record["size"] > quota - used or record["size"] > shutil.disk_usage(root).free:
            raise ValueError("The managed image does not fit the configured quota and available storage.")
        staging = Path(tempfile.mkdtemp(dir=root, prefix=".pending-"))
        try:
            copy_image(image, staging / "image.bin", record["size"])
            verify_image(staging / "image.bin", record)
            for filename, data in (("manifest.json", manifest["raw"]), ("manifest.sig", manifest["signature"])):
                with (staging / filename).open("xb") as output:
                    output.write(data)
                    output.flush()
                    os.fchmod(output.fileno(), 0o400)
                    os.fsync(output.fileno())
            sync_directory(staging)
            staging.rename(published)
            sync_directory(root)
        finally:
            if staging.exists():
                shutil.rmtree(staging)
    return name


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--signature", type=Path, required=True)
    parser.add_argument("--trusted-publisher", type=Path, required=True)
    parser.add_argument("--revoked-key", action="append", default=[])
    parser.add_argument("--image", type=Path, required=True)
    parser.add_argument("--repository", type=Path)
    parser.add_argument("--quota-bytes", type=int, default=MAX_IMAGE_BYTES)
    args = parser.parse_args()
    try:
        if not 0 < args.quota_bytes <= 64 * GIB or not all(digest(key) for key in args.revoked_key):
            raise ValueError("Invalid quota or revoked key digest.")
        manifest = verify_manifest(args.manifest, args.signature, args.trusted_publisher, set(args.revoked_key))
        if args.repository:
            stage(args.repository, manifest, args.image, args.quota_bytes)
        else:
            verify_image(args.image, manifest["record"])
        print(json.dumps({"manifest_sha256": manifest["manifest_sha256"],
                          "status": "MANAGED" if args.repository else "VERIFIED_BYTES", "guest_execution": "NOT_RUN"}))
        return 0
    except (OSError, ValueError, RecursionError, subprocess.SubprocessError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    raise SystemExit(main())
