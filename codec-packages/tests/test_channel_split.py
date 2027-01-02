#!/usr/bin/env python3
"""The channel outgrew GitHub Pages; these tests protect the way it was split.

One 1 GB apt tree is what broke the website compose: at the K5 publish the pool
passed 950 MB, and at run 53155301182 the Pages artifact was 1,092,662,725 bytes
against a 1 GB limit. Termux answers the same problem with several small
repositories (termux-main, termux-x11, termux-root); this channel is split the same
way, and the rules below are what makes the split safe:

* every dispatch group names a family — an unmapped group would silently pour its
  roots into `core`;
* a deb that is not a root goes to `core`, so no family has to carry a dependency;
* no deb is published twice, so nothing is silently shadowed.
"""
from __future__ import annotations

import os
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

PACKAGES = Path(__file__).resolve().parents[1]
REPO_ROOT = PACKAGES.parent
SPLIT = PACKAGES / "scripts" / "split-channel.py"
FAMILIES = PACKAGES / "catalog" / "channel-families.txt"
PROPERTIES = PACKAGES / "properties.codec.sh"
COMPOSE = REPO_ROOT / "web_docs" / "deploy" / "compose_site.py"


def groups() -> dict[str, list[str]]:
    text = PROPERTIES.read_text()
    found = {}
    for match in re.finditer(r'^CODEC_REPOSITORY_GROUP_(\w+)="([\s\S]*?)"', text, re.M):
        found[match.group(1).lower()] = match.group(2).split()
    return found


def families() -> dict[str, str]:
    mapping = {}
    for raw in FAMILIES.read_text().splitlines():
        line = raw.split("#", 1)[0].strip()
        if line:
            group, family = line.split()
            mapping[group] = family
    return mapping


class FamilyMapTest(unittest.TestCase):
    def test_every_dispatch_group_names_a_family(self) -> None:
        """A group without a family would publish its roots into core.

        That is not a crash — it is a chunk that silently joins the repository
        every client carries, which is how a "split" channel quietly becomes one
        channel again.
        """
        chunk_groups = set(groups()) & set(families()) | {g for g in groups() if re.match(r"k\d+_", g)}
        unmapped = sorted(g for g in chunk_groups if g not in families())
        self.assertEqual([], unmapped, f"these groups have no family: {unmapped}")

    def test_every_family_is_one_of_the_known_ones(self) -> None:
        known = {"core", "tools", "net", "langs", "text", "gui", "media", "docs"}
        self.assertLessEqual(set(families().values()), known)

    def test_the_family_list_matches_the_publish_workflow(self) -> None:
        """The carry-forward loop and the upload loop name families literally.

        A family added to the map but not to the workflow is a repository that is
        uploaded once and never carried forward again — the next publish would
        drop every package in it.
        """
        workflow = (REPO_ROOT / ".github" / "workflows" / "package-repository.yml").read_text()
        listed = re.search(r"families=\"([^\"]+)\"", workflow)
        self.assertIsNotNone(listed, "the carry-forward step lists the families")
        # The map names a family once per group; the workflow lists each family once.
        self.assertEqual(sorted(set(families().values())), sorted(listed.group(1).split()))


