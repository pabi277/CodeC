#!/usr/bin/env python3
"""A GitHub release can serve the channel, and that needs a flat apt tree.

Release assets have no subdirectories, so `dists/stable/main/binary-aarch64/…`
cannot be published there at all. apt calls the other shape a *flat* repository:
`Packages`, `Release`, `InRelease` and every deb in one directory, selected with
`deb <url> ./`. These tests protect the four things that make that shape safe:

* the tree really is flat — one directory, no children, or the device 404s;
* Release still covers the indexes by SHA256, and the index still covers every
  deb by SHA256, exactly as in the pool layout;
* the validator refuses a tree whose index points at a file that is not there;
* the release publisher refuses an unsigned tree, a tree with subdirectories, and
  says "not configured" instead of failing when no tag is set.

The last test drives a real apt against the generated tree, because "it looks
right" is not the same claim as "apt parses it".
"""
from __future__ import annotations

import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

PACKAGES = Path(__file__).resolve().parents[1]
SCRIPTS = PACKAGES / "scripts"
GENERATE = SCRIPTS / "generate-repository.py"
VALIDATE = SCRIPTS / "validate-repository.py"
PUBLISH_RELEASE = SCRIPTS / "publish-apt-release.sh"


def make_deb(root: Path, name: str, version: str, arch: str) -> Path:
    """A minimal but real deb: dpkg-deb builds it, so inspect_package accepts it."""
    build = root / f"build-{name}-{arch}"
    data = build / "data" / "data" / "com.codeci.ide" / "files" / "usr" / "bin"
    data.mkdir(parents=True)
    (data / name).write_text("#!/bin/sh\necho %s\n" % name)
    control = build / "DEBIAN"
    control.mkdir()
    (control / "control").write_text(
        "Package: %s\nVersion: %s\nArchitecture: %s\n"
        "Maintainer: Test <test@example.com>\nDescription: flat channel test\n"
        % (name, version, arch)
    )
    output = root / f"{name}_{version}_{arch}.deb"
    subprocess.run(
        ["dpkg-deb", "--build", str(build), str(output)],
        check=True, capture_output=True,
    )
    return output


