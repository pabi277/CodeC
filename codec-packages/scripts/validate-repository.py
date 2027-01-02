#!/usr/bin/env python3
"""Validate a generated CodeC APT repository without installing anything."""
from __future__ import annotations

import argparse
import gzip
import hashlib
import json
import posixpath
import re
import subprocess
import sys
import tempfile
from pathlib import Path

from package_display import validate_block
from repository_lib import (
    PackageError,
    SUPPORTED_ARCHES,
    inspect_package,
    parse_packages,
    sha256,
)


def args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("repository", type=Path)
    parser.add_argument("--architectures", nargs="+", default=["aarch64", "x86_64"])
    parser.add_argument(
        "--keyring",
        type=Path,
        help="require and verify InRelease + Release.gpg with this CodeC keyring",
    )
    parser.add_argument(
        "--signing-fingerprint",
        help="full fingerprint of the required CodeC signing key/subkey",
    )
    return parser.parse_args()


def check_sidecar(path: Path, expected_name: str) -> None:
    sidecar = path.with_name(path.name + ".sha256")
    if not sidecar.is_file():
        raise PackageError(f"missing checksum sidecar: {sidecar}")
    token = sidecar.read_text().split()[0] if sidecar.read_text().split() else ""
    if token.lower() != sha256(path):
        raise PackageError(f"checksum sidecar mismatch: {path}")
    if expected_name not in sidecar.read_text():
        raise PackageError(f"checksum sidecar names the wrong file: {sidecar}")


def parse_release_hashes(text: str) -> dict[str, str]:
    lines = text.splitlines()
    if any(line == "" for line in lines):
        raise PackageError(
            "Release metadata contains a blank stanza separator; apt would ignore following hashes"
        )
    result: dict[str, str] = {}
    in_sha = False
    for line in lines:
        if line == "SHA256:":
            in_sha = True
            continue
        if in_sha and line and not line.startswith(" "):
            in_sha = False
        if in_sha and line.startswith(" "):
            fields = line.split()
            if len(fields) == 3:
                result[fields[2]] = fields[0]
    return result


def safe_manifest_path(root: Path, value: str) -> Path:
    if value.startswith("/") or ".." in Path(value).parts:
        raise PackageError(f"manifest path traversal: {value}")
    result = (root / value).resolve()
    if result != root.resolve() and root.resolve() not in result.parents:
        raise PackageError(f"manifest path escapes repository: {value}")
    return result


def _fingerprint(value: str) -> str:
    normalized = value.replace(" ", "").upper()
    if not re.fullmatch(r"[0-9A-F]{40}", normalized):
        raise PackageError("signing fingerprint must be 40 hexadecimal characters")
    return normalized


def _run_gpgv(command: list[str], fingerprint: str, label: str) -> None:
    try:
        result = subprocess.run(command, text=True, capture_output=True)
    except FileNotFoundError as exc:
        raise PackageError("gpgv is required for signed repository validation") from exc
    if result.returncode != 0:
        detail = result.stderr.strip().splitlines()
        suffix = f": {detail[-1]}" if detail else ""
        raise PackageError(f"{label} signature verification failed{suffix}")
    valid = []
    for line in result.stdout.splitlines():
        fields = line.split()
        if len(fields) >= 3 and fields[0] == "[GNUPG:]" and fields[1] == "VALIDSIG":
            valid.extend(
                field.upper() for field in fields[2:] if re.fullmatch(r"[0-9A-Fa-f]{40}", field)
            )
    if fingerprint not in valid:
        raise PackageError(f"{label} was not signed by required key {fingerprint}")