class SplitChannelTest(unittest.TestCase):
    def _pool(self, root: Path, names: list[str]) -> Path:
        pool = root / "debs"
        pool.mkdir()
        for name in names:
            (pool / name).write_bytes(b"")
        return pool

    def test_dependencies_go_to_core_and_roots_to_their_family(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            pool = self._pool(root, [
                "openssh_10.2_aarch64.deb",     # root of k3_network_ssh -> net
                "libedit_1.0_aarch64.deb",      # dependency -> core
                "zsh_5.9_aarch64.deb",          # root of k1_shell_core -> core
            ])
            out = root / "channels"
            result = subprocess.run(
                [sys.executable, str(SPLIT), "--pool", str(pool), "--out", str(out),
                 "--families", str(FAMILIES), "--groups", "k3_network_ssh"],
                text=True, capture_output=True,
            )
            self.assertEqual(0, result.returncode, result.stderr)
            self.assertEqual(["openssh_10.2_aarch64.deb"],
                             sorted(p.name for p in (out / "net" / "debs").iterdir()))
            self.assertEqual(["libedit_1.0_aarch64.deb", "zsh_5.9_aarch64.deb"],
                             sorted(p.name for p in (out / "core" / "debs").iterdir()))
            self.assertIn("openssh", (out / "net" / "roots.txt").read_text())

    def test_no_deb_is_published_twice(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            pool = self._pool(root, ["openssh_10.2_aarch64.deb", "openssh_10.2_x86_64.deb"])
            out = root / "channels"
            subprocess.run(
                [sys.executable, str(SPLIT), "--pool", str(pool), "--out", str(out),
                 "--families", str(FAMILIES), "--groups", "k3_network_ssh"],
                check=True, capture_output=True,
            )
            seen = [p.name for p in out.rglob("*.deb")]
            self.assertEqual(sorted(seen), sorted(set(seen)))

    def test_an_unmapped_group_is_refused(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            pool = self._pool(root, ["openssh_10.2_aarch64.deb"])
            (root / "empty-families.txt").write_text("k3_network_ssh net\n")
            result = subprocess.run(
                [sys.executable, str(SPLIT), "--pool", str(pool), "--out", str(root / "o"),
                 "--families", str(root / "empty-families.txt"), "--groups", "k3_network_ssh,k1_shell_core"],
                text=True, capture_output=True,
            )
            self.assertNotEqual(0, result.returncode)
            self.assertIn("has no family for", result.stderr)


class WorkflowSwitchTest(unittest.TestCase):
    """One switch turns the split on, and every workflow must read it the same way."""

    WORKFLOWS = {
        "publish": REPO_ROOT / ".github" / "workflows" / "package-repository.yml",
        "website": REPO_ROOT / ".github" / "workflows" / "website-pages.yml",
    }

    def test_a_half_configured_store_does_not_split_the_channel(self) -> None:
        """Secrets without a public URL would split the tree and point nowhere.

        The carry-forward and the website both read the channel URL; a store
        that answers "yes" without one would publish family repositories that
        nothing can fetch, and the next run would find an empty pool.
        """
        publish = self.WORKFLOWS["publish"].read_text()
        store_step = publish.split("id: store")[1].split("- name:")[0]
        self.assertIn("CODEC_APT_PUBLIC_URL", store_step, "the switch must require the public URL, not just the secrets")
        self.assertIn('echo "channel=pages"', store_step, "a partial store must fall back to the Pages tree")
        self.assertIn('echo "channel=store"', store_step, "a complete store selects the pool tree")
        self.assertIn('echo "channel=releases"', store_step, "one GitHub release per family selects the flat tree")
        self.assertIn('echo "flat=true"', store_step, "a release asset has no subdirectories, so the tree is flat")

    def test_the_pages_artifact_never_gets_a_split_tree_back(self) -> None:
        """`--external` refuses dev/ and keys/, so the publish job must remove both."""
        publish = self.WORKFLOWS["publish"].read_text()
        upload = publish.split("Publish the apt tree to the object store")[1].split("- name:")[0]
        self.assertIn("rm -rf packages/apt packages/keys", upload)
        self.assertIn("--external", publish, "the website compose must run in external mode when split")

    def test_the_object_store_publish_only_runs_when_configured(self) -> None:
        """An unconfigured store must not upload anything — not even the single tree."""
        publish = self.WORKFLOWS["publish"].read_text()
        step = publish.split("- name: Publish the apt tree to the object store")[1].split("env:")[0]
        self.assertIn("if: steps.store.outputs.channel == 'store'", step,
                      "the upload step must be gated on the switch, not merely check the secrets again")
        self.assertIn("- name: Publish the family trees to GitHub Releases", publish,
                      "the card-free host is the one that runs today, so its step must exist")
        self.assertIn("if: steps.store.outputs.channel == 'releases'",
                      publish.split("- name: Publish the family trees to GitHub Releases")[1].split("env:")[0],
                      "the release publisher must not run on the Pages tree")
        self.assertIn("CODEC_APT_S3_PREFIX", publish, "each family is uploaded under its own prefix")
        self.assertIn('for family_dir in packages/apt/*/; do', publish, "one tree per family goes up")

    def test_the_keyring_travels_inside_every_family_tree(self) -> None:
        """On Pages the keyring was a sibling directory; an object store has none.

        `keys/` next to a tree is a Pages-shaped assumption. The client ships its
        own keyring, so nothing breaks — but a family a user downloads should
        still come with the key that verifies it.
        """
        publish = self.WORKFLOWS["publish"].read_text()
        merge = publish.split("One tree, or one per family")[1].split("- name:")[0]
        self.assertIn('"$family_dir/keys/${key}"', merge)
        for key in ("codec-archive-keyring-v1.gpg", "codec-archive-keyring-v1.asc",
                    "codec-archive-keyring-v1.fingerprints"):
            self.assertIn(key, merge)

    def test_the_website_job_agrees_with_the_publish_job(self) -> None:
        """Two different definitions of "external" is how Pages loses the tree."""
        website = self.WORKFLOWS["website"].read_text()
        host_step = website.split("id: host")[1].split("- name:")[0]
        for setting in ("CODEC_APT_PUBLIC_URL", "CODEC_APT_S3_ENDPOINT", "CODEC_APT_S3_BUCKET",
                        "CODEC_APT_S3_ACCESS_KEY", "CODEC_APT_S3_SECRET_KEY"):
            self.assertIn(setting, host_step, f"the website switch must check {setting} as well")


class ChannelUrlTest(unittest.TestCase):
    """One URL, in three places: the build, the client, and the plan."""

    PROPERTIES = PROPERTIES

    def url_for(self, env_extra: dict) -> str:
        env = {k: v for k, v in os.environ.items() if not k.startswith("CODEC_")}
        env.update(env_extra)
        result = subprocess.run(
            ["bash", "-c", f'. "{self.PROPERTIES}" && printf "%s" "$CODEC_PACKAGE_REPOSITORY_URL"'],
            text=True, capture_output=True, env=env,
        )
        self.assertEqual(0, result.returncode, result.stderr)
        return result.stdout

    def test_a_configured_store_points_builds_at_the_core_family(self) -> None:
        """A build downloads dependencies, and every one of them lives in core."""
        self.assertEqual("https://packages.codec.dev/apt/core",
                         self.url_for({"CODEC_APT_PUBLIC_URL": "https://packages.codec.dev"}))

    def test_the_prefix_is_normalised(self) -> None:
        self.assertEqual("https://packages.codec.dev/mirror/core",
                         self.url_for({"CODEC_APT_PUBLIC_URL": "https://packages.codec.dev/",
                                       "CODEC_APT_S3_PREFIX": "/mirror/"}))

    def test_without_a_store_nothing_changes(self) -> None:
        """Unset must keep the old tree: this change may not brick a working build."""
        self.assertEqual("https://pabi277.github.io/CodeC/dev", self.url_for({}))

    def test_the_app_reads_the_same_store(self) -> None:
        """The client and the plan have to agree on the base URL.

        The app ships this constant, so a mismatch is not a typo the CI notices —
        it is an app that installs nothing until the next release.
        """
        app = (REPO_ROOT / "app" / "src" / "main" / "java" / "com" / "codeci" / "ide"
               / "ui" / "terminal" / "ShellEnvironment.kt").read_text()
        self.assertIn('const val PACKAGE_REPOSITORY_BASE_URL = "https://packages.codec.dev/apt"', app)
        self.assertIn('const val PACKAGE_REPOSITORY_LEGACY_URL = "https://pabi277.github.io/CodeC/dev"', app)
        plan = (REPO_ROOT / "docs" / "phases" / "02-packages-toolchains" / "chat-phase108"
                / "PUBLISH_PLAN.md").read_text()
        self.assertIn("https://packages.codec.dev", plan)


class ExternalSiteTest(unittest.TestCase):
    """With the tree on an object store, the Pages artifact must carry no packages."""

    def test_a_website_only_artifact_refuses_package_bytes(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            site = root / "website"
            site.mkdir()
            (site / "index.html").write_text("<html></html>")
            artifact = root / "artifact"
            (artifact / "dev").mkdir(parents=True)
            (artifact / "dev" / "stray.deb").write_bytes(b"x")
            result = subprocess.run(
                [sys.executable, str(COMPOSE), str(site), str(artifact), "--external"],
                text=True, capture_output=True,
            )
            self.assertNotEqual(0, result.returncode)
            self.assertIn("served elsewhere", result.stderr + result.stdout)

    def test_a_website_only_artifact_composes(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            site = root / "website"
            site.mkdir()
            (site / "index.html").write_text("<html>hi</html>")
            artifact = root / "artifact"
            artifact.mkdir()
            result = subprocess.run(
                [sys.executable, str(COMPOSE), str(site), str(artifact), "--external"],
                text=True, capture_output=True,
            )
            self.assertEqual(0, result.returncode, result.stderr)
            self.assertTrue((artifact / "index.html").is_file())
            self.assertTrue((artifact / ".nojekyll").is_file())
            self.assertFalse((artifact / "dev").exists())


class PublishScriptTest(unittest.TestCase):
    """The uploader refuses an unsigned tree before it touches the network."""

    def test_an_unsigned_tree_is_refused(self) -> None:
        script = PACKAGES / "scripts" / "publish-apt-tree.sh"
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp) / "tree"
            (tree / "dists" / "stable").mkdir(parents=True)
            result = subprocess.run(
                ["bash", str(script), str(tree)],
                text=True, capture_output=True,
                env={
                    "PATH": "/usr/bin:/bin",
                    "CODEC_APT_S3_ENDPOINT": "https://example.invalid",
                    "CODEC_APT_S3_BUCKET": "bucket",
                    "CODEC_APT_S3_ACCESS_KEY": "key",
                    "CODEC_APT_S3_SECRET_KEY": "secret",
                },
            )
            self.assertEqual(1, result.returncode)
            self.assertIn("refusing to publish an unsigned or incomplete tree", result.stderr)

    def test_an_unconfigured_store_exits_three(self) -> None:
        """Exit 3 is the caller's signal to keep publishing to Pages."""
        script = PACKAGES / "scripts" / "publish-apt-tree.sh"
        with tempfile.TemporaryDirectory() as tmp:
            result = subprocess.run(
                ["bash", str(script), tmp],
                text=True, capture_output=True, env={"PATH": "/usr/bin:/bin"},
            )
            self.assertEqual(3, result.returncode)


if __name__ == "__main__":
    unittest.main()
