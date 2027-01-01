#!/usr/bin/env python3
from __future__ import annotations

import gzip
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPTS = Path(__file__).resolve().parents[1] / "scripts"
GENERATE = SCRIPTS / "generate-repository.py"
VALIDATE = SCRIPTS / "validate-repository.py"
SIGN = SCRIPTS / "sign-repository.sh"
KEYS = SCRIPTS.parent / "keys"
PENDING_WORKFLOW = (
    SCRIPTS.parents[1] / "docs" / "phases" / "02-packages-toolchains" / "chat-phase3" / "ci-pending" / "package-repository.yml"
)
PENDING_RELEASE_WORKFLOW = (
    SCRIPTS.parents[1]
    / "docs"
    / "phases"
    / "02-packages-toolchains"
    / "chat-phase3"
    / "ci-pending"
    / "publish-bootstrap-release.yml"
)
TEST_PASSPHRASE = "codec-test-signing-passphrase"


def make_empty_deb(root: Path, output: Path, *, name: str = "codec-demo", arch: str = "all") -> Path:
    """A deb with an empty data.tar.

    tree-sitter-parsers_0.26_all.deb came out exactly like this and failed the
    whole k4 pool after seven roots had built (run 53100578658).
    """
    package_root = root / f"{name}-empty-{arch}"
    # No payload at all: dpkg-deb builds an empty data.tar, which is what termux
    # produced for tree-sitter-parsers_0.26_all.deb.
    empty_data = package_root / "data/data/com.codeci.ide/files/usr"
    empty_data.mkdir(parents=True)
    control = package_root / "DEBIAN"
    control.mkdir()
    (control / "control").write_text(
        "Package: %s\nVersion: 0.26\nArchitecture: %s\n"
        "Description: test CodeC subpackage\n" % (name, arch)
    )
    result = subprocess.run(
        ["dpkg-deb", "--build", str(package_root), str(output)],
        text=True,
        capture_output=True,
    )
    if result.returncode:
        raise AssertionError(result.stderr)
    return output


def make_deb(root: Path, output: Path, *, name: str = "codec-demo", arch: str = "aarch64", script: bool = False) -> Path:
    package_root = root / f"{name}-{arch}"
    data = package_root / "data/data/com.codeci.ide/files/usr/bin"
    data.mkdir(parents=True)
    (data / name).write_text("#!/system/bin/sh\necho demo\n")
    control = package_root / "DEBIAN"
    control.mkdir()
    (control / "control").write_text(
        "Package: %s\nVersion: 1.0\nArchitecture: %s\n"
        "Depends: busybox\nDescription: test CodeC package\n" % (name, arch)
    )
    if script:
        if name in {"coreutils", "less", "nano", "bat", "util-linux"}:
            prefix = "/data/data/com.codeci.ide/files/usr"
            values = {
                "coreutils": ("pager", "bin/pager", "libexec/coreutils/cat", "1", "share/man/man1/pager.1.gz", "pager.1.gz", "share/man/man1/cat.1.gz"),
                "less": ("pager", "bin/pager", "bin/less", "50", "share/man/man1/pager.1.gz", "pager.1.gz", "share/man/man1/less.1.gz"),
                "nano": ("editor", "bin/editor", "bin/nano", "50", "share/man/man1/editor.1.gz", "editor.1.gz", "share/man/man1/nano.1.gz"),
                # Round 2 catalog (Part 4.5): measured against the pinned
                # upstream .alternatives files (bat/bat.alternatives,
                # util-linux/more.alternatives); both below less's 50.
                "bat": ("pager", "bin/pager", "bin/bat", "10", "share/man/man1/pager.1.gz", "pager.1.gz", "share/man/man1/bat.1.gz"),
                "util-linux": ("pager", "bin/pager", "bin/more", "25", "share/man/man1/pager.1.gz", "pager.1.gz", "share/man/man1/more.1.gz"),
            }
            alt_name, alt_link, alt_target, priority, slave_link, slave_name, slave_target = values[name]
            postinst = control / "postinst"
            postinst.write_text(
                f"#!{prefix}/bin/sh\n"
                "# Automatically added by termux_step_create_alternatives\n"
                "if [ \"$1\" = 'configure' ] || [ \"$1\" = 'abort-upgrade' ] || [ \"$1\" = 'abort-deconfigure' ] || [ \"$1\" = 'abort-remove' ]; then\n"
                f"  if [ -x \"{prefix}/bin/update-alternatives\" ]; then\n"
                f"    update-alternatives \\\n      --install \"{prefix}/{alt_link}\" \"{alt_name}\" \"{prefix}/{alt_target}\" {priority} \\\n      --slave \"{prefix}/{slave_link}\" \"{slave_name}\" \"{prefix}/{slave_target}\"\n"
                "  fi\nfi\n"
                "# End automatically added section\n"
            )
            postinst.chmod(0o755)
            prerm = control / "prerm"
            prerm.write_text(
                f"#!{prefix}/bin/sh\n"
                "# Automatically added by termux_step_create_alternatives\n"
                "if [ \"$1\" = 'remove' ] || [ \"$1\" != 'upgrade' ]; then\n"
                f"  if [ -x \"{prefix}/bin/update-alternatives\" ]; then\n"
                f"    update-alternatives --remove \"{alt_name}\" \"{prefix}/{alt_target}\"\n"
                "  fi\nfi\n"
                "# End automatically added section\n"
            )
            prerm.chmod(0o755)
        else:
            postinst = control / "postinst"
            postinst.write_text("#!/system/bin/sh\necho unsafe\n")
            postinst.chmod(0o755)
    result = subprocess.run(
        ["dpkg-deb", "--build", str(package_root), str(output)],
        text=True,
        capture_output=True,
    )
    if result.returncode:
        raise AssertionError(result.stderr)
    return output


