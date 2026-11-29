"""Create or recover an encrypted cold volume copy in an authorized offline workspace."""

import argparse
from contextlib import contextmanager
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import stat
import subprocess
import tempfile
from uuid import UUID

from launch_plan import digest, strict_json
from managed_images import sync_directory


CHUNK = 1024 * 1024
MAX_HEADER = 4096
MAX_VOLUME_BYTES = 256 * CHUNK  # Keep OpenSSL CMS decode memory bounded on the offline host.
STAGING_NAME = re.compile(r"\.backup-stage-[a-z0-9_]{8}")


@contextmanager
def regular_input(path: Path):
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(fd, "rb") as source:
        if not stat.S_ISREG(os.fstat(source.fileno()).st_mode):
            raise ValueError("Expected a regular file.")
        yield source


@contextmanager
def atomic_output(path: Path):
    if path.name == ".cold-backup.lock" or STAGING_NAME.fullmatch(path.name):
        raise ValueError("The output name is reserved by backup recovery.")
    parent = path.parent.stat()
    if path.parent.is_symlink() or parent.st_uid != os.getuid() or parent.st_mode & 0o077:
        raise ValueError("Use a private output directory with mode 0700.")
    descriptor = os.open(path.parent / ".cold-backup.lock", os.O_RDWR | os.O_CREAT | os.O_NOFOLLOW, 0o600)
    try:
        fcntl.flock(descriptor, fcntl.LOCK_EX)
        removed = False
        for entry in path.parent.iterdir():
            if STAGING_NAME.fullmatch(entry.name):
                saved = entry.lstat()
                if not stat.S_ISREG(saved.st_mode) or saved.st_uid != os.getuid() or saved.st_mode & 0o077:
                    raise ValueError("Unexpected staged file was preserved.")
                entry.unlink()
                removed = True
        if removed:
            sync_directory(path.parent)
        with publish_new_file(path) as output:
            yield output
    finally:
        os.close(descriptor)


@contextmanager
def publish_new_file(path: Path):
    if path.exists() or path.is_symlink():
        raise FileExistsError("The target already exists. Choose a new destination.")
    fd, name = tempfile.mkstemp(dir=path.parent, prefix=".backup-stage-")
    stage = Path(name)
    try:
        with os.fdopen(fd, "w+b") as output:
            yield output
            output.flush()
            os.fsync(output.fileno())
        os.link(stage, path)
        sync_directory(path.parent)
    finally:
        stage.unlink(missing_ok=True)


def metadata(instance: str, base: str) -> dict:
    if str(UUID(instance)) != instance or not digest(base):
        raise ValueError("Invalid source instance or base image digest.")
    return {"schema": 1, "instance": instance, "base_image_sha256": base}


def copy_exact(source, target, expected_size: int) -> str:
    content = hashlib.sha256()
    remaining = expected_size
    while chunk := source.read(min(remaining + 1, CHUNK)):
        remaining -= len(chunk)
        if remaining < 0:
            raise ValueError("Volume exceeded its recorded size.")
        content.update(chunk)
        target.write(chunk)
    if remaining:
        raise ValueError("Volume ended before its recorded size.")
    return content.hexdigest()


def export(volume: Path, archive: Path, recipient: Path, instance: str, base: str) -> str:
    scope = metadata(instance, base)
    with regular_input(volume) as source, atomic_output(archive) as output:
        size = os.fstat(source.fileno()).st_size
        if not 1 <= size <= MAX_VOLUME_BYTES:
            raise ValueError("Unsupported volume size.")
        expected = hashlib.file_digest(source, "sha256").hexdigest()
        source.seek(0)
        header = json.dumps({**scope, "size": size, "sha256": expected}).encode() + b"\n"
        command = ["openssl", "cms", "-encrypt", "-binary", "-stream", "-aes-256-gcm", "-outform", "DER", recipient]
        with subprocess.Popen(command, stdin=subprocess.PIPE, stdout=output, stderr=subprocess.DEVNULL) as child:
            try:
                with child.stdin as target:
                    target.write(header)
                    if copy_exact(source, target, size) != expected:
                        raise ValueError("The source volume changed during export.")
                if child.wait() != 0:
                    raise ValueError("Encryption failed.")
            except BaseException:
                child.kill()
                raise
        output.seek(0)
        return hashlib.file_digest(output, "sha256").hexdigest()