def verify_release_signatures(
    release_path: Path, keyring: Path, signing_fingerprint: str
) -> None:
    keyring = keyring.resolve()
    if not keyring.is_file() or keyring.stat().st_size == 0:
        raise PackageError(f"CodeC signing keyring is missing or empty: {keyring}")
    fingerprint = _fingerprint(signing_fingerprint)
    release_dir = release_path.parent
    inrelease = release_dir / "InRelease"
    detached = release_dir / "Release.gpg"
    for path in (inrelease, detached):
        if not path.is_file() or path.stat().st_size == 0:
            raise PackageError(f"missing signed repository metadata: {path}")

    with tempfile.TemporaryDirectory(prefix="codec-gpgv-") as tmp:
        extracted = Path(tmp) / "Release"
        _run_gpgv(
            [
                "gpgv",
                "--status-fd",
                "1",
                "--keyring",
                str(keyring),
                "--output",
                str(extracted),
                str(inrelease),
            ],
            fingerprint,
            "InRelease",
        )
        if not extracted.is_file() or extracted.read_bytes() != release_path.read_bytes():
            raise PackageError("InRelease cleartext does not exactly match Release")

    _run_gpgv(
        [
            "gpgv",
            "--status-fd",
            "1",
            "--keyring",
            str(keyring),
            str(detached),
            str(release_path),
        ],
        fingerprint,
        "Release.gpg",
    )


def validate_flat_indexes(root: Path, release_hashes: dict[str, str], records: list) -> None:
    """Check a flat repository: one Packages, hashes in Release, every deb present.

    The pool layout gets this per architecture; a flat index carries every
    architecture at once, so the check is that the index and the manifest agree
    about each other and that no stanza points at a file that is not there.
    """
    package_path = root / "Packages"
    compressed_path = root / "Packages.gz"
    for path in (package_path, compressed_path):
        if not path.is_file():
            raise PackageError(f"missing flat package index: {path.name}")
        if release_hashes.get(path.name) != sha256(path):
            raise PackageError(f"Release SHA256 mismatch: {path.name}")
    if gzip.decompress(compressed_path.read_bytes()) != package_path.read_bytes():
        raise PackageError("Packages.gz does not match Packages")
    indexed: dict[tuple[str, str], dict[str, str]] = {}
    for entry in parse_packages(package_path.read_text()):
        filename = entry.get("Filename")
        if not filename:
            raise PackageError("index entry has no Filename")
        if "/" in filename:
            # A release serves one flat name space; a path here is a tree that
            # was generated the pool way and would 404 on the device.
            raise PackageError(f"flat index points into a directory: {filename}")
        deb = safe_manifest_path(root, filename)
        if not deb.is_file():
            raise PackageError(f"index package is missing: {filename}")
        if entry.get("SHA256") != sha256(deb):
            raise PackageError(f"index SHA256 mismatch: {filename}")
        if int(entry.get("Size", "-1")) != deb.stat().st_size:
            raise PackageError(f"index size mismatch: {filename}")
        key = (entry.get("Package", ""), entry.get("Architecture", ""))
        if key in indexed:
            raise PackageError(f"index lists {key[0]} {key[1]} twice")
        indexed[key] = entry
    published = {(record["name"], record["architecture"]) for record in records}
    missing = sorted(published - set(indexed))
    if missing:
        raise PackageError(f"index is missing published packages: {missing[:5]}")
    extra = sorted(key for key in set(indexed) - published if key[0])
    if extra:
        raise PackageError(f"index lists packages the manifest does not: {extra[:5]}")