def make_signed_repository(root: Path, repo: Path) -> tuple[Path, str]:
    """Sign through a protected CI-only subkey exported from an offline primary."""
    offline_home = root / "gnupg-offline"
    offline_home.mkdir(mode=0o700)
    offline_env = dict(os.environ, GNUPGHOME=str(offline_home))
    identity = "CodeC Repository Test <repository-test@codeci.invalid>"
    key_options = [
        "gpg",
        "--batch",
        "--pinentry-mode",
        "loopback",
        "--passphrase",
        TEST_PASSPHRASE,
    ]
    subprocess.run(
        [*key_options, "--quick-generate-key", identity, "rsa2048", "cert", "1d"],
        env=offline_env,
        check=True,
        text=True,
        capture_output=True,
    )
    primary_listing = subprocess.run(
        ["gpg", "--batch", "--with-colons", "--fingerprint", "--list-secret-keys", identity],
        env=offline_env,
        check=True,
        text=True,
        capture_output=True,
    ).stdout
    primary_fingerprint = next(
        line.split(":")[9].upper()
        for line in primary_listing.splitlines()
        if line.startswith("fpr:")
    )
    subprocess.run(
        [*key_options, "--quick-add-key", primary_fingerprint, "rsa2048", "sign", "1d"],
        env=offline_env,
        check=True,
        text=True,
        capture_output=True,
    )
    complete_listing = subprocess.run(
        [
            "gpg",
            "--batch",
            "--with-colons",
            "--fingerprint",
            "--fingerprint",
            "--list-secret-keys",
            primary_fingerprint,
        ],
        env=offline_env,
        check=True,
        text=True,
        capture_output=True,
    ).stdout
    fingerprints = [
        line.split(":")[9].upper()
        for line in complete_listing.splitlines()
        if line.startswith("fpr:")
    ]
    if len(fingerprints) != 2:
        raise AssertionError(f"expected primary + signing subkey fingerprints: {complete_listing}")
    signing_fingerprint = fingerprints[1]

    keyring = root / "codec-test-keyring.gpg"
    public_key = subprocess.run(
        ["gpg", "--batch", "--export", primary_fingerprint],
        env=offline_env,
        check=True,
        capture_output=True,
    ).stdout
    keyring.write_bytes(public_key)
    protected_subkey = subprocess.run(
        [*key_options, "--export-secret-subkeys", f"{signing_fingerprint}!"],
        env=offline_env,
        check=True,
        capture_output=True,
    ).stdout
    if not protected_subkey:
        raise AssertionError("CI signing-subkey export is empty")

    ci_home = root / "gnupg-ci"
    ci_home.mkdir(mode=0o700)
    ci_env = dict(
        os.environ,
        GNUPGHOME=str(ci_home),
        CODEC_SIGNING_KEY_PASSPHRASE=TEST_PASSPHRASE,
    )
    subprocess.run(
        ["gpg", "--batch", "--import"],
        env=ci_env,
        input=protected_subkey,
        check=True,
        capture_output=True,
    )
    subprocess.run([str(SIGN), str(repo), signing_fingerprint], env=ci_env, check=True)
    return keyring, signing_fingerprint


