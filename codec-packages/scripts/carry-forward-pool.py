#!/usr/bin/env python3
"""Seed the publish pool with the debs the development channel already serves.

Publishing regenerates the WHOLE repository from one merged pool. That is why
every publish so far had to rebuild base/llvm/langs (about 3-4 hours) just to
keep them from disappearing, and why Phase 108 could only be published in one
enormous dispatch instead of chunk by chunk.

With this script a dispatch carries the already-published pool into the merge
step and adds its own chunk on top:

    python3 codec-packages/scripts/carry-forward-pool.py \\
        --base https://pabi277.github.io/CodeC/dev --output input/debs

Two properties make that safe to publish:

* Every carried deb is checked against the ``SHA256`` the signed index in
  ``dists/stable/main/binary-<arch>/Packages`` gives for it, so a truncated or
  swapped download cannot reach the signing step.
* The count gate at the end demands that every package the published index
  lists is present in the pool afterwards. A short read therefore fails the
  run with a message instead of publishing a repository that quietly shrank.

Debs this run built itself win: a file that is already in the output directory
is left untouched, so a rebuilt package is never shadowed by its published
predecessor (the same rule the salvage path uses for leg artifacts).
"""
from __future__ import annotations

import argparse
import hashlib
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

SUPPORTED_INDEX_ARCHES = ("all", "aarch64", "x86_64")
INDEX_PATH = "dists/stable/main/binary-{arch}/Packages"


class CarryForwardError(ValueError):
    pass


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", required=True, help="repository root URL, e.g. https://pabi277.github.io/CodeC/dev")
    parser.add_argument("--output", required=True, type=Path, help="pool directory the merge step reads (input/debs)")
    parser.add_argument(
        "--layout",
        choices=["pool", "flat"],
        default="pool",
        help=(
            "pool = dists/<suite>/main/binary-<arch>/Packages (Pages, object store); "
            "flat = Packages at the base URL (a GitHub release, where assets have no "
            "subdirectories)"
        ),
    )
    parser.add_argument("--timeout", type=int, default=120, help="per-request timeout in seconds")
    parser.add_argument("--retries", type=int, default=4, help="attempts per file before giving up")
    return parser.parse_args(argv)


def fetch(url: str, timeout: int, retries: int) -> bytes:
    last: Exception | None = None
    for attempt in range(retries):
        try:
            with urllib.request.urlopen(url, timeout=timeout) as response:
                return response.read()
        except urllib.error.HTTPError as error:
            # A 404 will not heal by waiting; anything else may be a blip.
            if error.code == 404:
                raise CarryForwardError(f"{url}: not found (404)") from error
            last = error
        except Exception as error:  # noqa: BLE001 - retried, then reported
            last = error
        time.sleep(2 * (attempt + 1))
    raise CarryForwardError(f"{url}: {last}")


def read_flat_index(base: str, timeout: int, retries: int) -> dict[str, str]:
    """Return {filename: sha256} from a flat repository's single Packages file."""
    url = f"{base}/Packages"
    body = fetch(url, timeout, retries).decode("utf-8")
    wanted: dict[str, str] = {}
    for stanza in body.split("\n\n"):
        fields: dict[str, str] = {}
        for line in stanza.splitlines():
            if not line or line[0].isspace() or ":" not in line:
                continue
            key, value = line.split(":", 1)
            fields[key.strip()] = value.strip()
        filename = fields.get("Filename")
        if not filename:
            continue
        digest = fields.get("SHA256", "")
        if not digest:
            raise CarryForwardError(
                f"{url}: package {fields.get('Package', '?')} has no SHA256 field — "
                "the published index cannot be verified, refusing to carry it forward"
            )
        wanted[filename] = digest.lower()
    if not wanted:
        raise CarryForwardError(
            "the published index lists no packages — nothing to carry forward "
            "(dispatch the full set without carry_forward)"
        )
    return wanted


def read_index(base: str, timeout: int, retries: int, layout: str = "pool") -> dict[str, str]:
    """Return {filename: sha256} for every package the published index lists."""
    if layout == "flat":
        return read_flat_index(base, timeout, retries)
    wanted: dict[str, str] = {}
    seen_arches = 0
    for arch in SUPPORTED_INDEX_ARCHES:
        url = f"{base}/{INDEX_PATH.format(arch=arch)}"
        try:
            body = fetch(url, timeout, retries).decode("utf-8")
        except CarryForwardError as error:
            raise CarryForwardError(
                f"{error}\ncarry_forward publishes ON TOP of the development channel; with nothing "
                "there, dispatch the full set without carry_forward (groups=base,llvm,langs,...)."
            ) from error
        seen_arches += 1
        for stanza in body.split("\n\n"):
            fields: dict[str, str] = {}
            for line in stanza.splitlines():
                if not line or line[0].isspace() or ":" not in line:
                    continue
                key, value = line.split(":", 1)
                fields[key.strip()] = value.strip()
            filename = fields.get("Filename")
            if not filename:
                continue
            digest = fields.get("SHA256", "")
            if not digest:
                raise CarryForwardError(
                    f"{url}: package {fields.get('Package', '?')} has no SHA256 field — "
                    "the published index cannot be verified, refusing to carry it forward"
                )
            wanted[filename] = digest.lower()
    if seen_arches == 0 or not wanted:
        raise CarryForwardError(
            "the published index lists no packages — nothing to carry forward "
            "(dispatch the full set without carry_forward)"
        )
    return wanted


def carry(base: str, output: Path, timeout: int, retries: int, layout: str = "pool") -> tuple[int, int, int]:
    wanted = read_index(base.rstrip("/"), timeout, retries, layout)
    output.mkdir(parents=True, exist_ok=True)
    fetched = kept = 0
    for filename, digest in sorted(wanted.items()):
        target = output / Path(filename).name
        if target.exists():
            kept += 1
            continue
        url = f"{base.rstrip('/')}/{filename}"
        data = fetch(url, timeout, retries)
        actual = hashlib.sha256(data).hexdigest()
        if actual != digest:
            raise CarryForwardError(
                f"{url}: sha256 mismatch (index {digest}, download {actual}) — "
                "refusing to publish a pool this run cannot vouch for"
            )
        staging = target.with_name(target.name + ".part")
        staging.write_bytes(data)
        staging.replace(target)
        fetched += 1
    if fetched + kept != len(wanted):
        raise CarryForwardError(
            f"carried {fetched + kept} of {len(wanted)} published packages — the repository would shrink"
        )
    return fetched, kept, len(wanted)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(sys.argv[1:] if argv is None else argv)
    try:
        fetched, kept, total = carry(args.base, args.output, args.timeout, args.retries, args.layout)
    except CarryForwardError as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1
    print(
        f"carried forward: {fetched} fetched, {kept} already built in this run, "
        f"{total} in the published index"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
