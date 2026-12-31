#!/usr/bin/env python3
"""Tests for carry-forward-pool.py — the incremental publish seeding step.

The point of the script is that a chunk can be published without rebuilding
base/llvm/langs, and the point of these tests is that it can never publish a
repository that shrank: a missing file, a swapped file, or an unreachable
channel all have to fail the run instead.
"""
from __future__ import annotations

import functools
import hashlib
import http.server
import importlib.util
import shutil
import tempfile
import threading
import unittest
from pathlib import Path

SCRIPTS = Path(__file__).resolve().parents[1] / "scripts"
SCRIPT = SCRIPTS / "carry-forward-pool.py"


def load_module():
    spec = importlib.util.spec_from_file_location("carry_forward_pool", SCRIPT)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    spec.loader.exec_module(module)
    return module


carry_forward = load_module()


def stanza(name: str, arch: str, filename: str, digest: str) -> str:
    return (
        f"Package: {name}\n"
        f"Version: 1.0\n"
        f"Architecture: {arch}\n"
        f"Filename: {filename}\n"
        f"Size: 4\n"
        f"SHA256: {digest}\n"
    )


class PublishedChannel:
    """A throwaway HTTP server standing in for the development channel."""

    def __init__(self, root: Path) -> None:
        class Quiet(http.server.SimpleHTTPRequestHandler):
            def log_message(self, *args, **kwargs):  # noqa: D102 - keep the suite output clean
                pass

        self.server = http.server.ThreadingHTTPServer(
            ("127.0.0.1", 0), functools.partial(Quiet, directory=str(root))
        )
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()

    @property
    def base(self) -> str:
        host, port = self.server.server_address[:2]
        return f"http://{host}:{port}"

    def close(self) -> None:
        self.server.shutdown()
        self.server.server_close()
        self.thread.join(timeout=5)


class CarryForwardTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.tmp, True)
        self.site = self.tmp / "site"
        self.pool = self.tmp / "input" / "debs"
        self.channel: PublishedChannel | None = None

    def tearDown(self) -> None:
        if self.channel is not None:
            self.channel.close()

    # --- helpers -----------------------------------------------------------
    def publish(self, packages: dict[str, tuple[str, str, bytes]], *, arches=("aarch64", "x86_64")) -> None:
        """Write a repository layout: {deb filename: (package name, arch, contents)}."""
        index: dict[str, list[str]] = {arch: [] for arch in (*arches, "all")}
        for filename, (name, arch, data) in packages.items():
            relative = f"dists/stable/main/binary-{arch}/{filename}"
            target = self.site / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
            index[arch].append(stanza(name, arch, relative, hashlib.sha256(data).hexdigest()))
        for arch, stanzas in index.items():
            path = self.site / f"dists/stable/main/binary-{arch}/Packages"
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("\n".join(stanzas) + ("\n" if stanzas else ""), encoding="utf-8")

    def serve(self) -> str:
        self.channel = PublishedChannel(self.site)
        return self.channel.base

    def run_carry(self, base: str | None = None, retries: int = 1, timeout: int = 5) -> int:
        return carry_forward.main(
            [
                "--base",
                base or self.serve(),
                "--output",
                str(self.pool),
                "--retries",
                str(retries),
                "--timeout",
                str(timeout),
            ]
        )

    # --- the behaviour the publish job relies on ---------------------------
    def test_carries_every_published_package_into_the_pool(self) -> None:
        self.publish(
            {
                "nano_1.0_aarch64.deb": ("nano", "aarch64", b"nano-a"),
                "nano_1.0_x86_64.deb": ("nano", "x86_64", b"nano-x"),
                "codec-common_1.0_all.deb": ("codec-common", "all", b"common"),
            }
        )
        self.assertEqual(self.run_carry(), 0)
        self.assertEqual(
            sorted(path.name for path in self.pool.iterdir()),
            ["codec-common_1.0_all.deb", "nano_1.0_aarch64.deb", "nano_1.0_x86_64.deb"],
        )
        self.assertEqual((self.pool / "nano_1.0_aarch64.deb").read_bytes(), b"nano-a")

    def test_a_deb_built_by_this_run_wins_over_the_published_one(self) -> None:
        """A rebuilt package must never be shadowed by its published predecessor."""
        self.publish({"nano_1.0_aarch64.deb": ("nano", "aarch64", b"published")})
        self.pool.mkdir(parents=True)
        (self.pool / "nano_1.0_aarch64.deb").write_bytes(b"fresh")
        self.assertEqual(self.run_carry(), 0)
        self.assertEqual((self.pool / "nano_1.0_aarch64.deb").read_bytes(), b"fresh")

    def test_a_swapped_download_fails_the_run(self) -> None:
        self.publish({"nano_1.0_aarch64.deb": ("nano", "aarch64", b"good")})
        base = self.serve()
        (self.site / "dists/stable/main/binary-aarch64/nano_1.0_aarch64.deb").write_bytes(b"evil")
        self.assertEqual(self.run_carry(base), 1)
        self.assertFalse((self.pool / "nano_1.0_aarch64.deb").exists())
        self.assertFalse(list(self.pool.glob("*.part")), "a failed carry must not leave staging files behind")

    def test_a_missing_deb_fails_the_run_instead_of_shrinking_the_repository(self) -> None:
        self.publish(
            {
                "nano_1.0_aarch64.deb": ("nano", "aarch64", b"nano"),
                "less_1.0_aarch64.deb": ("less", "aarch64", b"less"),
            }
        )
        base = self.serve()
        (self.site / "dists/stable/main/binary-aarch64/less_1.0_aarch64.deb").unlink()
        self.assertEqual(self.run_carry(base, retries=1), 1)

    def test_an_unreachable_channel_says_what_to_dispatch_instead(self) -> None:
        self.site.mkdir(parents=True)
        self.assertEqual(self.run_carry(self.serve()), 1)

    def test_an_index_without_sha256_is_refused(self) -> None:
        self.site.mkdir(parents=True)
        path = self.site / "dists/stable/main/binary-aarch64/Packages"
        path.parent.mkdir(parents=True)
        path.write_text(
            "Package: nano\nVersion: 1.0\nArchitecture: aarch64\n"
            "Filename: dists/stable/main/binary-aarch64/nano_1.0_aarch64.deb\n\n",
            encoding="utf-8",
        )
        self.assertEqual(self.run_carry(self.serve()), 1)

    def test_an_empty_channel_is_refused(self) -> None:
        self.site.mkdir(parents=True)
        for arch in ("aarch64", "x86_64", "all"):
            path = self.site / f"dists/stable/main/binary-{arch}/Packages"
            path.parent.mkdir(parents=True)
            path.write_text("", encoding="utf-8")
        self.assertEqual(self.run_carry(self.serve()), 1)


if __name__ == "__main__":
    unittest.main()
