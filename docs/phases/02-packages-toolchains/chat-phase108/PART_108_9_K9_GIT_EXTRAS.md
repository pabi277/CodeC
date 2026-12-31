# CodeC Phase 108.9 — K9 — git extras

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"Read all the documents and start phase 108"*)
> **Roots (6):** `tig` `hub` `git-crypt` `subversion` `gitui` `lazygit`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K9 (written 2026-12-30; every name verified against the pinned ref `1bbe6690`)

## First move: evidence, not code

What a user of CodeC's Git panel asks for next: a terminal UI (`tig`, `lazygit`, `gitui`), the hub-style CLI, encrypted files (`git-crypt`) and the repos that still live in subversion. Read at the pin: `tig` needs `git, pcre2, ncurses`; `gitui` needs `libgit2, libssh2, openssl`; `subversion` needs `apr, apr-util, serf, libmagic, libsqlite, liblz4`.

Every root name was matched against the pinned upstream tree this session (`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at `1bbe66903526df2e8af51e704316bc68ede72603`), and each recipe's `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe. Dependencies, licences and the heavy edges below are `git show` reads of those `build.sh` files.

## The review this chunk owes

**`git-crypt` is the security-relevant one** — it is a GPG-based filter, so its fixture in this chunk's review asserts it installs no maintainer script and no service. `subversion` was deferred from round 2 beside `git-svn`; with `git-svn` excluded (Phase 4.5 override), the `svn` CLI is now a root of its own instead of a git subpackage.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K9` in `properties.codec.sh` → recipe-override/security review → one card per root in `codec-packages/catalog/codec-package-display.json` **and** the matching `codec-package-snapshot.json` row (Phase 106 makes the display file the only author of cards, and `test_package_display.py` refuses a published root without text) → `python3 -m unittest discover -s codec-packages/tests` green locally → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish (the coverage gate needs every group in the pool) → device smoke round.

## Cards and probes (written 2026-12-30)

All six roots get a card; the deb name equals the recipe name for every one of them, so
there is no `partOf` here:

| Root | Binary | Probe | Note |
|---|---|---|---|
| `tig` | `tig` | `--version` | text-mode git browser |
| `hub` | `hub` | `--version` | |
| `git-crypt` | `git-crypt` | `--version` | checked in `git-crypt.cpp:155` — it has no `version` command, but it does accept `--version` |
| `subversion` | **`svn`** | `--version` | the deb is `subversion`, the binary is `svn` |
| `gitui` | `gitui` | `--version` | |
| `lazygit` | `lazygit` | `--version` | |

Six snapshot rows, pin versions 2.6.1, 2.14.2, 0.8.0, 1.14.5, 0.28.1, 0.64.1.

## Red legs and the fix (2026-12-30, run 52800534173)

Both K9 legs failed, identically, on a dependency of `subversion`:

```
termux - build of 'apr' done
Building dependency apr-util if necessary...
Downloading https://downloads.apache.org/apr/apr-util-1.6.5.tar.gz
```

`apr-util` is pinned at **1.6.5**, but Apache's live mirror keeps only current
releases — it now serves 1.6.6 and 404s 1.6.5 (termux master moved to 1.6.6 too).
So this is a transport failure, not a build failure: nothing in the recipe is
wrong, the tarball simply is not on that host any more.

**Second red (same run family, both arches):** with the download fixed the legs reached
`subversion`'s own install step and died there:

```
mv: cannot overwrite 'perl5/site_perl/5.42.2/<arch>-android/auto': Directory not empty
mv: cannot overwrite 'perl5/site_perl/5.42.2/<arch>-android/SVN': Directory not empty
```

The recipe relocates its SWIG perl bindings with `mv` into
`$PREFIX/lib/perl5/site_perl/<perl recipe version>/<arch>-android`, and `mv` refuses to
overwrite a non-empty directory — so the step is only correct on a pristine prefix. The
override redefines `termux_step_post_make_install` last (bash takes the later definition, the
mandoc precedent) and merges with `cp -a` + `rm -rf`, which carries modes and symlinks exactly
like `mv` and removes what `mv` would have moved. Versions, patches and hashes are untouched,
and the deb's file list is the same. A test pins the fail-loud check so recipe drift cannot
skip it silently.

Fix for the apr-util download, in `apply-recipe-overrides.sh`: rewrite that single SRCURL to
`archive.apache.org/dist/apr/`, which keeps every release — **the version and
the SHA-256 stay exactly as pinned**, so the tarball is still verified against
the hash in the recipe. Two host tests cover it: the rewrite lands, and other
Apache URLs are left alone. K9 re-dispatched after the fix; this doc gets the new
run id and both legs' durations when they are green.

## Dispatch log

| Run | Commit | Result |
|---|---|---|
| `52800534173` | `4b6ca01` | 🔴 apr-util 1.6.5 → 404 on the live Apache mirror |
| `52804952209` | `54a790f` | 🔴 subversion: `mv` onto a non-empty perl tree |
| `52812346371` | `6a7bd87` | 🔴 subversion: `cp` into a read-only perl tree |
| **`52819680152`** | `6b7bd87`+ | 🟢 **both legs green** — x86_64 **36m54s** (19:06:35→19:43:29), aarch64 **51m25s** (→19:58:02) |

Four rounds, three for-cause fixes, all inside `apply-recipe-overrides.sh`: the Apache archive
rewrite, the merge-instead-of-move relocation, and reopening the destination tree before the
copy. Nothing was dropped from the chunk to make it pass — all six roots build, `subversion`
included, on both architectures.

Next: this chunk is ready to publish with `source_run_id=52819680152` once it is on `main`.

## Exit condition

`pkg install` of the K9 roots succeeds on the owner's phone; the smoke round below passes; every new card shows a ✓ backed by its probe. A red chunk is fixed for-cause, never papered over. The measured leg duration replaces the estimate in this doc.

## Tests (plan)

- Per-root smoke script on device: the binary exists and answers its probe flag (`$PREFIX/bin/<binary> <flag>`), plus the smoke commands above.
- Host suite: `test_package_display.py` (a card for every root, or a `noCard` reason), `test_ci_guardrails.py` (group union = full list, no overlap, dry-run resolution), and the recipe-override tests for anything this chunk changes.
- CI: both arch legs green; the dispatch's own run id goes in this doc.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the manifest carries their text.
- Names that look obvious but do not exist at the pinned ref are listed, with reasons, in the census §4 — this chunk does not re-litigate them.
