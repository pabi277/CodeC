#!/usr/bin/env python3
"""Split one package pool into the channel's family repositories.

Why this exists: publishing regenerated ONE apt tree from the whole pool, and that
tree passed GitHub Pages' 1 GB budget at the K5 publish (the artifact reached
1,092,662,725 bytes at run 53155301182, and ``preserve_packages.py`` has refused to
compose a site from it ever since). Termux does not have that problem because it
ships several small repositories — ``termux-main``, ``termux-x11``, ``termux-root``
— and a client adds only what it wants.

The split rule is chosen so that it can never produce an uninstallable package:

* every deb that is NOT a requested root goes to ``core`` (the whole dependency
  closure, which every client always carries);
* every root deb goes to the family its dispatch group names in
  ``codec-packages/catalog/channel-families.txt``.

Consequences worth stating: no deb is published twice, no family repository has to
carry a dependency of its own, and a family can be republished without touching
the others.

Usage::

    python3 split-channel.py --pool input/debs --out packages/channels \
        --families codec-packages/catalog/channel-families.txt \
        --groups k3_network_ssh,k9_git_extras
"""
from __future__ import annotations

import argparse
import os
import re
import shutil
import sys
from pathlib import Path

# The arch field may contain an underscore (``x86_64``); the version may not.
DEB_RE = re.compile(r"^(?P<name>[a-z0-9][a-z0-9+.-]*)_(?P<version>[^_]+)_(?P<arch>[a-z0-9_]+)\.deb$")


def read_families(path: Path) -> dict[str, str]:
    """Return group -> family. Loud on a duplicate or an unreadable line."""
    mapping: dict[str, str] = {}
    for number, raw in enumerate(path.read_text().splitlines(), start=1):
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        parts = line.split()
        if len(parts) != 2:
            raise SystemExit(f"{path}:{number}: expected '<group> <family>', got {raw!r}")
        group, family = parts
        if group in mapping:
            raise SystemExit(f"{path}:{number}: group {group} is mapped twice")
        mapping[group] = family
    if not mapping:
        raise SystemExit(f"{path}: no mappings")
    return mapping


def read_groups(properties: Path) -> dict[str, list[str]]:
    text = properties.read_text()
    groups: dict[str, list[str]] = {}
    for match in re.finditer(r'^CODEC_REPOSITORY_GROUP_(\w+)="([\s\S]*?)"', text, re.M):
        groups[match.group(1).lower()] = match.group(2).split()
    return groups


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--pool", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--families", required=True, type=Path)
    parser.add_argument("--properties", type=Path, default=None)
    parser.add_argument("--groups", default="", help="comma-separated dispatch groups")
    args = parser.parse_args()

    # Default to this checkout's census, not the family file's neighbourhood: tests
    # and CI pass a temporary family map, and deriving properties from it would
    # turn every group into "unknown" instead of reporting the real problem.
    properties = args.properties or (Path(__file__).resolve().parents[1] / "properties.codec.sh")
    family_of = read_families(args.families)
    groups = read_groups(properties)

    requested = [g.strip() for g in args.groups.split(",") if g.strip()]
    unknown = [g for g in requested if g not in groups]
    if unknown:
        raise SystemExit(f"unknown dispatch group(s): {', '.join(unknown)}")
    unmapped = [g for g in requested if g not in family_of]
    if unmapped:
        raise SystemExit(
            f"{args.families} has no family for: {', '.join(unmapped)} — every "
            "dispatch group must name one, or its roots would land in core"
        )

    # Roots come from the group definitions, not from the request: a publish may
    # carry the whole census while only some legs were rebuilt this run.
    root_family: dict[str, str] = {}
    for group, family in family_of.items():
        for root in groups.get(group, []):
            root_family.setdefault(root, family)

    debs = sorted(args.pool.glob("*.deb"))
    if not debs:
        raise SystemExit(f"no debs in {args.pool}")

    if args.out.exists():
        shutil.rmtree(args.out)
    counts: dict[str, int] = {}
    for deb in debs:
        match = DEB_RE.match(deb.name)
        if not match:
            raise SystemExit(f"unexpected deb name: {deb.name}")
        family = root_family.get(match.group("name"), "core")
        target = args.out / family / "debs"
        target.mkdir(parents=True, exist_ok=True)
        destination = target / deb.name
        # Hard link when possible: the pool and the split trees are on one disk and
        # copying 1 GB per family would fill the runner for no reason.
        try:
            os.link(deb, destination)
        except OSError:
            shutil.copy2(deb, destination)
        counts[family] = counts.get(family, 0) + 1

    # Every family gets a manifest of the roots it carries, so a publish can prove
    # the family is complete without re-deriving it from the recipes.
    for family in counts:
        roots = sorted(name for name, fam in root_family.items() if fam == family)
        (args.out / family / "roots.txt").write_text("\n".join(roots) + ("\n" if roots else ""))

    for family in sorted(counts):
        print(f"split-channel: {family:6} {counts[family]:4} debs")
    print(f"split-channel: {len(debs)} debs into {len(counts)} families")
    return 0


if __name__ == "__main__":
    sys.exit(main())
