#!/usr/bin/env python3
"""Fail-closed metadata check for a single-signer AutoClick migration APK."""
import argparse
import os
from pathlib import Path
import re
import sys

PACKAGE = "com.projectmanagerpro.compat"
HEX = re.compile(r"[0-9a-fA-F]{64}")
CERT = re.compile(
    r"(Signer #1|(?:V1|V2|V3(?:\.1|\.2)?|V4) Signer(?: #1)?):?"
    r" certificate SHA-256 digest:\s*([0-9a-fA-F]{64})\s*"
)


class GateError(ValueError):
    """Fixed diagnostic only; never include report or environment contents."""


def verify_cert(report, pin):
    if not isinstance(pin, str) or not re.fullmatch(r"[a-f0-9]{64}", pin):
        raise GateError("EXPECTED_PIN_INVALID")
    lines = report.splitlines()
    counts = [line for line in lines if line.startswith("Number of signers:")]
    if len(counts) != 1 or not re.fullmatch(r"Number of signers:\s*1\s*", counts[0]):
        raise GateError("SIGNER_COUNT")
    if not any(re.fullmatch(r"Verified using v[23](?:\.\d+)? scheme .*:\s*true\s*", line)
               for line in lines):
        raise GateError("MODERN_SIGNATURE_MISSING")
    labels = set()
    for line in lines:
        if "certificate SHA-256 digest:" not in line:
            continue
        match = CERT.fullmatch(line)
        if not match:
            raise GateError("SIGNER_REPORT_FORMAT")
        label, digest = match.groups()
        # A duplicate label is ambiguous, including numbered vs unnumbered aliases.
        label = label.removesuffix(" #1") if label != "Signer #1" else label
        if label in labels:
            raise GateError("SIGNER_REPORT_DUPLICATE")
        labels.add(label)
        if not HEX.fullmatch(digest) or digest.lower() != pin:
            raise GateError("CERTIFICATE_MISMATCH")
    if not labels or not any(label == "Signer #1" or label.startswith(("V2 ", "V3")) for label in labels):
        raise GateError("SIGNER_DIGEST_MISSING")


def verify_badging(report, version_code):
    if not 1 <= version_code <= 2_100_000_000:
        raise GateError("EXPECTED_VERSION_INVALID")
    lines = [line for line in report.splitlines() if line.startswith("package:")]
    if len(lines) != 1:
        raise GateError("PACKAGE_REPORT_COUNT")
    fields = re.findall(r"(\w+)='([^']*)'", lines[0])
    meta = dict(fields)
    if len(fields) != len(meta) or "split" in meta or "versionCodeMajor" in meta:
        raise GateError("PACKAGE_REPORT_FORMAT")
    if meta.get("name") != PACKAGE:
        raise GateError("PACKAGE_MISMATCH")
    if meta.get("versionCode") != str(version_code):
        raise GateError("VERSION_CODE_MISMATCH")
    if meta.get("versionName") != f"0.1.{version_code}":
        raise GateError("VERSION_NAME_MISMATCH")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--verified", type=Path, required=True)
    parser.add_argument("--badging", type=Path, required=True)
    parser.add_argument("--version-code", type=int, required=True)
    args = parser.parse_args()
    try:
        verify_cert(args.verified.read_text(encoding="utf-8"), os.environ.get("MIGRATION_PIN"))
        verify_badging(args.badging.read_text(encoding="utf-8"), args.version_code)
    except GateError as exc:
        print(f"APK_METADATA_BLOCKED: {exc}", file=sys.stderr)
        return 2
    except (OSError, UnicodeError):
        print("APK_METADATA_BLOCKED: REPORT_READ_ERROR", file=sys.stderr)
        return 2
    print("APK_METADATA_OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
