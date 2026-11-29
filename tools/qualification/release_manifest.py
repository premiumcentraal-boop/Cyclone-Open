"""Verify an owner-approved release manifest and an update-compatible pair of APKs."""

import argparse
import json
from pathlib import Path
import re
import subprocess

from launch_plan import digest, file_digest, strict_json
from signed_document import bounded_file, verify_signed_json


PACKAGE = "com.cyclone.open"
MIN_SDK = 33


def inspect_apk(apk: Path, build_tools: Path) -> tuple[str, int, int, str]:
    apk = apk.absolute()
    signed = subprocess.run([build_tools / "apksigner", "verify", "--print-certs", apk],
                            check=True, capture_output=True, text=True, timeout=60).stdout
    signers = re.findall(r"^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-f]{64})$", signed, re.M)
    if len(signers) != 1:
        raise ValueError("Expected one verified APK signer.")
    badging = subprocess.run([build_tools / "aapt", "dump", "badging", apk], check=True,
                             capture_output=True, text=True, timeout=60).stdout
    package = re.search(r"^package: name='([^']+)' versionCode='([0-9]+)'", badging, re.M)
    sdk = re.search(r"^sdkVersion:'([0-9]+)'$", badging, re.M)
    if not package or not sdk:
        raise ValueError("Package metadata could not be verified.")
    return package[1], int(package[2]), int(sdk[1]), signers[0]


def check_release(record: dict, previous: Path, candidate: Path, previous_report: Path, candidate_report: Path,
                  runtime_report: Path, owner_signer: str, inspect) -> dict:
    fields = {"schema", "package", "min_sdk", "signer_sha256", "previous", "candidate", "runtime_evidence_sha256",
              "image_sha256", "backend_sha256", "firmware_sha256", "key_sha256"}
    if set(record) != fields or type(record["schema"]) is not int or record["schema"] != 1:
        raise ValueError("Unsupported release manifest schema.")
    if record["package"] != PACKAGE or type(record["min_sdk"]) is not int or record["min_sdk"] != MIN_SDK:
        raise ValueError("Release package or Android minimum is outside the approved scope.")
    if not digest(owner_signer) or record["signer_sha256"] != owner_signer:
        raise ValueError("The release signer differs from the owner-approved pin.")
    runtime_fields = ("image_sha256", "backend_sha256", "firmware_sha256")
    if not all(digest(record[field]) for field in ("runtime_evidence_sha256", *runtime_fields)):
        raise ValueError("Release runtime, image or firmware pins are invalid.")
    if file_digest(runtime_report) != record["runtime_evidence_sha256"]:
        raise ValueError("Runtime evidence differs from the signed pin.")

    def check_candidate(fields, apk: Path, reports: Path) -> int:
        if not isinstance(fields, dict) or set(fields) != {"source_sha", "apk_sha256", "version_code"}:
            raise ValueError("Invalid release APK record.")
        if not isinstance(fields["source_sha"], str) or not re.fullmatch(r"[0-9a-f]{40}", fields["source_sha"]):
            raise ValueError("Invalid release source SHA.")
        version = fields["version_code"]
        if not digest(fields["apk_sha256"]) or type(version) is not int or not 1 <= version <= 2_147_483_647:
            raise ValueError("Invalid APK digest or version code.")
        expected = {"SOURCE_SHA": fields["source_sha"], "APK_SHA256": fields["apk_sha256"],
                    "APK_SIGNER_SHA256": owner_signer, "SIGNING_SCOPE": "OWNER_CI_KEY"}
        for name, value in expected.items():
            if bounded_file(reports / name, 256).decode("ascii").strip() != value:
                raise ValueError(f"Release evidence mismatch in {name}.")
        if file_digest(apk) != fields["apk_sha256"]:
            raise ValueError("APK bytes differ from the signed release pin.")
        if inspect(apk) != (PACKAGE, version, MIN_SDK, owner_signer):
            raise ValueError("Actual APK package, version or signer differs from approval.")
        return version

    previous_version = check_candidate(record["previous"], previous, previous_report)
    next_version = check_candidate(record["candidate"], candidate, candidate_report)
    if next_version <= previous_version:
        raise ValueError("A release update must increase the version code.")
    runtime = strict_json(runtime_report)
    expected_scope = {"schema": 1, "source_sha": record["candidate"]["source_sha"],
                      "apk_sha256": record["candidate"]["apk_sha256"], **{field: record[field] for field in runtime_fields}}
    if runtime != expected_scope or type(runtime["schema"]) is not int:
        raise ValueError("Runtime report scope differs from the release candidate.")
    return {"status": "VERIFIED_FOR_RELEASE_REVIEW", "previous_version": previous_version, "candidate_version": next_version,
            "guest_execution": "NOT_RUN", "owner_install_acceptance": "NOT_RUN", "publication": "NOT_RUN"}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    for field in ("manifest", "signature", "reviewer-key", "previous-apk", "candidate-apk", "previous-report",
                  "candidate-report", "runtime-report", "build-tools"):
        parser.add_argument(f"--{field}", type=Path, required=True)
    parser.add_argument("--owner-signer-sha256", required=True)
    parser.add_argument("--revoked-key", action="append", default=[])
    args = parser.parse_args()
    try:
        if not all(digest(pin) for pin in args.revoked_key):
            raise ValueError("Invalid release reviewer revocation pin.")
        signed = verify_signed_json(args.manifest, args.signature, args.reviewer_key, set(args.revoked_key))
        result = check_release(signed["record"], args.previous_apk, args.candidate_apk, args.previous_report,
                               args.candidate_report, args.runtime_report, args.owner_signer_sha256,
                               lambda apk: inspect_apk(apk, args.build_tools))
        print(json.dumps(result))
        return 0
    except (ValueError, OSError, RecursionError, subprocess.SubprocessError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    raise SystemExit(main())