def signed_validator(repo: Path, keyring: Path, fingerprint: str) -> list[str]:
    return [
        sys.executable,
        str(VALIDATE),
        str(repo),
        "--architectures",
        "aarch64",
        "--keyring",
        str(keyring),
        "--signing-fingerprint",
        fingerprint,
    ]


class RepositoryTest(unittest.TestCase):
    def test_signer_keeps_ci_passphrase_out_of_process_arguments(self) -> None:
        script = SIGN.read_text()
        self.assertIn("--passphrase-fd 0", script)
        self.assertNotIn('--passphrase "$CODEC_SIGNING_KEY_PASSPHRASE"', script)

    def test_pending_workflow_uses_committed_signing_fingerprint_field(self) -> None:
        fields = dict(
            line.split("=", 1)
            for line in (KEYS / "codec-archive-keyring-v1.fingerprints").read_text().splitlines()
            if "=" in line
        )
        self.assertEqual(set(fields), {"primary", "signing"})
        workflow = PENDING_WORKFLOW.read_text()
        self.assertIn('grep -qx "signing=$fingerprint"', workflow)
        self.assertNotIn('grep -qx "signing_subkey=$fingerprint"', workflow)
        self.assertNotIn('list-secret-keys "$fingerprint!"', workflow)
        self.assertIn('sign-repository.sh packages/dev "$fingerprint"', workflow)

    def test_pending_bootstrap_release_describes_signed_trust(self) -> None:
        workflow = PENDING_RELEASE_WORKFLOW.read_text()
        self.assertNotIn("HTTPS + SHA-256 only", workflow)
        self.assertIn("signed `InRelease` and `Release.gpg`", workflow)
        self.assertIn("etc/apt/keyrings/codec-archive-keyring-v1.gpg", workflow)
        self.assertIn("no private material", workflow)

    @unittest.skipUnless(shutil.which("gpg"), "requires gpg")
    def test_committed_public_keyring_matches_pinned_fingerprints(self) -> None:
        expected = {
            line.split("=", 1)[1].strip().upper()
            for line in (KEYS / "codec-archive-keyring-v1.fingerprints").read_text().splitlines()
            if "=" in line
        }
        self.assertEqual(len(expected), 2)
        for key in (
            KEYS / "codec-archive-keyring-v1.gpg",
            KEYS / "codec-archive-keyring-v1.asc",
        ):
            result = subprocess.run(
                ["gpg", "--batch", "--show-keys", "--with-colons", "--fingerprint", "--fingerprint", str(key)],
                text=True,
                capture_output=True,
            )
            self.assertEqual(result.returncode, 0, result.stderr)
            records = result.stdout.splitlines()
            self.assertFalse(any(line.startswith(("sec:", "ssb:")) for line in records))
            actual = {
                line.split(":")[9].upper()
                for line in records
                if line.startswith("fpr:")
            }
            self.assertEqual(actual, expected)

    def test_generates_and_validates_apt_tree(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            make_deb(root, debs / "codec-demo_1:0_aarch64.deb")
            repo = root / "repo"
            subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(repo), "--architectures", "aarch64"],
                check=True,
            )
            subprocess.run(
                [sys.executable, str(VALIDATE), str(repo), "--architectures", "aarch64"],
                check=True,
            )
            manifest = json.loads((repo / "repository.json").read_text())
            self.assertEqual(manifest["package"], "com.codeci.ide")
            self.assertEqual(manifest["prefix"], "/data/data/com.codeci.ide/files/usr")
            release_text = (repo / "dists/stable/Release").read_text()
            self.assertIn(" main/binary-aarch64/Packages", release_text)
            self.assertNotIn(" dists/stable/main/", release_text)
            self.assertNotIn("\n\n", release_text)
            self.assertIn("\nSHA256:\n", release_text)
            self.assertIn("\nMD5Sum:\n", release_text)
            published_debs = list((repo / "dists/stable/main/binary-aarch64").glob("*.deb"))
            self.assertEqual(len(published_debs), 1)
            self.assertNotIn(":", published_debs[0].name)
            packages = repo / "dists/stable/main/binary-aarch64/Packages"
            self.assertIn("SHA256:", packages.read_text())
            self.assertEqual(gzip.decompress((packages.parent / "Packages.gz").read_bytes()), packages.read_bytes())

    def test_rejects_hashes_after_blank_release_stanza(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            make_deb(root, debs / "codec-demo_1.0_aarch64.deb")
            repo = root / "repo"
            subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(repo), "--architectures", "aarch64"],
                check=True,
            )
            release = repo / "dists/stable/Release"
            release.write_text(release.read_text().replace("\nSHA256:\n", "\n\nSHA256:\n", 1))
            release.with_name("Release.sha256").write_text(
                f"{hashlib.sha256(release.read_bytes()).hexdigest()}  Release\n"
            )
            result = subprocess.run(
                [sys.executable, str(VALIDATE), str(repo), "--architectures", "aarch64"],
                text=True,
                capture_output=True,
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("blank stanza separator", result.stderr)

    @unittest.skipUnless(shutil.which("gpg") and shutil.which("gpgv"), "requires gpg and gpgv")
    def test_signed_repository_verifies_with_required_key(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            make_deb(root, debs / "codec-demo_1.0_aarch64.deb")
            repo = root / "repo"
            subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(repo), "--architectures", "aarch64"],
                check=True,
            )
            keyring, fingerprint = make_signed_repository(root, repo)
            result = subprocess.run(
                signed_validator(repo, keyring, fingerprint), text=True, capture_output=True
            )
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("signed", result.stdout)
            self.assertTrue((repo / "dists/stable/InRelease").is_file())
            self.assertTrue((repo / "dists/stable/Release.gpg").is_file())

    @unittest.skipUnless(shutil.which("gpg") and shutil.which("gpgv"), "requires gpg and gpgv")
    def test_signed_validation_rejects_missing_or_tampered_metadata(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            make_deb(root, debs / "codec-demo_1.0_aarch64.deb")
            repo = root / "repo"
            subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(repo), "--architectures", "aarch64"],
                check=True,
            )
            keyring, fingerprint = make_signed_repository(root, repo)
            inrelease = repo / "dists/stable/InRelease"
            inrelease.unlink()
            missing = subprocess.run(
                signed_validator(repo, keyring, fingerprint), text=True, capture_output=True
            )
            self.assertNotEqual(missing.returncode, 0)
            self.assertIn("missing signed repository metadata", missing.stderr)

            # Re-sign, then alter Release and its unsigned sidecar. A sidecar
            # from the same compromised host must never substitute for OpenPGP.
            subprocess.run(
                [str(SIGN), str(repo), fingerprint],
                env=dict(
                    os.environ,
                    GNUPGHOME=str(root / "gnupg-ci"),
                    CODEC_SIGNING_KEY_PASSPHRASE=TEST_PASSPHRASE,
                ),
                check=True,
            )
            release = repo / "dists/stable/Release"
            release.write_text(release.read_text() + "X-Tampered: yes\n")
            sidecar = release.with_name("Release.sha256")
            sidecar.write_text(f"{hashlib.sha256(release.read_bytes()).hexdigest()}  Release\n")
            tampered = subprocess.run(
                signed_validator(repo, keyring, fingerprint), text=True, capture_output=True
            )
            self.assertNotEqual(tampered.returncode, 0)
            self.assertIn("InRelease cleartext does not exactly match Release", tampered.stderr)

    @unittest.skipUnless(shutil.which("gpg") and shutil.which("gpgv"), "requires gpg and gpgv")
    def test_signed_validation_rejects_changed_packages_index(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            make_deb(root, debs / "codec-demo_1.0_aarch64.deb")
            repo = root / "repo"
            subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(repo), "--architectures", "aarch64"],
                check=True,
            )
            keyring, fingerprint = make_signed_repository(root, repo)
            packages = repo / "dists/stable/main/binary-aarch64/Packages"
            packages.write_text(packages.read_text() + "# changed\n")
            result = subprocess.run(
                signed_validator(repo, keyring, fingerprint), text=True, capture_output=True
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("Release SHA256 mismatch", result.stderr)

    def test_an_empty_subpackage_is_skipped_but_an_empty_root_is_refused(self) -> None:
        """One empty arch-independent subpackage cost the whole k4 pool.

        Run 53100578658: 'tree-sitter-parsers_0.26_all.deb: package has no payload
        members', after all seven roots had built. An empty deb carries nothing, so
        the generator skips it — but if that name is one of the requested roots the
        channel would silently lose a package, so that fails instead.
        """
        import subprocess

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            make_deb(root, debs / "codec-demo_1.0_aarch64.deb")
            empty = make_empty_deb(root, debs / "tree-sitter-parsers_0.26_all.deb",
                                   name="tree-sitter-parsers")
            script = GENERATE
            env = {"PYTHONPATH": str(SCRIPTS),
                   "PATH": "/usr/bin:/bin"}
            out = root / "repo-sub"
            result = subprocess.run(
                ["python3", str(script), str(debs), str(out), "--architectures", "aarch64"],
                env=env, capture_output=True, text=True,
            )
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("skipping empty subpackage", result.stdout)
            self.assertFalse(any("tree-sitter-parsers" in item.name for item in out.rglob("*.deb")),
                             "the empty deb must not be published")
            self.assertTrue(empty.exists())
            env_roots = dict(env, CODEC_REPO_ROOTS="tree-sitter-parsers")
            out2 = root / "repo-root"
            result = subprocess.run(
                ["python3", str(script), str(debs), str(out2), "--architectures", "aarch64"],
                env=env_roots, capture_output=True, text=True,
            )
            self.assertNotEqual(result.returncode, 0, "an empty ROOT must fail")
            self.assertIn("requested ROOT with no payload members", result.stderr)

    def test_rejects_maintainer_scripts(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            make_deb(root, debs / "unsafe_1.0_aarch64.deb", name="unsafe", script=True)
            result = subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(root / "repo"), "--architectures", "aarch64"],
                text=True,
                capture_output=True,
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("maintainer scripts", result.stderr)

    def test_allows_only_reviewed_alternative_scripts(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            for name in ("coreutils", "less", "nano", "bat", "util-linux"):
                make_deb(root, debs / f"{name}_1.0_aarch64.deb", name=name, script=True)
            subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(root / "repo"), "--architectures", "aarch64"],
                check=True,
            )

    def test_rejects_tampered_bat_alternatives_script(self) -> None:
        """Round 2 (Part 4.5): a bat postinst that is not byte-exact the
        reviewed alternatives script — e.g. one claiming pager priority
        999 and hijacking the default pager — must be refused at publish
        time."""
        prefix = "/data/data/com.codeci.ide/files/usr"
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            package_root = root / "bat-aarch64"
            data = package_root / "data/data/com.codeci.ide/files/usr/bin"
            data.mkdir(parents=True)
            (data / "bat").write_text("demo")
            control = package_root / "DEBIAN"
            control.mkdir()
            (control / "control").write_text(
                "Package: bat\nVersion: 1.0\nArchitecture: aarch64\nDescription: test\n"
            )
            postinst = control / "postinst"
            postinst.write_text(
                f"#!{prefix}/bin/sh\n"
                "if [ \"$1\" = 'configure' ] || [ \"$1\" = 'abort-upgrade' ] || [ \"$1\" = 'abort-deconfigure' ] || [ \"$1\" = 'abort-remove' ]; then\n"
                f"  if [ -x \"{prefix}/bin/update-alternatives\" ]; then\n"
                f"    update-alternatives \\\n      --install \"{prefix}/bin/pager\" \"pager\" \"{prefix}/bin/bat\" 999 \\\n      --slave \"{prefix}/share/man/man1/pager.1.gz\" \"pager.1.gz\" \"{prefix}/share/man/man1/bat.1.gz\"\n"
                "  fi\nfi\n"
            )
            postinst.chmod(0o755)
            prerm = control / "prerm"
            prerm.write_text(
                f"#!{prefix}/bin/sh\n"
                "if [ \"$1\" = 'remove' ] || [ \"$1\" != 'upgrade' ]; then\n"
                f"  if [ -x \"{prefix}/bin/update-alternatives\" ]; then\n"
                f"    update-alternatives --remove \"pager\" \"{prefix}/bin/bat\"\n"
                "  fi\nfi\n"
            )
            prerm.chmod(0o755)
            make = subprocess.run(
                ["dpkg-deb", "--build", str(package_root), str(debs / "bat_1.0_aarch64.deb")],
                text=True,
                capture_output=True,
            )
            self.assertEqual(make.returncode, 0, make.stderr)
            result = subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(root / "repo"), "--architectures", "aarch64"],
                text=True,
                capture_output=True,
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("unexpected alternatives target", result.stderr)

    def test_rejects_wrong_prefix_and_traversal_helper(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            package_root = root / "bad-aarch64"
            data = package_root / "data/data/com.termux/files/usr/bin"
            data.mkdir(parents=True)
            (data / "bad").write_text("bad")
            control = package_root / "DEBIAN"
            control.mkdir()
            (control / "control").write_text(
                "Package: bad\nVersion: 1.0\nArchitecture: aarch64\nDescription: bad\n"
            )
            make = subprocess.run(
                ["dpkg-deb", "--build", str(package_root), str(debs / "bad.deb")],
                text=True,
                capture_output=True,
            )
            self.assertEqual(make.returncode, 0, make.stderr)
            result = subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(root / "repo"), "--architectures", "aarch64"],
                text=True,
                capture_output=True,
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertRegex(result.stderr, "prefix|Termux")

            sys.path.insert(0, str(SCRIPTS))
            from repository_lib import PackageError, _safe_relative

            with self.assertRaises(PackageError):
                _safe_relative("./data/data/com.codeci.ide/files/usr/../escape", package=Path("x.deb"))

    def test_validation_accepts_relative_repository_path(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            make_deb(root, debs / "relative_1.0_aarch64.deb", name="relative")
            repo = root / "repo"
            subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(repo), "--architectures", "aarch64"],
                check=True,
            )
            subprocess.run(
                [sys.executable, str(VALIDATE), "repo", "--architectures", "aarch64"],
                cwd=root,
                check=True,
            )

    def test_validation_detects_changed_package(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            debs = root / "debs"
            debs.mkdir()
            deb = make_deb(root, debs / "codec-demo_1.0_aarch64.deb")
            repo = root / "repo"
            subprocess.run(
                [sys.executable, str(GENERATE), str(debs), str(repo), "--architectures", "aarch64"],
                check=True,
            )
            published = next((repo / "dists/stable/main/binary-aarch64").glob("*.deb"))
            with published.open("ab") as stream:
                stream.write(b"changed")
            result = subprocess.run(
                [sys.executable, str(VALIDATE), str(repo), "--architectures", "aarch64"],
                text=True,
                capture_output=True,
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("mismatch", result.stderr.lower())


if __name__ == "__main__":
    unittest.main()


class PayloadLineTest(unittest.TestCase):
    """dpkg-deb --contents lines, including the ones with spaces in the path."""

    def setUp(self) -> None:
        import sys
        sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "scripts"))
        import repository_lib
        self.lib = repository_lib

    def test_a_plain_file(self) -> None:
        member, target = self.lib._payload_line(
            "-rw-r--r-- root/root      1234 2026-08-20 15:24 ./data/data/com.codeci.ide/files/usr/bin/tool"
        )
        self.assertEqual(member, "./data/data/com.codeci.ide/files/usr/bin/tool")
        self.assertIsNone(target)

    def test_a_path_with_spaces_is_not_a_parse_error(self) -> None:
        """cmake ships 'Borland Makefiles.rst'; refusing it killed a built leg."""
        member, target = self.lib._payload_line(
            "-rw------- 0/0              66 2026-08-20 15:24 "
            "./data/data/com.codeci.ide/files/usr/share/cmake-4.4/Help/generator/Borland Makefiles.rst"
        )
        self.assertTrue(member.endswith("Borland Makefiles.rst"))
        self.assertIsNone(target)

    def test_a_symlink_keeps_its_target(self) -> None:
        member, target = self.lib._payload_line(
            "lrwxrwxrwx root/root         0 2026-08-20 15:24 ./data/data/com.codeci.ide/files/usr/bin/x -> /system/bin/x"
        )
        self.assertTrue(member.endswith("/usr/bin/x"))
        self.assertEqual(target, "/system/bin/x")

    def test_a_regular_file_named_like_an_arrow_is_not_split(self) -> None:
        member, target = self.lib._payload_line(
            "-rw-r--r-- root/root         1 2026-08-20 15:24 ./data/data/com.codeci.ide/files/usr/share/a -> b.txt"
        )
        self.assertTrue(member.endswith("a -> b.txt"))
        self.assertIsNone(target)

    def test_a_line_without_a_member_fails_loudly(self) -> None:
        with self.assertRaises(self.lib.PackageError):
            self.lib._payload_line("garbage without a path")