def validate(
    root: Path,
    requested_arches: list[str],
    keyring: Path | None = None,
    signing_fingerprint: str | None = None,
) -> None:
    if (keyring is None) != (signing_fingerprint is None):
        raise PackageError("--keyring and --signing-fingerprint must be supplied together")
    root = root.resolve()
    if not root.is_dir():
        raise PackageError(f"repository does not exist: {root}")
    marker = root / "CODEC-REPOSITORY"
    if not marker.is_file() or "com.codeci.ide" not in marker.read_text():
        raise PackageError("missing CodeC repository marker")
    manifest_path = root / "repository.json"
    if not manifest_path.is_file():
        raise PackageError("missing repository.json")
    check_sidecar(manifest_path, "repository.json")
    manifest = json.loads(manifest_path.read_text())
    if manifest.get("package") != "com.codeci.ide":
        raise PackageError("repository package identity is not com.codeci.ide")
    if manifest.get("prefix") != "/data/data/com.codeci.ide/files/usr":
        raise PackageError("repository prefix is not the CodeC prefix")

    suite = manifest.get("suite", "stable")
    component = manifest.get("component", "main")
    # Two shapes, one signature model. A flat repository — `Packages`, `Release`
    # and every deb in one directory — is what a GitHub release can serve, because
    # release assets have no subdirectories. Everything that matters (Origin,
    # Suite, SHA256 of the indexes, the signature itself) is identical.
    flat = (root / "Packages").is_file() and not (root / "dists").is_dir()
    release_dir = root if flat else root / "dists" / suite
    release_path = release_dir / "Release"
    if not release_path.is_file():
        raise PackageError(f"missing {release_path}")
    check_sidecar(release_path, "Release")
    if keyring is not None and signing_fingerprint is not None:
        verify_release_signatures(release_path, keyring, signing_fingerprint)
    release_hashes = parse_release_hashes(release_path.read_text())

    records = manifest.get("packages")
    if not isinstance(records, list) or not records:
        raise PackageError("repository manifest has no packages")
    seen = set()
    for record in records:
        if not isinstance(record, dict):
            raise PackageError("invalid package record")
        key = (record.get("name"), record.get("architecture"))
        if key in seen:
            raise PackageError(f"duplicate manifest record: {key}")
        seen.add(key)
        if record.get("architecture") not in SUPPORTED_ARCHES:
            raise PackageError(f"unsupported package architecture: {key}")
        deb = safe_manifest_path(root, str(record.get("filename", "")))
        if not deb.is_file():
            raise PackageError(f"manifest package is missing: {deb}")
        # Size and hash first: a file that is not the published one is never
        # opened, and the error does not depend on how strict dpkg-deb is.
        if deb.stat().st_size != record.get("size"):
            raise PackageError(f"manifest mismatch for {deb.name}: size")
        if sha256(deb) != record.get("sha256"):
            raise PackageError(f"manifest mismatch for {deb.name}: sha256")
        inspected = inspect_package(deb, SUPPORTED_ARCHES)
        for field in ("name", "version", "architecture"):
            if inspected[field] != record.get(field):
                raise PackageError(f"manifest mismatch for {deb.name}: {field}")
        relative = deb.relative_to(root).as_posix()
        if release_hashes.get(relative) is not None:
            # Release files cover indexes, not individual package files.
            pass

    # Repositories published before Phase 106.1 have no display block.
    if "display" in manifest:
        validate_block(manifest["display"], (record["name"] for record in records))

    if flat:
        validate_flat_indexes(root, release_hashes, records)
    for arch in ([] if flat else ["all", *requested_arches]):
        package_path = release_dir / component / f"binary-{arch}" / "Packages"
        compressed_path = package_path.with_name("Packages.gz")
        if not package_path.is_file() or not compressed_path.is_file():
            raise PackageError(f"missing package indexes for {arch}")
        relative = package_path.relative_to(release_dir).as_posix()
        if release_hashes.get(relative) != sha256(package_path):
            raise PackageError(f"Release SHA256 mismatch: {relative}")
        compressed_relative = compressed_path.relative_to(release_dir).as_posix()
        if release_hashes.get(compressed_relative) != sha256(compressed_path):
            raise PackageError(f"Release SHA256 mismatch: {compressed_relative}")
        if gzip.decompress(compressed_path.read_bytes()) != package_path.read_bytes():
            raise PackageError(f"Packages.gz does not match Packages for {arch}")
        for stanza in parse_packages(package_path.read_text()):
            filename = stanza.get("Filename")
            if not filename:
                raise PackageError(f"index entry has no Filename: {package_path}")
            deb = safe_manifest_path(root, filename)
            if not deb.is_file():
                raise PackageError(f"index package is missing: {filename}")
            if stanza.get("SHA256") != sha256(deb):
                raise PackageError(f"index SHA256 mismatch: {filename}")
            if int(stanza.get("Size", "-1")) != deb.stat().st_size:
                raise PackageError(f"index size mismatch: {filename}")

    signature_status = " signed" if keyring is not None else " unsigned"
    print(
        f"validated CodeC repository: {len(records)} packages, "
        f"architectures={','.join(requested_arches)}{signature_status}"
    )


def main() -> int:
    parsed = args()
    try:
        validate(
            parsed.repository,
            parsed.architectures,
            parsed.keyring,
            parsed.signing_fingerprint,
        )
    except (PackageError, OSError, ValueError, json.JSONDecodeError) as exc:
        print(f"validate-repository: ERROR: {exc}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