def restore(archive: Path, target: Path, recipient: Path, private_key: Path, cipher_pin: str,
            instance: str, base: str, quota: int = MAX_VOLUME_BYTES) -> None:
    scope = metadata(instance, base)
    if not digest(cipher_pin) or not 1 <= quota <= MAX_VOLUME_BYTES:
        raise ValueError("Invalid encrypted archive digest or restore quota.")
    with regular_input(archive) as source, atomic_output(target) as output:
        archive_size = os.fstat(source.fileno()).st_size
        if not 1 <= archive_size <= MAX_VOLUME_BYTES + MAX_VOLUME_BYTES // 100 + CHUNK:
            raise ValueError("Unsupported encrypted archive size.")
        if hashlib.file_digest(source, "sha256").hexdigest() != cipher_pin:
            raise ValueError("Encrypted archive digest differs from the trusted pin.")
        source.seek(0)
        command = ["openssl", "cms", "-decrypt", "-binary", "-inform", "DER", "-recip", recipient, "-inkey", private_key]
        with subprocess.Popen(command, stdin=source, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL) as child:
            try:
                header = child.stdout.readline(MAX_HEADER + 1)
                if not 1 <= len(header) <= MAX_HEADER or not header.endswith(b"\n"):
                    raise ValueError("The encrypted volume header is unreadable.")
                with tempfile.TemporaryDirectory(prefix="cyclone-cold-header-") as directory:
                    saved = Path(directory) / "header.json"
                    saved.write_bytes(header)
                    manifest = strict_json(saved)
                if set(manifest) != scope.keys() | {"size", "sha256"} or type(manifest["schema"]) is not int or any(
                    manifest.get(key) != value for key, value in scope.items()
                ):
                    raise ValueError("The backup does not match the authorized instance and base image.")
                size = manifest["size"]
                if type(size) is not int or not 1 <= size <= MAX_VOLUME_BYTES or not digest(manifest["sha256"]):
                    raise ValueError("The recorded volume size or digest is invalid.")
                if size > quota or size > shutil.disk_usage(target.parent).free:
                    raise ValueError("The restore exceeds its quota or available storage.")
                if copy_exact(child.stdout, output, size) != manifest["sha256"] or child.wait() != 0:
                    raise ValueError("The encrypted backup failed authentication or content verification.")
            except BaseException:
                child.kill()
                raise


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    protect = commands.add_parser("export")
    recover = commands.add_parser("restore")
    for command in (protect, recover):
        command.add_argument("--volume", type=Path, required=True)
        command.add_argument("--archive", type=Path, required=True)
        command.add_argument("--recipient", type=Path, required=True)
        command.add_argument("--instance", required=True)
        command.add_argument("--base-image-sha256", required=True)
    protect.add_argument("--confirmed-stopped", action="store_true", required=True)
    recover.add_argument("--private-key", type=Path, required=True)
    recover.add_argument("--archive-sha256", required=True)
    recover.add_argument("--quota-bytes", type=int, default=MAX_VOLUME_BYTES)
    args = parser.parse_args()
    try:
        if args.command == "export":
            pin = export(args.volume, args.archive, args.recipient, args.instance, args.base_image_sha256)
            print(json.dumps({"archive_sha256": pin, "guest_execution": "NOT_RUN"}))
        else:
            restore(args.archive, args.volume, args.recipient, args.private_key, args.archive_sha256,
                    args.instance, args.base_image_sha256, args.quota_bytes)
            print(json.dumps({"status": "RESTORED_NEW_VOLUME_FILE", "guest_execution": "NOT_RUN"}))
        return 0
    except (ValueError, OSError, RecursionError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    raise SystemExit(main())