class FlatTreeTest(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name)
        self.debs = self.root / "debs"
        self.debs.mkdir()
        make_deb(self.debs, "hello", "1.0", "aarch64")
        make_deb(self.debs, "hello", "1.0", "x86_64")
        make_deb(self.debs, "docs", "1.0", "all")
        self.tree = self.root / "flat"

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def generate(self, *extra: str) -> subprocess.CompletedProcess:
        return subprocess.run(
            [sys.executable, str(GENERATE), str(self.debs), str(self.tree), "--layout", "flat", *extra],
            text=True, capture_output=True,
        )

    def test_the_flat_tree_has_no_subdirectories(self) -> None:
        result = self.generate()
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual([], sorted(str(p.relative_to(self.tree)) for p in self.tree.rglob("*") if p.is_dir()))
        for required in ("Packages", "Packages.gz", "Release", "repository.json", "CODEC-REPOSITORY"):
            self.assertTrue((self.tree / required).is_file(), required)
        # Every deb sits beside the index, and the index names it that way.
        for name in ("hello_1.0_aarch64.deb", "hello_1.0_x86_64.deb", "docs_1.0_all.deb"):
            self.assertTrue((self.tree / name).is_file(), name)
        index = (self.tree / "Packages").read_text()
        self.assertNotIn("/", "".join(
            line.split(":", 1)[1] for line in index.splitlines() if line.startswith("Filename:")
        ))

    def test_one_index_carries_both_architectures(self) -> None:
        self.assertEqual(0, self.generate().returncode)
        index = (self.tree / "Packages").read_text()
        self.assertEqual(3, index.count("Package: "))
        self.assertIn("Architecture: aarch64", index)
        self.assertIn("Architecture: x86_64", index)
        self.assertIn("Architecture: all", index)
        release = (self.tree / "Release").read_text()
        self.assertIn("Origin: CodeC", release)
        # The device's preflight greps this line; a flat repository keeps it so
        # the client's check does not need two shapes.
        self.assertIn("Suite: stable", release)
        self.assertIn("Packages.gz", release)

    def test_the_flat_tree_validates(self) -> None:
        self.assertEqual(0, self.generate().returncode)
        result = subprocess.run(
            [sys.executable, str(VALIDATE), str(self.tree)], text=True, capture_output=True
        )
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("3 packages", result.stdout)

    def test_a_missing_deb_is_refused(self) -> None:
        """The index is a promise; a file behind it that is not there is a 404."""
        self.assertEqual(0, self.generate().returncode)
        (self.tree / "hello_1.0_x86_64.deb").unlink()
        result = subprocess.run(
            [sys.executable, str(VALIDATE), str(self.tree)], text=True, capture_output=True
        )
        self.assertNotEqual(0, result.returncode)
        # The manifest is checked before the index, so this is the message that
        # names the file; either way the tree is refused with the deb's name.
        self.assertIn("is missing", result.stderr)
        self.assertIn("hello_1.0_x86_64.deb", result.stderr)

    def test_a_changed_deb_is_refused(self) -> None:
        self.assertEqual(0, self.generate().returncode)
        with (self.tree / "docs_1.0_all.deb").open("ab") as handle:
            handle.write(b"\0")
        result = subprocess.run(
            [sys.executable, str(VALIDATE), str(self.tree)], text=True, capture_output=True
        )
        self.assertNotEqual(0, result.returncode)
        self.assertIn("mismatch", result.stderr)

    @unittest.skipIf(shutil.which("apt-get") is None, "apt-get is not installed here")
    def test_apt_itself_accepts_the_flat_tree(self) -> None:
        """The only claim that matters: apt reads `deb <url> ./` and finds a package.

        Run against a local path with `[trusted=yes]`: the signature is the pool
        layout's business (and needs the real signing key); the *shape* is what is
        under test here.
        """
        self.assertEqual(0, self.generate().returncode)
        state = self.root / "apt"
        (state / "lists" / "partial").mkdir(parents=True)
        (state / "etc").mkdir()
        (state / "status").write_text("")
        (state / "etc" / "sources.list").write_text(f"deb [trusted=yes] file://{self.tree} ./\n")
        common = [
            "-o", f"Dir::Etc::sourcelist={state / 'etc' / 'sources.list'}",
            "-o", "Dir::Etc::sourceparts=-",
            "-o", f"Dir::State={state}",
            "-o", f"Dir::State::status={state / 'status'}",
            "-o", f"Dir::Cache={self.root / 'cache'}",
            "-o", "Dir::Etc::trustedparts=-",
        ]
        update = subprocess.run(
            ["apt-get", "update", *common], text=True, capture_output=True,
            env={**os.environ, "APT_CONFIG": "", "LANG": "C"},
        )
        self.assertEqual(0, update.returncode, update.stdout + update.stderr)
        plan = subprocess.run(
            ["apt-get", "install", "--print-uris", "-y", "hello", *common,
             "--allow-unauthenticated", "-o", "APT::Architecture=aarch64"],
            text=True, capture_output=True,
        )
        self.assertEqual(0, plan.returncode, plan.stdout + plan.stderr)
        self.assertIn(f"{self.tree}/hello_1.0_aarch64.deb", plan.stdout)


class ReleasePublisherTest(unittest.TestCase):
    """The publisher's refusals are the only thing a test can prove without a repo."""

    def run_publish(self, tree: Path, **env: str) -> subprocess.CompletedProcess:
        base = {k: v for k, v in os.environ.items() if not k.startswith(("CODEC_", "GH_", "GITHUB_"))}
        base["PATH"] = "/usr/bin:/bin"
        base.update(env)
        return subprocess.run(
            ["bash", str(PUBLISH_RELEASE), str(tree)], text=True, capture_output=True, env=base
        )

    def test_no_tag_means_not_configured(self) -> None:
        """Exit 3 is the caller's signal to keep publishing the old way."""
        with tempfile.TemporaryDirectory() as tmp:
            result = self.run_publish(Path(tmp))
            self.assertEqual(3, result.returncode)
            self.assertIn("not configured", result.stdout)

    def test_an_unsigned_tree_is_refused(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            (tree / "Packages").write_text("Package: x\n")
            result = self.run_publish(tree, CODEC_APT_RELEASE_TAG="apt-core")
            self.assertEqual(1, result.returncode)
            self.assertIn("refusing to publish an unsigned or incomplete tree", result.stderr)

    def test_a_tree_with_subdirectories_is_refused(self) -> None:
        """A release cannot serve `dists/…`: the upload would succeed and 404."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            for name in ("Packages", "Packages.gz", "Release", "Release.gpg", "InRelease",
                         "repository.json", "CODEC-REPOSITORY"):
                (tree / name).write_text("x")
            (tree / "dists" / "stable").mkdir(parents=True)
            result = self.run_publish(tree, CODEC_APT_RELEASE_TAG="apt-core")
            self.assertEqual(1, result.returncode)
            self.assertIn("only serve a flat tree", result.stderr)


if __name__ == "__main__":
    unittest.main()
