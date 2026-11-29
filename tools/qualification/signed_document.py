"""Read a bounded JSON document after detached Ed25519 verification."""

import hashlib
from pathlib import Path
import subprocess
import tempfile

from launch_plan import strict_json


def bounded_file(path: Path, limit: int) -> bytes:
    if path.is_symlink() or not path.is_file():
        raise ValueError("Expected a regular file.")
    with path.open("rb") as source:
        data = source.read(limit + 1)
    if not data or len(data) > limit:
        raise ValueError("File size is outside the allowed range.")
    return data


def verify_signed_json(document: Path, signature: Path, public_key: Path, revoked: set[str]) -> dict:
    raw = bounded_file(document, 65_536)
    detached = bounded_file(signature, 64)
    key = bounded_file(public_key, 8192)
    key_pin = hashlib.sha256(key).hexdigest()
    if len(detached) != 64 or key_pin in revoked:
        raise ValueError("Signature size or publisher trust is invalid.")
    with tempfile.TemporaryDirectory(prefix="cyclone-signed-") as directory:
        root = Path(directory)
        payload, signed, trusted = root / "record.json", root / "record.sig", root / "trusted.pem"
        payload.write_bytes(raw)
        signed.write_bytes(detached)
        trusted.write_bytes(key)
        verified = subprocess.run([
            "openssl", "pkeyutl", "-verify", "-pubin", "-rawin", "-inkey", trusted,
            "-in", payload, "-sigfile", signed,
        ], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=10, check=False)
        if verified.returncode:
            raise ValueError("The publisher signature could not be verified.")
        record = strict_json(payload)
    if record.get("key_sha256") != key_pin:
        raise ValueError("Document key does not match the trusted PEM.")
    return {"record": record, "raw": raw, "signature": detached, "sha256": hashlib.sha256(raw).hexdigest()}
