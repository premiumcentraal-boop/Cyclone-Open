"""Resume an explicit publisher-signed HTTPS image into the managed reference repository."""

import argparse
from datetime import date
import http.client
import json
import os
from pathlib import Path
import shutil
import subprocess
import time
import urllib.error
import urllib.request

from launch_plan import digest
from managed_images import GIB, MAX_IMAGE_BYTES, locked, stage, sync_directory, verify_image, verify_manifest


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, request, handle, code, message, headers, new_url):
        return None


def download(cache: Path, repository: Path, manifest: dict, quota: int, minimum_patch: date, opener=None) -> str:
    record = manifest["record"]
    name, size = manifest["manifest_sha256"], record["size"]
    if record["schema"] != 2 or not digest(name):
        raise ValueError("A signed v2 download source is required.")
    if date.fromisoformat(record["patch"]) < minimum_patch:
        raise ValueError("Image patch date is older than the configured minimum.")
    cache_path, repo_path = cache.resolve(), repository.resolve()
    if cache_path == repo_path or cache_path in repo_path.parents or repo_path in cache_path.parents:
        raise ValueError("Use separate private cache and repository directories.")
    if (repository / name).exists():
        return stage(repository, manifest, repository / name / "image.bin", quota)
    with locked(cache):
        part = cache / f"{name}.part"
        used = 0
        for entry in cache.iterdir():
            if entry.name == ".lock":
                continue
            if entry.is_symlink() or not entry.is_file() or entry.suffix != ".part" or not digest(entry.stem):
                raise ValueError("Unexpected download cache entry was preserved.")
            used += entry.stat().st_size
        offset = part.stat().st_size if part.exists() else 0
        if offset > size or used - offset + size > quota or size - offset > shutil.disk_usage(cache).free:
            raise ValueError("The download does not fit the signed size or cache budget.")
        if offset < size:
            fetch(record, part, offset, opener or urllib.request.build_opener(NoRedirect()))
        try:
            verify_image(part, record)
        except ValueError:
            part.unlink()
            sync_directory(cache)
            raise
        published = stage(repository, manifest, part, quota)
        part.unlink()
        sync_directory(cache)
        return published


def fetch(record: dict, part: Path, offset: int, opener) -> None:
    size = record["size"]
    headers = {"Accept-Encoding": "identity"}
    if offset:
        headers["Range"] = f"bytes={offset}-"
    request = urllib.request.Request(record["source_url"], headers=headers)
    deadline = time.monotonic() + 1800
    with opener.open(request, timeout=20) as response:
        encoding = response.headers.get("Content-Encoding", "identity").lower()
        if response.status == 200:
            start = 0
        elif offset and response.status == 206 and response.headers.get("Content-Range") == f"bytes {offset}-{size - 1}/{size}":
            start = offset
        else:
            raise ValueError("The publisher returned an inconsistent status or range.")
        if encoding != "identity" or response.headers.get("Content-Length") != str(size - start):
            raise ValueError("Unexpected signed download length or content encoding.")
        flags = os.O_WRONLY | os.O_CREAT | os.O_NOFOLLOW | (os.O_APPEND if start else os.O_TRUNC)
        descriptor = os.open(part, flags, 0o600)
        try:
            with os.fdopen(descriptor, "ab" if start else "wb") as output:
                remaining = size - start
                while remaining:
                    if time.monotonic() >= deadline:
                        raise TimeoutError("Image download exceeded its time budget.")
                    chunk = response.read(min(remaining, 1024 * 1024))
                    if not chunk:
                        raise OSError("Image response ended before the signed byte count; retry to resume.")
                    if len(chunk) > remaining:
                        raise ValueError("Image response exceeded the signed byte count.")
                    output.write(chunk)
                    remaining -= len(chunk)
                output.flush()
                os.fsync(output.fileno())
        finally:
            sync_directory(part.parent)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    for argument in ("manifest", "signature", "trusted-publisher", "cache", "repository"):
        parser.add_argument(f"--{argument}", type=Path, required=True)
    parser.add_argument("--minimum-patch", type=date.fromisoformat, required=True)
    parser.add_argument("--revoked-key", action="append", default=[])
    parser.add_argument("--quota-bytes", type=int, default=MAX_IMAGE_BYTES)
    args = parser.parse_args()
    try:
        if not 0 < args.quota_bytes <= 64 * GIB or not all(digest(key) for key in args.revoked_key):
            raise ValueError("Invalid quota or revoked publisher digest.")
        approved = verify_manifest(args.manifest, args.signature, args.trusted_publisher, set(args.revoked_key))
        published = download(args.cache, args.repository, approved, args.quota_bytes, args.minimum_patch)
        print(json.dumps({"manifest_sha256": published, "status": "MANAGED", "guest_execution": "NOT_RUN"}))
        return 0
    except (OSError, ValueError, http.client.HTTPException, subprocess.SubprocessError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    raise SystemExit(main())
