"""Validate a reviewer-signed Play rights record for review on an authorized runtime."""

import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import subprocess

from launch_plan import LaunchPlan, digest, file_digest, strict_json
from signed_document import verify_signed_json


DECISIONS = {"DISTRIBUTION_APPROVED", "QUALIFICATION_ONLY", "AOSP_ONLY", "DENIED"}


def time_field(value: object) -> datetime:
    if not isinstance(value, str) or not value.endswith("Z"):
        raise ValueError("Rights timestamps must use UTC.")
    parsed = datetime.fromisoformat(value)
    if parsed.isoformat(timespec="seconds").replace("+00:00", "Z") != value:
        raise ValueError("Rights timestamps must use canonical UTC seconds.")
    return parsed


def check_record(plan: LaunchPlan, record: dict, authority: Path, now: datetime) -> dict:
    fields = {"schema", "backend", "image_sha256", "backend_sha256", "decision", "reviewed_at", "valid_until",
              "authority_evidence_sha256", "key_sha256"}
    if set(record) != fields or type(record["schema"]) is not int or record["schema"] != 1:
        raise ValueError("Unsupported rights schema.")
    if (record["backend"], record["image_sha256"], record["backend_sha256"]) != (plan.backend, plan.image_sha256, plan.host_sha256):
        raise ValueError("Rights record does not match the pinned runtime and image.")
    decision = record["decision"]
    if not isinstance(decision, str) or decision not in DECISIONS:
        raise ValueError("Invalid reviewed permission.")
    reviewed, until = time_field(record["reviewed_at"]), time_field(record["valid_until"])
    if not reviewed <= now < until:
        raise ValueError("Rights evidence is outside its validity interval.")
    pin = record["authority_evidence_sha256"]
    if not digest(pin) or file_digest(authority) != pin:
        raise ValueError("Written authority evidence does not match its signed pin.")
    return {"record_status": "REVIEWED_RECORD_VERIFIED", "declared_decision": decision,
            "guest_execution": "NOT_RUN", "play_licensing": "NOT_RUN", "certification": "NOT_RUN"}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    for field in ("plan", "record", "signature", "reviewer-key", "authority-evidence"):
        parser.add_argument(f"--{field}", type=Path, required=True)
    parser.add_argument("--revoked-key", action="append", default=[])
    args = parser.parse_args()
    try:
        if not all(digest(key) for key in args.revoked_key):
            raise ValueError("Invalid reviewer revocation pin.")
        signed = verify_signed_json(args.record, args.signature, args.reviewer_key, set(args.revoked_key))
        plan = LaunchPlan(**strict_json(args.plan))
        print(json.dumps(check_record(plan, signed["record"], args.authority_evidence, datetime.now(timezone.utc))))
        return 0
    except (ValueError, OSError, TypeError, RecursionError, subprocess.SubprocessError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    raise SystemExit(main())
