#!/usr/bin/env python3
"""Hermetic coverage for the narrowly scoped recipe transport overrides."""

from __future__ import annotations

import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OVERRIDES = ROOT / "scripts" / "apply-recipe-overrides.sh"


class RecipeOverrideTest(unittest.TestCase):
    def test_parallel_comes_from_the_canonical_gnu_host(self) -> None:
        """Both K2 legs died at the mirrors.kernel.org download, saying nothing.

        The tarball and its hash are unchanged; only the host moves, to the one
        that keeps every GNU release.
        """
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            recipe_dir = tree / "packages" / "parallel"
            recipe_dir.mkdir(parents=True)
            recipe = recipe_dir / "build.sh"
            recipe.write_text(
                'TERMUX_PKG_VERSION="20260622"\n'
                "TERMUX_PKG_SRCURL=https://mirrors.kernel.org/gnu/parallel/parallel-${TERMUX_PKG_VERSION}.tar.bz2\n"
                "TERMUX_PKG_SHA256=bcdb706d92a9f0a496c05e143d90c26b57e1848f06842c7de419dc3efb56a865\n"
            )
            for package in ("attr", "libacl"):
                path = tree / "packages" / package
                path.mkdir(parents=True)
                (path / "build.sh").write_text('TERMUX_PKG_SRCURL=https://example.invalid/source\n')
            subprocess.run(["bash", str(OVERRIDES), str(tree)], capture_output=True, text=True, check=False)
            text = recipe.read_text()
            self.assertIn("https://ftp.gnu.org/gnu/parallel/parallel-${TERMUX_PKG_VERSION}.tar.bz2", text)
            self.assertIn("bcdb706d92a9f0a496c05e143d90c26b57e1848f06842c7de419dc3efb56a865", text)

    def _subversion_fixture(self, tree: Path, body: str | None = None) -> Path:
        recipe_dir = tree / "packages" / "subversion"
        recipe_dir.mkdir(parents=True)
        recipe = recipe_dir / "build.sh"
        recipe.write_text(
            body
            if body is not None
            else (
                'TERMUX_PKG_VERSION="1.14.5"\n'
                "termux_step_post_make_install() {\n"
                "\tmake -j 4 install-swig-pl-lib\n"
                "\tmake -j 4 install-swig-pl\n"
                '\tmv "x86_64-linux-gnu/perl/$host_perl_version/"* \\\n'
                '\t\t"perl5/site_perl/$perl_version/${TERMUX_ARCH}-android"\n'
                "}\n"
            )
        )
        for package in ("attr", "libacl"):
            path = tree / "packages" / package
            path.mkdir(parents=True)
            (path / "build.sh").write_text('TERMUX_PKG_SRCURL=https://example.invalid/source\n')
        return recipe

    def test_subversion_perl_bindings_relocate_idempotently(self) -> None:
        """`mv` onto a non-empty directory failed both K9 legs.

        The relocation itself is fine — getting host-perl-built modules into the
        target perl's tree — but it must survive a prefix that already holds
        them. The override redefines the step last (bash takes the later
        definition) and merges with cp -a instead of moving.
        """
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            recipe = self._subversion_fixture(tree)
            subprocess.run(["bash", str(OVERRIDES), str(tree)], capture_output=True, text=True, check=False)
            text = recipe.read_text()
            self.assertIn("CodeC: idempotent perl-binding relocation", text)
            self.assertIn('cp -a "x86_64-linux-gnu/perl/$host_perl_version/."', text)
            self.assertIn("install-swig-pl", text)
            # The override must be a valid script: it is appended to a shell file.
            self.assertEqual(subprocess.run(["bash", "-n", str(recipe)], capture_output=True).returncode, 0)
            # Applying twice must not redefine the function twice.
            subprocess.run(["bash", str(OVERRIDES), str(tree)], capture_output=True, text=True, check=False)
            self.assertEqual(recipe.read_text().count("CodeC: idempotent perl-binding relocation"), 1)

    def test_subversion_override_fails_loud_on_recipe_drift(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._subversion_fixture(tree, body='TERMUX_PKG_VERSION="9"\n')
            result = subprocess.run(["bash", str(OVERRIDES), str(tree)], capture_output=True, text=True, check=False)
            self.assertEqual(result.returncode, 1)
            self.assertIn("subversion recipe no longer relocates perl bindings", result.stderr)

    def test_apr_util_comes_from_the_apache_archive(self) -> None:
        """Apache drops superseded releases from downloads.apache.org.

        The pinned recipe builds apr-util 1.6.5 while the live mirror serves
        1.6.6, so both K9 legs failed on that 404 (run 52800534173). The archive
        host keeps every release, and the hash in the recipe still verifies the
        same tarball — the rewrite moves transport only.
        """
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            recipe_dir = tree / "packages" / "apr-util"
            recipe_dir.mkdir(parents=True)
            recipe = recipe_dir / "build.sh"
            recipe.write_text(
                'TERMUX_PKG_VERSION="1.6.5"\n'
                'TERMUX_PKG_SRCURL="https://downloads.apache.org/apr/apr-util-${TERMUX_PKG_VERSION}.tar.gz"\n'
                'TERMUX_PKG_SHA256=f43a1c8c79eef497a022ec6c99dddbdf57e42001da6ccbfae259631ed5aa2805\n'
            )
            # The transport blocks that run before this one need their fixtures.
            for package in ("attr", "libacl"):
                path = tree / "packages" / package
                path.mkdir(parents=True)
                (path / "build.sh").write_text('TERMUX_PKG_SRCURL=https://example.invalid/source\n')

            result = subprocess.run(
                ["bash", str(OVERRIDES), str(tree)], capture_output=True, text=True, check=False
            )
            self.assertNotIn("failed to move apr-util", result.stderr)
            text = recipe.read_text()
            self.assertIn("https://archive.apache.org/dist/apr/apr-util-${TERMUX_PKG_VERSION}.tar.gz", text)
            self.assertNotIn("downloads.apache.org/apr/", text)
            # The version and hash are still the pinned ones: transport only.
            self.assertIn('TERMUX_PKG_VERSION="1.6.5"', text)
            self.assertIn("f43a1c8c79eef497a022ec6c99dddbdf57e42001da6ccbfae259631ed5aa2805", text)

    def test_apr_util_rewrite_leaves_other_apache_urls_alone(self) -> None:
        """Only apr-util moves: other Apache downloads keep their host."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            recipe_dir = tree / "packages" / "apr-util"
            recipe_dir.mkdir(parents=True)
            (recipe_dir / "build.sh").write_text(
                'TERMUX_PKG_SRCURL="https://downloads.apache.org/apr/apr-util-1.6.5.tar.gz"\n'
            )
            other = tree / "packages" / "zlib"
            other.mkdir(parents=True)
            (other / "build.sh").write_text(
                'TERMUX_PKG_SRCURL="https://downloads.apache.org/zlib/zlib-1.3.tar.gz"\n'
            )
            for package in ("attr", "libacl"):
                path = tree / "packages" / package
                path.mkdir(parents=True)
                (path / "build.sh").write_text('TERMUX_PKG_SRCURL=https://example.invalid/source\n')

            subprocess.run(["bash", str(OVERRIDES), str(tree)], capture_output=True, text=True, check=False)
            self.assertIn("downloads.apache.org/zlib/", (other / "build.sh").read_text())
            self.assertIn("archive.apache.org/dist/apr/", (recipe_dir / "build.sh").read_text())

    def test_util_macros_uses_xorg_download_mirror(self) -> None:
        """The CI timeout host is replaced without changing the source file."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            recipe_dir = tree / "packages" / "xorg-util-macros"
            recipe_dir.mkdir(parents=True)
            recipe = recipe_dir / "build.sh"
            recipe.write_text(
                'TERMUX_PKG_SRCURL=https://xorg.freedesktop.org/releases/individual/'
                'util/util-macros-${TERMUX_PKG_VERSION}.tar.xz\n'
            )

            # The other required recipe fixtures exercise their existing paths
            # while keeping this test focused on the util-macros rewrite.
            for package in ("attr", "libacl"):
                path = tree / "packages" / package
                path.mkdir(parents=True)
                (path / "build.sh").write_text('TERMUX_PKG_SRCURL=https://example.invalid/source\n')
            dpkg = tree / "packages" / "dpkg"
            dpkg.mkdir(parents=True)
            (dpkg / "dpkg-perl.subpackage.sh").write_text(
                'TERMUX_SUBPKG_DEPENDS="perl, clang, make"\n'
            )
            # Verbatim TERMUX_PKG_DEPENDS from the pinned upstream revision
            # (termux-packages @ 1bbe66903526df2e8af51e704316bc68ede72603,
            # packages/apt/build.sh line 11).
            apt_depends = (
                "TERMUX_PKG_DEPENDS=\"coreutils, dpkg, findutils, gpgv, grep, "
                "libandroid-glob, libbz2, libc++, libiconv, libgcrypt, "
                "libgnutls, liblz4, liblzma, sed, termux-keyring, "
                "termux-licenses, xxhash, zlib, zstd\"\n"
            )
            apt = tree / "packages" / "apt"
            apt.mkdir(parents=True)
            (apt / "build.sh").write_text(
                apt_depends
                + '\t\techo "# The main termux repository, with cloudflare cache"\n'
                + '\t\techo "deb https://packages-cf.termux.dev/apt/termux-main/ stable main"\n'
                + '\t\techo "# The main termux repository, without cloudflare cache"\n'
                + '\t\techo "# deb https://packages.termux.dev/apt/termux-main/ stable main"\n'
            )

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            text = recipe.read_text()
            self.assertIn(
                "https://ftp.x.org/pub/individual/util/util-macros-",
                text,
            )
            self.assertNotIn("https://xorg.freedesktop.org/releases/", text)
            self.assertNotIn("https://www.x.org/releases/", text)

            # Part B (2026-08-23): exactly `termux-keyring` is removed from
            # apt's runtime dependencies; every other dependency stays
            # byte-identical, and termux-licenses survives (it provides
            # $PREFIX/share/LICENSES/*, the target of packaged license
            # symlinks such as nano's share/licenses/nano).
            apt_text = (apt / "build.sh").read_text()
            self.assertNotIn("termux-keyring", apt_text)
            self.assertIn(
                "TERMUX_PKG_DEPENDS=\"coreutils, dpkg, findutils, gpgv, grep, "
                "libandroid-glob, libbz2, libc++, libiconv, libgcrypt, "
                "libgnutls, liblz4, liblzma, sed, "
                "termux-licenses, xxhash, zlib, zstd\"",
                apt_text,
            )
            # The sources.list rewrite still applies to the same recipe.
            self.assertIn(
                "deb [signed-by=/data/data/com.codeci.ide/files/usr/etc/apt/keyrings/"
                "codec-archive-keyring-v1.gpg] https://pabi277.github.io/CodeC/dev stable main",
                apt_text,
            )
            self.assertNotIn("trusted=yes", apt_text)

    def test_apt_override_fails_loud_without_termux_keyring(self) -> None:
        """A pinned-recipe drift that drops the expected dependency line
        shape must abort the build instead of silently skipping."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            for package in ("attr", "libacl"):
                path = tree / "packages" / package
                path.mkdir(parents=True)
                (path / "build.sh").write_text(
                    'TERMUX_PKG_SRCURL=https://example.invalid/source\n'
                )
            (tree / "packages" / "xorg-util-macros").mkdir(parents=True)
            (tree / "packages" / "xorg-util-macros" / "build.sh").write_text(
                'TERMUX_PKG_SRCURL=https://xorg.freedesktop.org/releases/'
                'individual/util/util-macros-${TERMUX_PKG_VERSION}.tar.xz\n'
            )
            dpkg = tree / "packages" / "dpkg"
            dpkg.mkdir(parents=True)
            (dpkg / "dpkg-perl.subpackage.sh").write_text(
                'TERMUX_SUBPKG_DEPENDS="perl, clang, make"\n'
            )
            apt = tree / "packages" / "apt"
            apt.mkdir(parents=True)
            (apt / "build.sh").write_text(
                'TERMUX_PKG_DEPENDS="coreutils, dpkg"\n'
                '\t\techo "# The main termux repository, with cloudflare cache"\n'
                '\t\techo "deb https://packages-cf.termux.dev/apt/termux-main/ stable main"\n'
                '\t\techo "# The main termux repository, without cloudflare cache"\n'
                '\t\techo "# deb https://packages.termux.dev/apt/termux-main/ stable main"\n'
            )

            result = subprocess.run(
                [str(OVERRIDES), str(tree)], text=True, capture_output=True
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("termux-keyring", result.stderr)

    # ------------------------------------------------------------------
    # Round 2 catalog (Part 4.5): the bash and git overrides.
    #
    # The apt recipe is mandatory for the script to reach the round 2
    # blocks (it exits 1 when absent); the other legacy fixtures are
    # optional and skipped when missing.
    # ------------------------------------------------------------------

    def _write_apt_fixture(self, tree: Path) -> Path:
        apt = tree / "packages" / "apt"
        apt.mkdir(parents=True)
        (apt / "build.sh").write_text(
            'TERMUX_PKG_DEPENDS="coreutils, dpkg, findutils, gpgv, grep, '
            'libandroid-glob, libbz2, libc++, libiconv, libgcrypt, '
            'libgnutls, liblz4, liblzma, sed, termux-keyring, '
            'termux-licenses, xxhash, zlib, zstd"\n'
            '\t\techo "# The main termux repository, with cloudflare cache"\n'
            '\t\techo "deb https://packages-cf.termux.dev/apt/termux-main/ stable main"\n'
            '\t\techo "# The main termux repository, without cloudflare cache"\n'
            '\t\techo "# deb https://packages.termux.dev/apt/termux-main/ stable main"\n'
        )
        return apt

    def test_bash_termux_tools_removed_for_repository_build(self) -> None:
        """bash (a round 2 dependency via libtool) must lose termux-tools
        in the repository build too, not only in the bootstrap build."""
        bash_depends = 'TERMUX_PKG_DEPENDS="libandroid-support, libiconv, readline (>= 8.3), termux-tools"\n'
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)
            bash = tree / "packages" / "bash"
            bash.mkdir(parents=True)
            (bash / "build.sh").write_text(bash_depends)

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            self.assertEqual((bash / "build.sh").read_text(),
                             'TERMUX_PKG_DEPENDS="libandroid-support, libiconv, readline (>= 8.3)"\n')
            self.assertNotIn("termux-tools", (bash / "build.sh").read_text())

    def test_zsh_termux_tools_removed_for_repository_build(self) -> None:
        """Phase 108.1 (chunk K1): zsh loses exactly termux-tools — the
        official Termux command set owns `pkg`, which CodeC writes itself —
        and keeps the rest of its runtime dependencies byte-identical."""
        zsh_depends = (
            'TERMUX_PKG_DEPENDS="libandroid-support, libcap, ncurses, termux-tools, pcre2"\n'
        )
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)
            zsh = tree / "packages" / "zsh"
            zsh.mkdir(parents=True)
            (zsh / "build.sh").write_text(zsh_depends)

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            self.assertEqual(
                (zsh / "build.sh").read_text(),
                'TERMUX_PKG_DEPENDS="libandroid-support, libcap, ncurses, pcre2"\n',
            )

    def test_mandoc_maintainer_scripts_are_stubbed(self) -> None:
        """Run 52734892816 built all 14 K1 packages and then failed our own gate:
        'mandoc_1.14.6-6_aarch64.deb: maintainer scripts are not allowed:
        postinst'. The global stub loses to a recipe-level definition (the
        recipe is sourced last), so the mandoc recipe itself must be stubbed —
        and stubbed last, so the last-definition rule lands on the stub."""
        recipe_body = (
            'TERMUX_PKG_VERSION=1.14.6\n'
            'termux_step_create_debscripts() {\n'
            '\techo "makewhatis -Q" > postinst\n'
            '}\n'
        )
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)
            mandoc = tree / "packages" / "mandoc"
            mandoc.mkdir(parents=True)
            (mandoc / "build.sh").write_text(recipe_body)

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            text = (mandoc / "build.sh").read_text()
            self.assertIn("CodeC: mandoc maintainer scripts forbidden", text)
            # The stub must be the last definition in the file to win.
            self.assertTrue(text.rstrip().endswith("termux_step_create_debscripts() { :; }"))
            # Two definitions: the guarded stub helper and the sweep's own heredoc.
        self.assertEqual(text.count("termux_step_create_debscripts() { :; }"), 2)

    def test_fish_fluent_dependency_moves_off_codeberg(self) -> None:
        """fish 4.8.1's Cargo.lock fetches fluent-ftl-tools from codeberg.org,
        which the build container could not reach (run 52719197286). The recipe
        hook must rewrite the host in both manifests and abort if anything is
        left behind — the revision string, and therefore cargo's own check, is
        untouched."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)
            fish = tree / "packages" / "fish"
            fish.mkdir(parents=True)
            (fish / "build.sh").write_text(
                'TERMUX_PKG_VERSION=4.8.1\n'
                'TERMUX_PKG_BUILD_IN_SRC=true\n'
            )

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            recipe = (fish / "build.sh").read_text()
            self.assertEqual(recipe.count("termux_step_post_get_source() {"), 1)
            self.assertIn("github.com/danielrainer/fluent-ftl-tools", recipe)
            self.assertIn("5917664c8f2e4928ef1e480ff5c13bbe1e226066", recipe)

            # Run the hook body against the manifests it will meet in the source.
            src = Path(tmp) / "src"
            src.mkdir()
            (src / "Cargo.toml").write_text(
                '[workspace.dependencies]\n'
                'fluent-ftl-tools = { git = "https://codeberg.org/danielrainer/'
                'fluent-ftl-tools", rev = "5917664c8f2e4928ef1e480ff5c13bbe1e226066" }\n'
            )
            (src / "Cargo.lock").write_text(
                '[[package]]\nname = "fluent-ftl-tools"\nversion = "0.1.0"\n'
                'source = "git+https://codeberg.org/danielrainer/fluent-ftl-tools'
                '?rev=5917664c8f2e4928ef1e480ff5c13bbe1e226066#5917664c8f2e4928ef1e480ff5c13bbe1e226066"\n'
            )
            hook = subprocess.run(
                ["sed", "-n", "/^termux_step_post_get_source()/,/^}/p", str(fish / "build.sh")],
                check=True, text=True, capture_output=True,
            ).stdout
            script = hook + "\ntermux_step_post_get_source\n"
            runner = subprocess.run(
                ["bash", "-euo", "pipefail", "-c",
                 "termux_error_exit() { echo \"ABORT: $*\" >&2; exit 9; }\n" + script],
                cwd=src, text=True, capture_output=True,
            )
            self.assertEqual(runner.returncode, 0, runner.stderr)

            manifest = (src / "Cargo.toml").read_text()
            lock = (src / "Cargo.lock").read_text()
            self.assertIn("https://github.com/danielrainer/fluent-ftl-tools", manifest)
            self.assertIn("git+https://github.com/danielrainer/fluent-ftl-tools", lock)
            self.assertNotIn("codeberg", manifest + lock)
            # The pinned revision survives the host swap in both files.
            self.assertEqual(manifest.count("5917664c8f2e4928ef1e480ff5c13bbe1e226066"), 1)
            self.assertEqual(lock.count("5917664c8f2e4928ef1e480ff5c13bbe1e226066"), 2)

    def test_zsh_source_moved_to_the_pub_old_archive(self) -> None:
        """zsh.org keeps only the newest release in /pub; the pinned 5.9.2 now
        404s there (run 52715292778). The rewrite must move the path to
        /pub/old and leave the recipe's own SHA-256 pin in place — zsh.org's
        published SHA256SUM lists the same hash for that file, which is what
        makes the rewrite safe rather than a source swap."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)
            zsh = tree / "packages" / "zsh"
            zsh.mkdir(parents=True)
            (zsh / "build.sh").write_text(
                'TERMUX_PKG_VERSION=5.9.2\n'
                'TERMUX_PKG_SRCURL="https://www.zsh.org/pub/zsh-${TERMUX_PKG_VERSION}.tar.xz"\n'
                'TERMUX_PKG_SHA256=36fa734374b44783582cec09bcd67822e2f992c779ec1624ab5596df078d2f81\n'
                'TERMUX_PKG_DEPENDS="libandroid-support, libcap, ncurses, termux-tools, pcre2"\n'
            )

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            text = (zsh / "build.sh").read_text()
            self.assertIn('https://www.zsh.org/pub/old/zsh-${TERMUX_PKG_VERSION}.tar.xz', text)
            self.assertNotIn('https://www.zsh.org/pub/zsh-', text)
            self.assertIn(
                'TERMUX_PKG_SHA256=36fa734374b44783582cec09bcd67822e2f992c779ec1624ab5596df078d2f81',
                text,
            )
            self.assertNotIn("termux-tools", text)

    def test_zsh_override_leaves_a_recipe_without_termux_tools_alone(self) -> None:
        """A future pin that already dropped termux-tools is not rewritten;
        every other dependency keeps its exact order and text."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)
            zsh = tree / "packages" / "zsh"
            zsh.mkdir(parents=True)
            (zsh / "build.sh").write_text(
                'TERMUX_PKG_DEPENDS="libandroid-support, libcap, ncurses, pcre2"\n'
            )

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            self.assertEqual(
                (zsh / "build.sh").read_text(),
                'TERMUX_PKG_DEPENDS="libandroid-support, libcap, ncurses, pcre2"\n',
            )

    def test_git_subpackages_excluded_and_tcltk_disabled(self) -> None:
        """gitk/git-gui (tcl/tk/X11) and git-svn (subversion-perl) are
        excluded for CodeC arches; git builds without tcl/tk support."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)
            git_dir = tree / "packages" / "git"
            git_dir.mkdir(parents=True)
            (git_dir / "build.sh").write_text(
                'TERMUX_PKG_EXTRA_CONFIGURE_ARGS="\n'
                "ac_cv_fread_reads_directories=yes\n"
                "--with-curl\n"
                "--with-expat\n"
                "--with-shell=$TERMUX_PREFIX/bin/sh\n"
                "--with-tcltk=$TERMUX_PREFIX/bin/wish\n"
                '"\n'
            )
            (git_dir / "git-gitk.subpackage.sh").write_text(
                'TERMUX_SUBPKG_DESCRIPTION="Git repository browser"\n'
                'TERMUX_SUBPKG_DEPENDS="tk"\n'
            )
            (git_dir / "git-gui.subpackage.sh").write_text(
                'TERMUX_SUBPKG_DESCRIPTION="A graphical interface to Git"\n'
                'TERMUX_SUBPKG_DEPENDS="tk"\n'
            )
            (git_dir / "git-svn.subpackage.sh").write_text(
                'TERMUX_SUBPKG_DESCRIPTION="Convert between Git and Subversion repositories"\n'
                'TERMUX_SUBPKG_DEPENDS="subversion-perl"\n'
            )

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            build_text = (git_dir / "build.sh").read_text()
            self.assertIn("--with-tcltk=no", build_text)
            self.assertNotIn("--with-tcltk=$TERMUX_PREFIX/bin/wish", build_text)
            for sub in ("git-gitk", "git-gui", "git-svn"):
                lines = (git_dir / f"{sub}.subpackage.sh").read_text().splitlines()
                self.assertEqual(
                    lines[0],
                    'TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64" '
                    "# CodeC: no tcl/tk/X11 or subversion in the userland",
                )

    def test_git_override_fails_loud_on_pinned_revision_drift(self) -> None:
        """A missing git subpackage file means the pinned recipe changed;
        the build must abort instead of silently skipping the review."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)
            git_dir = tree / "packages" / "git"
            git_dir.mkdir(parents=True)
            (git_dir / "build.sh").write_text("--with-tcltk=$TERMUX_PREFIX/bin/wish\n")
            (git_dir / "git-gitk.subpackage.sh").write_text('TERMUX_SUBPKG_DEPENDS="tk"\n')
            (git_dir / "git-gui.subpackage.sh").write_text('TERMUX_SUBPKG_DEPENDS="tk"\n')

            result = subprocess.run(
                [str(OVERRIDES), str(tree)], text=True, capture_output=True
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("pinned-revision drift", result.stderr)
            self.assertIn("git-svn", result.stderr)

    def test_symlink_override_patches_termux_step_massage(self) -> None:
        """termux_step_massage.sh and libbz2/build.sh must be patched to convert
        absolute symlinks in $TERMUX_PREFIX into relative symlinks."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)
            
            libbz2_dir = tree / "packages" / "libbz2"
            libbz2_dir.mkdir(parents=True)
            libbz2_build = libbz2_dir / "build.sh"
            libbz2_build.write_text("termux_step_make_install() {\n\tmake install\n}\n")

            scripts_build = tree / "scripts" / "build"
            scripts_build.mkdir(parents=True)
            massage = scripts_build / "termux_step_massage.sh"
            massage.write_text(
                "termux_step_massage() {\n"
                "\techo 'hello'\n"
                '\tif [ "$TERMUX_PACKAGE_FORMAT" = "debian" ]; then\n'
                "\t\ttermux_create_debian_subpackages\n"
                "\tfi\n"
                "}\n"
            )

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            text = massage.read_text()
            self.assertIn("CodeC override: convert absolute symlinks", text)
            self.assertIn("realpath -m --relative-to", text)
            symlink_idx = text.find("CodeC override: convert absolute symlinks")
            subpkg_idx = text.find("termux_create_debian_subpackages")
            self.assertLess(symlink_idx, subpkg_idx)
            # Regression (post-4.5/4.6 review): the massage layer must NOT try
            # to purge maintainer scripts — DEBIAN/ does not exist during
            # massage, and the previous attempt used variable names that do
            # not exist at the pinned revision (TERMUX_PKG_MASSAGEDDIR /
            # SUBPKG_MASSAGEDDIR), making it unreachable dead code.
            self.assertNotIn("TERMUX_PKG_MASSAGEDDIR", text)
            self.assertNotIn("SUBPKG_MASSAGEDDIR", text)
            self.assertNotIn("rm -f DEBIAN/postinst", text)

            libbz2_text = libbz2_build.read_text()
            self.assertIn("CodeC: fix absolute symlinks in libbz2", libbz2_text)
            self.assertIn("realpath -m --relative-to", libbz2_text)

    def _assert_stub_wins_at_source_time(self, script: Path, func: str, helper: str | None) -> None:
        """Source the patched step file the way build-package.sh does — at top
        level, under set -u, with TERMUX_PKG_NAME still unset (step files are
        sourced before any recipe is parsed) — and assert that sourcing
        succeeds and that the effective definition of `func` is the no-op
        stub, while sibling helpers remain defined. This is the runtime check
        the original text-only assertions lacked: a source-time
        `case "${TERMUX_PKG_NAME:-}"` guard always falls into its `*)` branch,
        which is why it was replaced by an unconditional end-of-file stub."""
        probe = subprocess.run(
            [
                "bash", "-c",
                "set -euo pipefail; "
                "unset TERMUX_PKG_NAME; "
                f"source '{script}'; "
                f"declare -f {func}; "
                + (f"declare -f {helper}; " if helper else "")
                + f"{func}; echo FUNC_RAN_OK",
            ],
            text=True, capture_output=True,
        )
        self.assertEqual(probe.returncode, 0, probe.stderr)
        self.assertIn("FUNC_RAN_OK", probe.stdout)
        body = probe.stdout.split("FUNC_RAN_OK")[0]
        # The effective body is exactly the stub: no real implementation leaked.
        self.assertNotIn("creating debscripts", body)
        self.assertNotIn("creating python debscripts", body)
        self.assertRegex(body, r"\{\s*:;?\s*\}")
        if helper:
            self.assertIn(f"{helper} ()", body)

    def test_debscripts_override_patches_termux_step_create_debscripts(self) -> None:
        """Maintainer-script generation is stubbed unconditionally: the stub is
        appended last (so it wins by bash's last-definition rule), the rest of
        the file stays sourced, and nothing is evaluated at source time."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)

            scripts_build = tree / "scripts" / "build"
            scripts_build.mkdir(parents=True)
            debscripts = scripts_build / "termux_step_create_debscripts.sh"
            debscripts.write_text(
                "termux_step_create_debscripts() {\n"
                "\techo 'creating debscripts'\n"
                "}\n"
                "termux_step_create_debscripts__copy_from_dir() {\n"
                "\techo 'helper'\n"
                "}\n"
            )
            py_debscripts = scripts_build / "termux_step_create_python_debscripts.sh"
            py_debscripts.write_text(
                "termux_step_create_python_debscripts() {\n"
                "\techo 'creating python debscripts'\n"
                "}\n"
            )

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            text = debscripts.read_text()
            self.assertNotIn('case "${TERMUX_PKG_NAME', text)
            self.assertIn("CodeC: maintainer scripts forbidden for every package", text)
            self.assertTrue(text.rstrip().endswith("termux_step_create_debscripts() { :; }"))

            py_text = py_debscripts.read_text()
            self.assertNotIn('case "${TERMUX_PKG_NAME', py_text)
            self.assertIn("CodeC: no Python interpreter in the userland", py_text)
            self.assertTrue(py_text.rstrip().endswith("termux_step_create_python_debscripts() { :; }"))

            self._assert_stub_wins_at_source_time(
                debscripts,
                "termux_step_create_debscripts",
                "termux_step_create_debscripts__copy_from_dir",
            )
            self._assert_stub_wins_at_source_time(
                py_debscripts,
                "termux_step_create_python_debscripts",
                None,
            )

    def test_debscripts_stub_fails_loud_on_pinned_revision_drift(self) -> None:
        """If upstream restructures the step files so the expected function
        definition disappears, the override must refuse to proceed."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)

            scripts_build = tree / "scripts" / "build"
            scripts_build.mkdir(parents=True)
            (scripts_build / "termux_step_create_debscripts.sh").write_text(
                "# restructured upstream: no function definitions at all\n"
            )
            (scripts_build / "termux_step_create_python_debscripts.sh").write_text(
                "# restructured upstream: no function definitions at all\n"
            )

            result = subprocess.run(
                [str(OVERRIDES), str(tree)], text=True, capture_output=True
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("pinned-revision drift", result.stderr)

    def test_xcb_proto_python_subpackages_excluded(self) -> None:
        """python-xcbgen subpackage in xcb-proto must be excluded for the CodeC
        arches. The unapproved xcb-proto postinst scripts observed during
        Part 4.5 came from termux_step_create_python_debscripts, which the
        global stubs above disable; appending a per-recipe
        termux_step_create_debscripts stub was dead code (the pinned upstream
        function is already a no-op) and must not come back."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture(tree)

            xcb_proto_dir = tree / "packages" / "xcb-proto"
            xcb_proto_dir.mkdir(parents=True)
            build_sh = xcb_proto_dir / "build.sh"
            build_sh.write_text('TERMUX_PKG_HOMEPAGE=https://xorg.freedesktop.org\n')
            subpkg = xcb_proto_dir / "python-xcbgen.subpackage.sh"
            subpkg.write_text('TERMUX_SUBPKG_DESCRIPTION="Python bindings for xcb-proto"\n')

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            lines = subpkg.read_text().splitlines()
            self.assertEqual(
                lines[0],
                'TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64" '
                "# CodeC: no python/X11 bindings in userland",
            )
            build_text = build_sh.read_text()
            self.assertNotIn("termux_step_create_debscripts", build_text)


    # ------------------------------------------------------------------
    # Phase 12 (round 3): the python recipe — tk / python-tkinter.
    #
    # The python recipe is optional for the earlier blocks (the apt fixture
    # is still mandatory), so it is asserted in its own focused tests.
    # ------------------------------------------------------------------

    def _write_apt_fixture_only(self, tree: Path) -> Path:
        """Minimal apt fixture for the python tests (the script exits 1 when
        the apt recipe is absent before reaching the python block)."""
        return self._write_apt_fixture(tree)

    def test_python_tkinter_excluded_and_tk_build_dep_removed(self) -> None:
        """python-tkinter (tcl/tk/X11) is excluded for CodeC arches, tk
        is removed from python's build-dependencies, the recipe's
        _tkinter post-massage verification is overridden (it can never
        pass without tk), and the recipe's own termux_step_create_debscripts
        (postinst) is neutralized — keeping the Phase 12 build out of the
        X11 closure and free of maintainer scripts."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture_only(tree)
            py_dir = tree / "packages" / "python"
            py_dir.mkdir(parents=True)
            (py_dir / "build.sh").write_text(
                'TERMUX_PKG_VERSION="3.14.6"\n'
                'TERMUX_PKG_DEPENDS="gdbm, openssl, readline, zlib"\n'
                'TERMUX_PKG_BUILD_DEPENDS="tk"\n'
                "\n"
                "termux_step_post_massage() {\n"
                "\t# Verify that desired modules have been included:\n"
                "\tfor module in _bz2 _curses _lzma _multiprocessing "
                "_sqlite3 _ssl _tkinter zlib _zstd; do\n"
                '\t\tif [ ! -f "${TERMUX_PREFIX}/lib/python${_MAJOR_VERSION}/'
                'lib-dynload/${module}".*.so ]; then\n'
                '\t\t\ttermux_error_exit "Python module library $module not built"\n'
                "\t\tfi\n"
                "\tdone\n"
                "}\n"
                "\n"
                "termux_step_create_debscripts() {\n"
                "\tcat <<- POSTINST_EOF > ./postinst\n"
                "\t#!$TERMUX_PREFIX/bin/bash\n"
                "\t# pip-separation notice\n"
                "\texit 0\n"
                "\tPOSTINST_EOF\n"
                "\tchmod 0755 postinst\n"
                "}\n"
            )
            tkinter = py_dir / "python-tkinter.subpackage.sh"
            tkinter.write_text(
                'TERMUX_SUBPKG_DESCRIPTION="Tkinter support for Python 3"\n'
                'TERMUX_SUBPKG_DEPENDS="tcl, tk"\n'
            )

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            build_text = (py_dir / "build.sh").read_text()
            self.assertNotIn("TERMUX_PKG_BUILD_DEPENDS", build_text)
            self.assertIn("TERMUX_PKG_DEPENDS=", build_text)
            # The upstream _tkinter verification is overridden by a
            # last-defined termux_step_post_massage without _tkinter.
            self.assertIn("CodeC: python builds without tk", build_text)
            self.assertIn(
                "for module in _bz2 _curses _lzma _multiprocessing "
                "_sqlite3 _ssl zlib _zstd; do",
                build_text,
            )
            # The recipe's own debscripts (postinst) are neutralized by a
            # last-defined no-op.
            self.assertIn("CodeC: no maintainer scripts for python", build_text)
            self.assertTrue(
                build_text.rstrip().endswith(
                    "termux_step_create_debscripts() { :; }"
                )
            )
            lines = tkinter.read_text().splitlines()
            self.assertEqual(
                lines[0],
                'TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64" '
                "# CodeC: no tcl/tk/X11 in the userland",
            )

    def test_python_pip_debscripts_neutralized(self) -> None:
        """python-pip defines its own termux_step_create_debscripts
        (postinst + prerm); the override must append a last-defined no-op
        so the published deb has no maintainer scripts (CI repo-build
        33308884424 aborted on python-pip_26.2.1_all.deb otherwise)."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture_only(tree)
            pip_dir = tree / "packages" / "python-pip"
            pip_dir.mkdir(parents=True)
            (pip_dir / "build.sh").write_text(
                'TERMUX_PKG_VERSION="26.2.1"\n'
                'TERMUX_PKG_DEPENDS="python (>= 3.11.1-1)"\n'
                "\n"
                "termux_step_create_debscripts() {\n"
                "\tcat <<- POSTINST_EOF > ./postinst\n"
                "\t#!$TERMUX_PREFIX/bin/bash\n"
                "\techo \"pip setup...\"\n"
                "\texit 0\n"
                "\tPOSTINST_EOF\n"
                "\tcat <<- PRERM_EOF > ./prerm\n"
                "\t#!$TERMUX_PREFIX/bin/bash\n"
                "\texit 0\n"
                "\tPRERM_EOF\n"
                "\tchmod 0755 postinst prerm\n"
                "}\n"
            )

            subprocess.run([str(OVERRIDES), str(tree)], check=True, text=True)

            build_text = (pip_dir / "build.sh").read_text()
            self.assertIn("CodeC: no maintainer scripts for python-pip", build_text)
            self.assertTrue(
                build_text.rstrip().endswith(
                    "termux_step_create_debscripts() { :; }"
                )
            )

    def test_python_override_fails_loud_on_pinned_revision_drift(self) -> None:
        """A python recipe whose build-depends line changed shape (or a
        missing tkinter subpackage file) must abort instead of silently
        skipping the X11-closure review."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture_only(tree)
            py_dir = tree / "packages" / "python"
            py_dir.mkdir(parents=True)
            (py_dir / "build.sh").write_text(
                'TERMUX_PKG_BUILD_DEPENDS="tk, tcl"\n'
            )
            (py_dir / "python-tkinter.subpackage.sh").write_text(
                'TERMUX_SUBPKG_DEPENDS="tcl, tk"\n'
            )

            result = subprocess.run(
                [str(OVERRIDES), str(tree)], text=True, capture_output=True
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("pinned-revision drift", result.stderr)

        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture_only(tree)
            py_dir = tree / "packages" / "python"
            py_dir.mkdir(parents=True)
            (py_dir / "build.sh").write_text('TERMUX_PKG_BUILD_DEPENDS="tk"\n')

            result = subprocess.run(
                [str(OVERRIDES), str(tree)], text=True, capture_output=True
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("pinned-revision drift", result.stderr)
            self.assertIn("python-tkinter", result.stderr)

        # A python recipe whose termux_step_post_massage no longer verifies
        # _tkinter (or is missing entirely) must also fail loudly: the
        # tk-free build then silently drops the module the upstream check
        # was guarding, so a shape change is worth a re-review.
        for post_massage in ("", "termux_step_post_massage() { :; }\n"):
            with tempfile.TemporaryDirectory() as tmp:
                tree = Path(tmp)
                self._write_apt_fixture_only(tree)
                py_dir = tree / "packages" / "python"
                py_dir.mkdir(parents=True)
                (py_dir / "build.sh").write_text(
                    'TERMUX_PKG_BUILD_DEPENDS="tk"\n' + post_massage
                )
                (py_dir / "python-tkinter.subpackage.sh").write_text(
                    'TERMUX_SUBPKG_DEPENDS="tcl, tk"\n'
                )

                result = subprocess.run(
                    [str(OVERRIDES), str(tree)], text=True, capture_output=True
                )
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("post_massage", result.stderr)

        # A python or python-pip recipe that no longer defines its own
        # termux_step_create_debscripts must fail loudly: a shape change
        # means the neutralization was written against a different recipe,
        # so it needs a re-review rather than a silent pass.
        for name in ("python", "python-pip"):
            with tempfile.TemporaryDirectory() as tmp:
                tree = Path(tmp)
                self._write_apt_fixture_only(tree)
                pkg_dir = tree / "packages" / name
                pkg_dir.mkdir(parents=True)
                # The python fixture must still pass the earlier tk and
                # post_massage overrides so the debscripts check is reached.
                post_massage = (
                    "termux_step_post_massage() {\n"
                    "\tfor module in _bz2 _curses _lzma _multiprocessing "
                    "_sqlite3 _ssl _tkinter zlib _zstd; do\n"
                    '\t\tif [ ! -f "${TERMUX_PREFIX}/lib/python${_MAJOR_VERSION}/'
                    'lib-dynload/${module}".*.so ]; then\n'
                    '\t\t\ttermux_error_exit "Python module library $module not built"\n'
                    "\t\tfi\n"
                    "\tdone\n"
                    "}\n"
                ) if name == "python" else ""
                (pkg_dir / "build.sh").write_text(
                    'TERMUX_PKG_BUILD_DEPENDS="tk"\n'
                    + post_massage
                )
                if name == "python":
                    (pkg_dir / "python-tkinter.subpackage.sh").write_text(
                        'TERMUX_SUBPKG_DEPENDS="tcl, tk"\n'
                    )

                result = subprocess.run(
                    [str(OVERRIDES), str(tree)], text=True, capture_output=True
                )
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("termux_step_create_debscripts", result.stderr)

    # ---------------------------- Phase 20.1 ----------------------------

    def _write_libllvm_clang_fixture(self, tree: Path) -> Path:
        """clang subpackage shaping exactly like the pinned revision: the
        include list carries the driver-compat symlinks bin/cc, bin/gcc,
        bin/g++, bin/c++, bin/cpp next to the real clang binaries. With the
        round-4 device-verified cc-loop fix the overrides also edit
        libllvm/build.sh AND (D10) the lldb/mlir/libpolly subpackage files,
        so the pinned tree is incomplete without them — delegate to the
        full fixture and return the clang subpackage path."""
        lib_dir = self._write_libllvm_full_fixture(tree)
        return lib_dir / "clang.subpackage.sh"

    def _write_libllvm_full_fixture(self, tree: Path) -> Path:
        """libllvm fixture carrying every line the overrides target, all
        byte-exact from the pinned revision
        (termux-packages @ 1bbe66903526df2e8af51e704316bc68ede72603):
        all-targets + experimental backends, the full project set, the host
        ninja tool list (TWO continued lines — a single-line fixture hid
        this layout and dispatch 33544558167 found out at ~3.5 min), the
        post_make_install symlink loop (cc invariant — round-4 device
        verification), the target-coupled subpackage include lines, and the
        libcompiler-rt subpkg debscripts hook (run 33585242675)."""
        lib_dir = tree / "packages" / "libllvm"
        lib_dir.mkdir(parents=True, exist_ok=True)
        (lib_dir / "build.sh").write_text(
            'TERMUX_PKG_VERSION="21.1.8"\n'
            'TERMUX_PKG_DESCRIPTION="Modular compiler and toolchain technologies library"\n'
            "TERMUX_PKG_EXTRA_CONFIGURE_ARGS=\"\n"
            "-DLLVM_ENABLE_PIC=ON\n"
            "-DLLVM_TARGETS_TO_BUILD=all\n"
            "-DLLVM_EXPERIMENTAL_TARGETS_TO_BUILD=ARC;CSKY;M68k;VE\n"
            "\"\n"
            "\n"
            "termux_step_post_make_install() {\n"
            "\tcd \"$TERMUX_PREFIX/bin\" || termux_error_exit\n"
            "\tfor tool in clang clang++ cc c++ cpp gcc g++; do\n"
            '\t\tln -f -s "clang-${TERMUX_PKG_VERSION%%.*}" "$tool"\n'
            "\tdone\n"
            "}\n"
            "\n"
            "termux_step_host_build() {\n"
            "\tcmake -G Ninja -DCMAKE_BUILD_TYPE=Release \\\n"
            "\t\t-DLLVM_ENABLE_PROJECTS='clang;clang-tools-extra;lldb;mlir' \"$TERMUX_PKG_SRCDIR/llvm\"\n"
            "\tninja -j \"$TERMUX_PKG_MAKE_PROCESSES\" clang-tblgen clang-tidy-confusable-chars-gen \\\n"
            "\t\tlldb-tblgen llvm-tblgen mlir-tblgen mlir-linalg-ods-yaml-gen\n"
            "}\n"
            "\n"
            "termux_step_pre_configure() {\n"
            "\tlocal llvm_projects=\"clang;clang-tools-extra;compiler-rt;lld;lldb;mlir;openmp;polly\"\n"
            "\tTERMUX_PKG_EXTRA_CONFIGURE_ARGS+=\" -DLLVM_ENABLE_PROJECTS=$llvm_projects\"\n"
            "}\n"
        )
        (lib_dir / "clang.subpackage.sh").write_text(
            "TERMUX_SUBPKG_INCLUDE=\"\n"
            "bin/c++\n"
            "bin/cc\n"
            "bin/clang*\n"
            "bin/amdgpu-arch\n"
            "bin/nvptx-arch\n"
            "bin/offload-arch\n"
            "bin/cpp\n"
            "bin/g++\n"
            "bin/gcc\n"
            "include/clang*\n"
            "\"\n"
            'TERMUX_SUBPKG_DESCRIPTION="C language frontend for LLVM"\n'
            'TERMUX_SUBPKG_DEPENDS="libcompiler-rt, lld, llvm, ndk-sysroot"\n'
        )
        (lib_dir / "lld.subpackage.sh").write_text(
            "TERMUX_SUBPKG_INCLUDE=\"\nbin/lld\nbin/wasm-ld\n\"\n"
        )
        # Exact upstream bytes for libcompiler-rt.subpackage.sh — the only
        # libllvm subpackage that defines its own
        # termux_step_create_subpkg_debscripts(); the generated
        # postinst/prerm are pure ndk-multilib interop, rejected by the
        # repository validator (run 33585242675 llvm legs).
        (lib_dir / "libcompiler-rt.subpackage.sh").write_text(
            'TERMUX_SUBPKG_DESCRIPTION="Compiler runtime libraries for clang"\n'
            'TERMUX_SUBPKG_INCLUDE="\n'
            "include/fuzzer/FuzzedDataProvider.h\n"
            "include/orc/\n"
            "include/profile/\n"
            "include/sanitizer/\n"
            "include/xray/\n"
            "lib/clang/*/bin/asan_device_setup\n"
            "lib/clang/*/lib/linux/\n"
            "share/libalpm/hooks/update-libcompiler-rt.hook\n"
            "share/libalpm/scripts/update-libcompiler-rt\n"
            '"\n'
            "TERMUX_SUBPKG_DEPEND_ON_PARENT=false\n"
            "TERMUX_SUBPKG_DEPENDS=libc++\n"
            "\n"
            "termux_step_create_subpkg_debscripts() {\n"
            '\tlocal RT_OPT_DIR="$TERMUX_PREFIX/opt/ndk-multilib/cross-compiler-rt"\n'
            '\tlocal RT_PATH="$TERMUX_PREFIX/lib/clang/${TERMUX_PKG_VERSION%%.*}/lib/linux"\n'
            "\n"
            "\tcat <<- EOF > ./triggers\n"
            "\tinterest-noawait $RT_OPT_DIR\n"
            "\tEOF\n"
            "\n"
            "\tcat <<- EOF > ./postinst\n"
            '\t#!$TERMUX_PREFIX/bin/bash\n'
            '\tif [[ -e "$RT_OPT_DIR" ]]; then\n'
            '\t    find $RT_OPT_DIR -type f ! -name "lib*-$TERMUX_ARCH-*" -exec ln -sf "{}" $RT_PATH \\;\n'
            "\tfi\n"
            "\texit 0\n"
            "\tEOF\n"
            "\n"
            "\tcat <<- EOF > ./prerm\n"
            '\t#!$TERMUX_PREFIX/bin/sh\n'
            '\tfind $RT_PATH -type l ! -name "lib*-$TERMUX_ARCH-*" -exec rm -rf "{}" \\;\n'
            "\texit 0\n"
            "\tEOF\n"
            "}\n"
        )
        for sub in ("lldb", "mlir", "libpolly"):
            (lib_dir / f"{sub}.subpackage.sh").write_text(
                f'TERMUX_SUBPKG_DESCRIPTION="{sub}"\n'
            )
        return lib_dir

    def test_libllvm_trim_applied_by_default(self) -> None:
        """After the round-4 build hit the 360-minute job ceiling (run
        33506104710, killed at 6h01m), the libllvm recipe is ALWAYS trimmed
        for CodeC: two device backends only, no experimental targets,
        lldb/mlir/polly out of the project set and excluded as subpackages,
        and the target-coupled include lines removed so subpackage creation
        cannot fail on files that only exist with the dropped backends."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture_only(tree)
            lib_dir = self._write_libllvm_full_fixture(tree)

            subprocess.run(
                [str(OVERRIDES), str(tree)], check=True, text=True,
                capture_output=True,
            )

            build_text = (lib_dir / "build.sh").read_text()
            self.assertIn("-DLLVM_TARGETS_TO_BUILD=AArch64;X86", build_text)
            self.assertNotIn("-DLLVM_TARGETS_TO_BUILD=all", build_text)
            self.assertNotIn("LLVM_EXPERIMENTAL_TARGETS_TO_BUILD", build_text)
            self.assertIn(
                '"clang;clang-tools-extra;compiler-rt;lld;openmp"', build_text
            )
            self.assertNotIn("lldb;mlir", build_text)
            self.assertIn(
                "ninja -j \"$TERMUX_PKG_MAKE_PROCESSES\" "
                "clang-tblgen clang-tidy-confusable-chars-gen llvm-tblgen",
                build_text,
            )
            self.assertNotIn("mlir-linalg-ods-yaml-gen", build_text)
            build_text_now = (lib_dir / "build.sh").read_text()
            self.assertIn(
                "for tool in clang clang++ c++ cpp gcc g++; do", build_text_now,
                "the symlink loop must no longer create bin/cc",
            )
            clang_lines = (lib_dir / "clang.subpackage.sh").read_text().splitlines()
            for gone in ("bin/amdgpu-arch", "bin/nvptx-arch", "bin/offload-arch"):
                self.assertNotIn(gone, clang_lines)
            self.assertIn("bin/gcc", clang_lines)
            self.assertNotIn("bin/cc", clang_lines)
            self.assertNotIn(
                "bin/wasm-ld",
                (lib_dir / "lld.subpackage.sh").read_text().splitlines(),
            )
            for sub in ("lldb", "mlir", "libpolly"):
                first = (lib_dir / f"{sub}.subpackage.sh").read_text().splitlines()[0]
                self.assertTrue(
                    first.startswith('TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64"'),
                    f"{sub} must be excluded for CodeC arches when trimmed",
                )

    def test_libcompiler_rt_debscripts_neutralized(self) -> None:
        """libcompiler-rt is the one libllvm subpackage that ships
        postinst/prerm/triggers — pure ndk-multilib interop CodeC never
        carries. The override appends a last-definition-wins no-op to the
        subpackage file so the validator accepts the deb (run 33585242675
        failed on exactly this)."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture_only(tree)
            lib_dir = self._write_libllvm_full_fixture(tree)

            subprocess.run(
                [str(OVERRIDES), str(tree)], check=True, text=True,
                capture_output=True,
            )

            crt = (lib_dir / "libcompiler-rt.subpackage.sh").read_text()
            self.assertIn("CodeC: no maintainer scripts for libcompiler-rt", crt)
            # The upstream definition stays (harmless: shadowed), the no-op
            # is the LAST definition in the file so it wins.
            self.assertIn("termux_step_create_subpkg_debscripts() {", crt)
            stripped = crt.rstrip()
            self.assertTrue(
                stripped.endswith(
                    "termux_step_create_subpkg_debscripts() { :; }"
                )
            )

    def test_libcompiler_rt_neutralization_fails_loud_on_drift(self) -> None:
        """If upstream drops its termux_step_create_subpkg_debscripts from
        libcompiler-rt, the build aborts for re-review rather than silently
        trusting the shared stub (same convention as python/python-pip)."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture_only(tree)
            self._write_libllvm_full_fixture(tree)
            lib_dir = tree / "packages" / "libllvm"
            (lib_dir / "libcompiler-rt.subpackage.sh").write_text(
                'TERMUX_SUBPKG_DESCRIPTION="recipe shape changed upstream"\n'
            )

            result = subprocess.run(
                [str(OVERRIDES), str(tree)], text=True, capture_output=True
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("re-review", result.stderr)

    def test_libllvm_trim_fails_loud_on_drift(self) -> None:
        """If the pinned libllvm recipe changed shape (no all-targets line),
        the build aborts for re-review — never silently build untrimmed."""
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            self._write_apt_fixture_only(tree)
            lib_dir = tree / "packages" / "libllvm"
            lib_dir.mkdir(parents=True)
            self._write_libllvm_clang_fixture(tree)
            (lib_dir / "build.sh").write_text(
                'TERMUX_PKG_DESCRIPTION="recipe shape changed upstream"\n'
                "termux_step_post_make_install() {\n"
                "\tfor tool in clang clang++ cc c++ cpp gcc g++; do\n"
                "\t\tln -f -s clang-21 cc\n"
                "\tdone\n"
                "}\n"
            )

            result = subprocess.run(
                [str(OVERRIDES), str(tree)], text=True, capture_output=True
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("re-review the trim", result.stderr)


class K14MirrorTest(unittest.TestCase):
    """The two ends of k14 both stopped on a download, not on a recipe.

    ffmpeg is the chunk's first root and libwebp its last, and each stopped in a
    different run on a different host (53106266542, 53130586338, 53155358148).
    Neither URL is wrong, so neither version nor hash moves: each recipe gains a
    second endpoint that serves the same bytes, mirror mode picks whichever
    verifies, and the pinned SHA-256 stays the single arbiter.
    """

    SCRIPT = Path(__file__).resolve().parent.parent / "scripts" / "apply-recipe-overrides.sh"
    HF = "93a852c2b3efafee3723efd4636de855b46f9fe1efddd607e1f42f60fc8f2136"
    FF = "464beb5e7bf0c311e68b45ae2f04e9cc2af88851abb4082231742a74d97b524c"

    def test_libwebp_asks_codeload_directly(self) -> None:
        text = self.SCRIPT.read_text()
        self.assertIn("https://codeload.github.com/webmproject/libwebp/tar.gz/refs/tags/v${TERMUX_PKG_VERSION}", text)
        self.assertIn("webmproject/libwebp/archive/refs/tags/v${TERMUX_PKG_VERSION}", text)
        block = text.split("<<'LIBWEBP_MIRRORS'", 1)[1].split("LIBWEBP_MIRRORS", 1)[0]
        self.assertEqual(block.count(self.HF), 2, "both endpoints carry the pinned hash")
        self.assertIn("libwebp already carries its mirrors", text)

    def test_ffmpeg_lists_three_hosts_behind_one_hash(self) -> None:
        text = self.SCRIPT.read_text()
        for url in (
            "https://www.ffmpeg.org/releases/ffmpeg-${TERMUX_PKG_VERSION}.tar.xz",
            "https://ffmpeg.org/releases/ffmpeg-${TERMUX_PKG_VERSION}.tar.xz",
            "https://fossies.org/linux/misc/ffmpeg-${TERMUX_PKG_VERSION}.tar.xz",
        ):
            self.assertIn(url, text)
        block = text.split("<<'FFMPEG_MIRRORS'", 1)[1].split("FFMPEG_MIRRORS", 1)[0]
        self.assertEqual(block.count(self.FF), 3, "every endpoint carries the pinned hash")
        self.assertIn("ffmpeg already carries its mirrors", text)


if __name__ == "__main__":
    unittest.main()

class RecipeDebscriptsStubTest(unittest.TestCase):
    """A recipe's own debscripts function must be neutralized, per recipe.

    The shared stub loses to a recipe that defines the function (the recipe is
    sourced last), and the repository gate allows maintainer scripts only for the
    five reviewed update-alternatives packages. K12 died on gh's postinst after
    every root had built (run 52853390474), so the list is explicit and each
    entry carries its consequence.
    """

    SCRIPT = Path(__file__).resolve().parent.parent / "scripts" / "apply-recipe-overrides.sh"

    def test_every_recipe_that_creates_scripts_is_listed(self) -> None:
        text = self.SCRIPT.read_text()
        self.assertIn("stub_recipe_debscripts()", text)
        for package in ("gh", "pandoc", "ffmpeg", "openjdk-17", "openjdk-21", "openssh", "glib"):
            self.assertIn(package, text.split("for codec_stub_recipe in", 1)[1].split("; do", 1)[0])
            self.assertIn(f"$TREE/packages/$codec_stub_recipe/build.sh", text)

    def test_the_downloader_is_given_patience(self) -> None:
        """Small hosts time out on runners; the tarballs are fine.

        archive.hadrons.org answered nothing for six consecutive attempts while
        K3's and K4's aarch64 legs were building (runs 52880434874, 52896364312),
        and kerberos.org did the same. The transport is widened — retries, backoff
        and connect timeout — while every URL, version and hash stays as pinned.
        """
        text = self.SCRIPT.read_text()
        self.assertIn("scripts/build/termux_download.sh", text)
        for setting in ("--retry 8", "--retry-all-errors", "--retry-delay 20",
                        "--retry-max-time 600", "--connect-timeout 45",
                        "local retry=5", "local delay=180"):
            self.assertIn(setting, text, f"{setting} must be part of the patch")
        self.assertIn("no longer matches", text, "upstream drift must fail loudly")

    def test_libmd_has_mirrors_behind_one_hash(self) -> None:
        """A host that answers nothing needs a second transport, not more patience.

        archive.hadrons.org blocked three legs in a row (K3 aarch64, K4 both
        arches — runs 52880434874, 52896364312) with six curl (28) timeouts, and
        every one of them was building something else's closure through libbsd.

        The mirrors are only safe because the downloader learned the difference
        between "fetch every URL in the array" (upstream semantics for recipes
        that ship several archives) and "fetch until one verifies" (opted in with
        CODEC_SRCURL_MIRRORS). Three URLs, three copies of the pinned hash: a
        mirror serving a repacked tarball fails and the next one is tried.
        """
        text = self.SCRIPT.read_text()
        section = text.split("TERMUX_GET_SOURCE=", 1)[1].split("LIBMD_RECIPE=", 1)[0]
        self.assertIn("CODEC_SRCURL_MIRRORS", section)
        self.assertIn("no longer matches", section, "upstream drift must fail loudly")
        libmd = text.split("LIBMD_RECIPE=", 1)[1]
        self.assertIn("archive\\.hadrons\\.org/software/libmd/", libmd, "the guard names the pinned URL")
        self.assertIn("cdn.netbsd.org/pub/pkgsrc/distfiles/libmd-", libmd)
        self.assertIn("deb.debian.org/debian/pool/main/libm/libmd/libmd_", libmd)
        # Debian first: hadrons.org answered nothing on every attempt of a whole
        # night (runs 52880434874, 52896364312, 52916364532).
        self.assertLess(libmd.index("deb.debian.org"), libmd.index("cdn.netbsd.org"))
        self.assertLess(libmd.index("cdn.netbsd.org"), libmd.index("archive.hadrons.org"))
        self.assertEqual(libmd.count("1bd6aa42275313af3141c7cf2e5b964e8b1fd488025caf2f971f43b00776b332"), 3,
                         "every mirror carries the one pinned hash")
        self.assertIn("CODEC_SRCURL_MIRRORS=true", libmd)

    def test_a_mirror_winner_becomes_the_only_source_url(self) -> None:
        """Downloading one of three is not enough — extraction walks all three.

        termux_extract_src_archive loops over TERMUX_PKG_SRCURL and tars
        `$CACHEDIR/$(basename URL)` for every entry, with STRIP=0 from the second
        one on. A mirrors recipe that stopped after the first success therefore
        left two of its three cache files missing and died at

            tar: .../libmd/cache/libmd-1.1.0.tar.xz: Cannot open: No such file

        which is exactly what run 52934817365 did on x86_64/k4_editors: vim built,
        then the leg died inside a dependency's extract step. So the winning entry
        has to replace the recipe's array, and index 0 is what restores STRIP=1.
        """
        text = self.SCRIPT.read_text()
        def collapse_lines(block: str) -> list[str]:
            # The patch is a python string literal, so the quotes arrive escaped.
            return [line for line in block.splitlines()
                    if "TERMUX_PKG_SRCURL=(" in line and "PKG_SRCURL[$i]" in line]

        section = text.split("TERMUX_GET_SOURCE=", 1)[1].split("LIBMD_RECIPE=", 1)[0]
        self.assertEqual(len(collapse_lines(section)), 1)
        self.assertIn("TERMUX_PKG_SHA256=(", section)
        after_ok = section.split("no configured mirror served a verifiable source", 1)[1]
        self.assertEqual(len(collapse_lines(after_ok)), 1,
                         "the collapse must come after the last failure, not before it")

    def test_every_patch_survives_being_run_twice(self) -> None:
        """A retried leg re-runs this script against a tree it already patched.

        k15's x86_64 leg died at startup on 'download-patch: pinned dowloader no
        longer matches: --retry 5 ...' (run 52990869505) because its first attempt
        had already widened the downloader: the guard looked for the bytes the
        patch replaces and they were gone. Every patch here is therefore either
        keyed on its own output or refuses to re-apply silently.
        """
        text = self.SCRIPT.read_text()
        patience = text.split("TERMUX_DOWNLOAD=", 1)[1].split("\nPY_PATCH\n", 1)[0]
        self.assertIn("if all(new in text for _, new in subs):", patience,
                      "the patience patch must recognise its own output")
        self.assertIn("sys.exit(0)", patience)
        mirrors = text.split("TERMUX_GET_SOURCE=", 1)[1].split("\nPY_PATCH\n", 1)[0]
        self.assertIn('if "CodeC: mirrors mode" not in text', mirrors,
                      "the mirrors patch must not insert itself twice")

    def test_the_alternatives_sweep_leaves_the_lua_cases_alone(self) -> None:
        """lua51 and lua54 have dedicated patches, and both fail loudly if the file
        they remove is already gone.

        The sweep ran between them and deleted lua54.alternatives first, so the
        lua54 block — twenty screens later — refused to continue on a pristine
        tree. Caught by running the real override stage against the pinned tree
        locally: rc=1 on the first run, rc=0 once the sweep skipped those two.
        """
        text = self.SCRIPT.read_text()
        sweep = text.split('codec_reviewed_alternatives="', 1)[1].split("fi\n", 1)[0]
        self.assertIn('case " lua51 lua54 " in', sweep)
        self.assertIn("*\" $codec_alternatives_pkg \"*) continue ;;", sweep)

    def test_a_recipe_alternatives_file_generates_scripts_too(self) -> None:
        """The policy has to be enforced where the scripts actually come from.

        w3m's postinst/prerm are not in its recipe: termux_step_create_alternatives
        .sh generates them from `w3m.alternatives`, so the debscripts sweep cannot
        see them. Both K15 legs built all nine roots and the gate then refused the
        pool over w3m (run 52990869505, aarch64 4h16m). Any `.alternatives`
        declaration outside the five reviewed packages is removed, and named in the
        log — the binary keeps its own name, only the symlink goes.
        """
        text = self.SCRIPT.read_text()
        section = text.split("codec_reviewed_alternatives=", 1)[1].split("fi\n", 1)[0]
        self.assertIn("coreutils less nano bat util-linux", section)
        self.assertIn("x11-packages", section)
        self.assertIn('rm -f "$codec_alternatives"', section)
        self.assertIn("codec_alternatives_removed", section, "every removal must be named")

    def test_libpcap_comes_from_its_origin_not_the_expiring_mirror(self) -> None:
        """A 410 is not a timeout, so the retry loop never fires.

        The pinned fossies.org URL had its release deleted, and both k3 legs ended
        mid-closure on 'Problem (22) The requested URL returned error: 410' while
        whois was building (run 52943647472). tcpdump.org is the release's origin
        and fossies mirrors it byte for byte, so the pinned hash is unchanged and
        mirror mode tries the origin first.
        """
        text = self.SCRIPT.read_text()
        section = text.split("LIBPCAP_RECIPE=", 1)[1]
        self.assertIn("fossies\\.org/linux/misc/libpcap-", section, "the guard names the pinned host")
        self.assertIn("84fa89ac6d303028c1c5b754abff77224f45eca0a94eb1a34ff0aa9ceece3925", section)
        self.assertLess(section.index("www.tcpdump.org/release/libpcap-"),
                        section.index("fossies.org/linux/misc/libpcap-"))
        self.assertEqual(section.count("84fa89ac6d303028c1c5b754abff77224f45eca0a94eb1a34ff0aa9ceece3925"), 3,
                         "guard, plus both URLs carry the one hash")
        self.assertIn("CODEC_SRCURL_MIRRORS=true", section)

    def test_krb5_moves_to_the_canonical_mit_site(self) -> None:
        """kerberos.org is an alias; web.mit.edu is the tree behind it.

        K3's x86_64 leg died there on 2026-12-31: curl (28) twice, then "Failed
        to download ... krb5-1.22.2.tar.gz" (run 52890321976), and the leg retry
        did not help because the host stayed unreachable for the whole attempt.
        Same rule as Savannah and X.Org: the transport moves, the version, the
        path and the SHA-256 do not.
        """
        text = self.SCRIPT.read_text()
        section = text.split("# krb5 (openssh's dependency)", 1)[1].split("KRB5_RECIPE=", 1)[1]
        self.assertIn("kerberos\\.org/dist/krb5/", section, "the guard must name the pinned host")
        self.assertIn("https://web.mit.edu/kerberos/dist/", section)
        self.assertIn("failed to move krb5", section, "drift must fail loudly")

    def test_the_stub_is_appended_last_and_verified(self) -> None:
        text = self.SCRIPT.read_text()
        body = text.split("stub_recipe_debscripts() {", 1)[1].split("\n}", 1)[0]
        self.assertIn("pinned-revision drift", body, "drift must fail loudly, not guess")
        self.assertIn("termux_step_create_debscripts() { :; }", body)
        self.assertIn("did not land last", body)

    def test_lua51_alternatives_are_removed_not_stubbed(self) -> None:
        """lua51 gets scripts from its .alternatives file, not from the recipe.

        Stubbing the recipe function would not help: termux generates the
        postinst/prerm pair from the declaration, and the repository allows
        generated alternatives only for the five reviewed packages (run
        52878348720 refused lua51 after golang had already built).
        """
        text = self.SCRIPT.read_text()
        section = text.split("# lua51 needs no debscripts stub", 1)[1].split("stub_recipe_debscripts() {", 1)[0]
        self.assertIn("packages/lua51/lua51.alternatives", section)
        self.assertIn("rm -f", section)
        self.assertIn("lua5.1", section)

    def test_recipes_that_generate_maintainer_scripts_are_swept(self) -> None:
        """Policy is absolute, so the sweep is too.

        The repository forbids maintainer scripts outside the five reviewed
        alternatives packages. Finding the offending recipes one failed leg at a
        time is expensive: gh cost ten built roots (run 52853390474), glib cost a
        K5 leg, and gdk-pixbuf cost all nine K15 roots on aarch64 (run 52908251752,
        'maintainer scripts are not allowed: postinst, prerm' after the last root
        had built). The explicit stubs keep their individual consequences; the
        sweep names whatever else defines the function.
        """
        text = self.SCRIPT.read_text()
        sweep = text.split("codec_swept=()", 1)[1].split("codec_swept[*]", 1)[0]
        self.assertIn("termux_step_create_debscripts", sweep)
        self.assertIn("x11-packages", sweep, "a recipe outside packages/ can define it too")
        self.assertIn("termux_step_create_debscripts() { :; }", sweep)
        self.assertIn("codec_swept", text, "the sweep must say what it changed")
        self.assertIn("gdk-pixbuf", text.split("for codec_stub_recipe in", 1)[1].split("; do", 1)[0])

    def test_the_stub_does_not_hide_why(self) -> None:
        text = self.SCRIPT.read_text()
        section = text.split("# Every recipe that defines its OWN", 1)[1].split("stub_recipe_debscripts() {", 1)[0]
        for consequence in ("completions", "var/empty", "diagnostic", "alternatives"):
            self.assertIn(consequence, section)

