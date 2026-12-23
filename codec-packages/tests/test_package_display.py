#!/usr/bin/env python3
"""Phase 106.1: the card text lives beside the manifest, and it cannot lie or run code."""
from __future__ import annotations

import json
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
sys.path.insert(0, str(ROOT / "tests"))

from package_display import check_card, display_block, load_display, roots_of, validate_block  # noqa: E402
from repository_lib import PackageError  # noqa: E402
from test_repository import GENERATE, VALIDATE, make_deb  # noqa: E402

CARD = {"package": "demo", "name": "Demo", "summary": "One line.", "category": "utils",
        "binary": "demo", "probe": "--version", "run": ""}


def published_roots() -> list[str]:
    text = (ROOT / "properties.codec.sh").read_text()
    return re.search(r'^CODEC_REPOSITORY_PACKAGES="\n(.*?)\n"', text, re.M | re.S).group(1).split()


class PackageDisplayTest(unittest.TestCase):
    def test_every_published_root_has_a_card_or_a_reason(self) -> None:
        """A chunk that publishes a root without display text would be invisible in the app."""
        display = load_display()
        covered = set(display["noCard"])
        for card in display["cards"]:
            covered.update(roots_of(card))
            covered.add(card.get("partOf"))
        self.assertEqual([root for root in published_roots() if root not in covered], [])

    def test_the_block_only_offers_whole_published_sets(self) -> None:
        names = {card["package"] for card in display_block({"nodejs", "git"})["cards"]}
        self.assertEqual(names, {"git"})
        names = {card["package"] for card in display_block({"nodejs", "npm", "git"})["cards"]}
        self.assertEqual(names, {"nodejs", "git"})

    def test_built_in_cards_stay_in_the_apk(self) -> None:
        self.assertNotIn("tcc", {card["package"] for card in display_block({"tcc", "git"})["cards"]})

    def test_a_card_can_never_carry_a_command(self) -> None:
        check_card(CARD)
        for change in (
            {"probe": "--version; rm -rf ~"},
            {"probe": "-c 'id'"},
            {"run": "$(id)"},
            {"binary": "../../system/bin/sh"},
            {"binary": "demo --x"},
            {"package": "demo && id"},
            {"set": [{"package": "x;id", "binary": "x", "probe": "--version"}]},
        ):
            with self.subTest(change), self.assertRaises(PackageError):
                check_card({**CARD, **change})

    def test_validation_rejects_a_card_for_an_unpublished_package(self) -> None:
        validate_block({"schema": 1, "cards": [CARD]}, ["demo"])
        with self.assertRaises(PackageError):
            validate_block({"schema": 1, "cards": [CARD]}, ["other"])

    def test_the_snapshot_covers_the_bundled_cards(self) -> None:
        """The APK's first-run list has every card there is text for, with its whole set."""
        snapshot = json.loads((ROOT / "catalog/codec-package-snapshot.json").read_text())
        names = {package["name"] for package in snapshot["packages"]}
        cards = {root for card in load_display()["cards"] if not card.get("builtIn") for root in roots_of(card)}
        self.assertEqual(names, cards)

    def test_the_generated_manifest_carries_the_block(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            make_deb(root, debs / "tree_1_aarch64.deb", name="tree")
            repo = root / "repo"
            subprocess.run([sys.executable, str(GENERATE), str(debs), str(repo), "--architectures", "aarch64"], check=True)
            subprocess.run([sys.executable, str(VALIDATE), str(repo), "--architectures", "aarch64"], check=True)
            manifest = json.loads((repo / "repository.json").read_text())
            self.assertEqual([card["package"] for card in manifest["display"]["cards"]], ["tree"])


if __name__ == "__main__":
    unittest.main()
