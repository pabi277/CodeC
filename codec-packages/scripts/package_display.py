"""The display block of repository.json: what the app writes on a package card.

`codec-packages/catalog/codec-package-display.json` is the only place a card's
name, one-line summary, category and check command are written (Phase 106.1).
`generate-repository.py` copies the cards of the packages it publishes into the
manifest; the APK bundles the same file for manifests that predate the block.

repository.json is not covered by the repository signature, so nothing in this
block may carry a shell command. A card names a binary and picks its flag from a
fixed list; the app applies the same rules again when it reads the manifest.
"""
from __future__ import annotations

import json
import re
from pathlib import Path
from typing import Dict, Iterable, List

from repository_lib import PackageError

DISPLAY_FILE = Path(__file__).resolve().parent.parent / "catalog/codec-package-display.json"

CATEGORIES = {"compilers", "editors", "languages", "cli", "utils"}
PROBE_FLAGS = {"--version", "-version", "-V", "-v", "version"}
RUN_ARGUMENTS = PROBE_FLAGS | {"", "--help", "status"}
_PACKAGE = re.compile(r"[a-z0-9][a-z0-9+.-]{0,63}")
_BINARY = re.compile(r"[A-Za-z0-9][A-Za-z0-9._+-]{0,63}")


def _check_root(where: str, record: Dict) -> None:
    if not _PACKAGE.fullmatch(str(record.get("package", ""))):
        raise PackageError(f"{where}: invalid package name")
    if not _BINARY.fullmatch(str(record.get("binary", ""))):
        raise PackageError(f"{where}: invalid binary name")
    if record.get("probe") not in PROBE_FLAGS:
        raise PackageError(f"{where}: probe must be one of {sorted(PROBE_FLAGS)}")


def check_card(card: Dict) -> None:
    where = f"display card {card.get('package')!r}"
    _check_root(where, card)
    for field in ("name", "summary"):
        value = card.get(field)
        if not isinstance(value, str) or not value.strip() or "\n" in value:
            raise PackageError(f"{where}: {field} must be one line of text")
    if card.get("category") not in CATEGORIES:
        raise PackageError(f"{where}: category must be one of {sorted(CATEGORIES)}")
    if card.get("run", "") not in RUN_ARGUMENTS:
        raise PackageError(f"{where}: run must be one of {sorted(RUN_ARGUMENTS)}")
    for member in card.get("set", []):
        _check_root(f"{where} set", member)


def roots_of(card: Dict) -> List[str]:
    """Every package the card installs, in install order."""
    return [card["package"], *(member["package"] for member in card.get("set", []))]


def load_display(path: Path = DISPLAY_FILE) -> Dict:
    display = json.loads(path.read_text(encoding="utf-8"))
    if display.get("schema") != 1:
        raise PackageError(f"unsupported display schema in {path}")
    seen = set()
    for card in display["cards"]:
        check_card(card)
        if card["package"] in seen:
            raise PackageError(f"duplicate display card: {card['package']}")
        seen.add(card["package"])
    return display


def display_block(published: Iterable[str], path: Path = DISPLAY_FILE) -> Dict:
    """The cards whose whole install set is being published. Built-ins stay in the APK."""
    names = set(published)
    cards = [
        card
        for card in load_display(path)["cards"]
        if not card.get("builtIn") and names.issuperset(roots_of(card))
    ]
    return {"schema": 1, "cards": cards}


def validate_block(block: Dict, published: Iterable[str]) -> None:
    names = set(published)
    if not isinstance(block, dict) or block.get("schema") != 1:
        raise PackageError("manifest display block has an unsupported schema")
    for card in block.get("cards", []):
        check_card(card)
        if card.get("builtIn"):
            raise PackageError(f"display card {card['package']!r}: built-in cards belong to the APK")
        missing = [name for name in roots_of(card) if name not in names]
        if missing:
            raise PackageError(f"display card {card['package']!r} offers unpublished packages: {missing}")
