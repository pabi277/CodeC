# CodeC Phase 108.1 — K1 shell-core (14 roots)

> **Status:** ✅ BUILD GREEN (run `52743231194`, 2026-12-30) — 14/14 roots built and packaged
> on both arches after six faults fixed for-cause (§ *Dispatch log*). ⏳ OPEN: the publish
> dispatch (needs the base/llvm/langs legs in the same pool) and the owner's device smoke
> round. No package is advertised on the site until the publish commit. **Cost:** `[package]` ·
> **Effort:** M · **Gate:** 103–107 merged (✅ 2026-12-30, PR #131) + owner command
> (✅ *"Read all the documents and start phase 108"*)
> **Roots (14):** `zsh` `fish` `bash-completion` `starship` `util-linux` `findutils` `procps`
> `inetutils` `mandoc` `bc` `dialog` `dos2unix` `which` `time`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K1

## First move: evidence, not code

Every root was matched against the pinned upstream tree this session
(`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at
`1bbe66903526df2e8af51e704316bc68ede72603`) and each recipe's `TERMUX_PKG_NAME` was read: all
14 exist in `packages/`, none renames its deb, so the publish coverage gate can key on the
recipe name. Read from those recipes:

- `fish` — `TERMUX_PKG_DEPENDS="bc, libandroid-support, libc++, mandoc, ncurses,
  ncurses-utils, pcre2"`. Two of those (`bc`, `mandoc`) are roots of this same chunk, so the
  leg builds that closure once. **`ncurses-utils` does not exist at the pin** — it is a
  *subpackage* of `ncurses`, and the build resolves it through the closure like every other
  internal edge.
- `zsh` — `TERMUX_PKG_DEPENDS="libandroid-support, libcap, ncurses, termux-tools, pcre2"`.
  **`termux-tools` is the review item of the chunk** (below).
- `starship` — a cargo build (`TERMUX_PKG_BUILD_DEPENDS="zlib"`), like `ripgrep`/`fd` which
  the `base` leg already builds; the toolchain is in the image.
- `which` — GNU which 2.25 (`mirrors.kernel.org/gnu/which`), so `--version` is a real flag
  (the Debian shell script of the same name is not what gets built).
- `bash-completion` — ships completion files only, **no binary of its own**, which is why it
  is the one root of this chunk in the catalog's `noCard` list.

## The review this chunk owes — `zsh` and `termux-tools`

`termux-tools` is the official Termux command set. Its recipe
(`packages/termux-tools/build.sh`) depends on `termux-am (>= 0.8.0)`, `termux-am-socket`,
`termux-core`, `termux-exec`, and it **installs its own `pkg` wrapper**, `termux-change-repo`
and the motd. CodeC writes its own `pkg` frontend into `$PREFIX/bin/pkg` (the app owns that
file, `ShellEnvironment.pkgScript`) and every apt source it hands the device points at the
CodeC channel. A package that owns `pkg` would either overwrite the frontend or repoint it at
the official Termux repository — both are forbidden by the standing laws.

So exactly one runtime edge is dropped, with the same fail-loud, idempotent shape the bash
removal has had since Phase 3:

```bash
# apply-recipe-overrides.sh (Phase 108.1)
ZSH_RECIPE="$TREE/packages/zsh/build.sh"
# … grep the TERMUX_PKG_DEPENDS line, sed ', termux-tools' out,
#   fail if termux-tools survives, print the resulting line
```

Verified against the real pinned tree this session, not a fixture:

```text
recipe-overrides: zsh runtime dependencies (termux-tools removed):
  TERMUX_PKG_DEPENDS="libandroid-support, libcap, ncurses, pcre2"
```

Nothing else in the chunk needs an override: no other root names a `termux-*` package.

## What was implemented (2026-12-30)

- **`codec-packages/properties.codec.sh`** — the 14 roots in a new
  `CODEC_REPOSITORY_GROUP_K1_SHELL_CORE` (with the round-5 comment: why each edge was
  reviewed). **They stay in the group only until the chunk publishes**: the commit that
  publishes K1 moves them into `CODEC_REPOSITORY_PACKAGES`, which is the *published* promise
  and is checked for exact equality against the public website's package table — so the site
  can never advertise a package the repository does not have. The group comment now states
  the Phase 108 truth: one group per chunk, dispatched alone, merged for publishing.
- **`codec-packages/scripts/apply-recipe-overrides.sh`** — the `zsh` override above.
- **`codec-packages/catalog/codec-package-display.json`** — 13 cards (one per root that has a
  binary) with one-line summaries, categories from the fixed five, a binary and a probe flag
  from the fixed list; `bash-completion` in `noCard` with its reason. Card faces: `zsh`,
  `fish`, `starship`, `dmesg` (util-linux), `find`, `ps`, `hostname` (inetutils), `mandoc`,
  `bc`, `dialog`, `dos2unix`, `which`, `time`.
- **`codec-packages/catalog/codec-package-snapshot.json`** — the 13 matching rows with the
  versions read from the pinned recipes (`zsh 5.9.2`, `fish 4.8.1`, `starship 1.26.0`,
  `util-linux 2.42.1-4`, `findutils 4.10.0-1`, `procps 3.3.17-6`, `inetutils 2.7`,
  `mandoc 1.14.6-6`, `bc 1.08.2-1`, `dialog 1.3-20260721`, `dos2unix 7.5.6`, `which 2.25`,
  `time 1.9-1`). The snapshot is the offline first-run list; the live manifest replaces it.
- **`.github/workflows/package-repository.yml`** — two changes this chunk needed and every
  later chunk inherits:
  1. the dispatchable group names are now **read from `properties.codec.sh`**
     (`compgen -v CODEC_REPOSITORY_GROUP_`) instead of a hardcoded `base|llvm|langs`, so a
     chunk group appears the moment it is written and a typo still fails in seconds;
  2. **chunk coverage gate** in `publish-dev`: every root of every group named in the
     dispatch must have a `.deb` for both architectures in the merged pool *before* signing.
     A chunk can no longer publish an unchanged repository because its leg was missing.
     A salvaged leg that the reused run does not have is now named and stops the publish.
- **Tests** — `test_ci_guardrails.py` now derives the group set from the file, still proves
  the union equals the full list with no overlap, requires every non-catalog group to be a
  `k<N>_<slug>`, and asserts the new workflow wiring (dynamic resolution + coverage gate);
  `test_recipe_overrides.py` gained the `zsh` removal and the "a pin that already dropped it
  is left alone" case; `test_package_display.py` proves every published root has a card or a
  reason and that the snapshot covers exactly the bundled cards.

**Host suite: 112 cases, `OK (skipped=4)`** — run this session:
`python3 -m unittest discover -s codec-packages/tests -p 'test_*.py'`.

## Dispatch log (what the CI actually did)

The first three dispatches never reached a compiler. Each failure below is a real defect of
*this repository*, not of the chunk's recipe list, and each was fixed for-cause before the
next dispatch — that is the point of dispatching a chunk before publishing it.

| # | Run | Outcome | Cause | Fix (commit) |
|---|-----|---------|-------|--------------|
| 1 | `52711072348` | both legs fail ≈4 min | job log unreadable from here, so the workflow could not name its own failure | the build step now tees `build-package-repository.log` and a failure step annotates the error lines (`379db0e`) |
| 2 | `52713969253` | both legs fail ≈4 min | `ERROR: NDK (/home/builder/lib/android-ndk-r29) not pointing at a directory!` — `ghcr.io/termux/package-builder` is a **rolling tag** that no longer ships the NDK the pinned tree insists on. The toolchain was the one part of the build that was never pinned | build the builder image from the pinned tree's own `scripts/Dockerfile` (NDK r29, SHA-256 pinned at the ref) and hand it to `run-docker.sh` via `TERMUX_BUILDER_IMAGE_NAME` (`895e809`) |
| 3 | `52715292778` | both legs fail ≈17 min | image build succeeded (NDK fault gone); zsh then died on `Failed to download https://www.zsh.org/pub/zsh-5.9.2.tar.xz` → **404**: zsh.org keeps only the newest release in `/pub` and moved 5.9.2 to `/pub/old` | narrow, hash-provable source rewrite in `apply-recipe-overrides.sh`: zsh.org's own `/pub/old/SHA256SUM` lists `36fa7343…` for that file, byte-identical to the recipe's `TERMUX_PKG_SHA256` |
| 4 | `52719197286` | both legs fail ≈31–35 min (first dispatch to reach real compilation) | zsh built; fish died in its rust step: failed to load source for dependency `fluent-ftl-tools` — the 4.8.1 lockfile fetches that crate and `gettext-po-file-parser` from **codeberg.org**, which the container could not load | recipe hook (`termux_step_post_get_source`) rewrites the host to `github.com/danielrainer/fluent-ftl-tools`, where the pinned commit `5917664c…` is published with the same SHA-1 — host swapped, code and revision check untouched; aborts if a codeberg reference survives |
| 5 | `52734892816` | both legs fail ≈37 min — **all 14 roots built** | `generate-repository: ERROR: mandoc_1.14.6-6_aarch64.deb: maintainer scripts are not allowed: postinst` — mandoc's recipe defines its own `termux_step_create_debscripts` (a `makewhatis -Q` postinst plus a dpkg trigger), and a recipe definition wins over the repo-wide stub | stub the definition in the mandoc recipe itself (`apply-recipe-overrides.sh`), appended last so the last-definition rule lands on it; `apropos` stays empty until `makewhatis -Q` is run once — `man` needs no database and is the card's probe |
| 6 | `52743231194` | ✅ **both legs green** — x86_64 38m22s, aarch64 54m36s; 14/14 roots built and `generate-repository` wrote both dists; publish skipped (`publish=false`) | — | — |

Cost of the five: ≈2 h 20 m of runner time, zero packages published, no branch to unwind —
and four defects that would have broken **every** chunk (the rolling image, the source-URL
drift rule, the unreachable git-dependency host, and the maintainer-script gate) are gone
before the first relay.

**The measurement the plan asked for.** The green run (`52743231194`) took **38m22s (x86_64)**
and **54m36s (aarch64)** from checkout to the finished repository, and each leg spends ≈10–12
min of that building its own builder image — so the 14 roots themselves compile in roughly
25–45 min/arch. That is a quarter of the plan's estimate and 1/7th of the 6-hour ceiling. Every
later chunk is now a known quantity, and the aarch64 leg is consistently the slower one
(runner speed, not the recipes: run 5 was 37m20s/37m00s the other way round).

**A lesson about the channel.** The first four runs' red lines were read through GitHub's
check-run annotations, which cap at about a dozen entries per run and drop the rest in
emission order. The old step spent that budget on pattern matches, and `@'REPLACE_STRERROR'@`
matches `ERROR` — so run 4's "mandoc configure failure" was **noise from a successful build**,
not a defect. The step now spends its annotations on the packed log tail; that is what showed
`time` finishing and the real failure underneath it.

## The motion (remaining rows for this chunk)

One CI dispatch (2 arch legs, target ≪ 6 h/arch; the estimate is 40–60 min/arch **after**
the ≈12-minute image build) →
publish with every group in the pool (the coverage gate is what proves it) → **device smoke
round**: `pkg install zsh fish bash-completion starship util-linux findutils procps inetutils
mandoc bc dialog dos2unix which time`, then `zsh -c exit`, `fish -c exit`, `man ls` renders,
`starship -V`, and every card's ✓ appears.

## Exit condition

`pkg install` of the 14 roots succeeds on the owner's phone; the smoke round passes; every
new card shows a ✓ backed by its probe. The measured leg duration replaces the estimate here.

## Tests (plan)

- Per-root smoke on device: `$PREFIX/bin/<binary> <probe flag>` for the 13 card faces, and
  `ls $PREFIX/share/bash-completion/completions` for `bash-completion`.
- Host: the three suites named above (green, 112 cases), including the two new guardrails —
  the pinned builder image and the zsh `pub/old` rewrite.
- CI: **both arch legs green** — run `52743231194` (x86_64 38m22s, aarch64 54m36s).

## Publish path — why K1 waits for a merge (2026-12-30)

The publish dispatch was attempted from the work branch and rejected before a single step
ran (run `52798247655`, one second):

```
X Branch "arena/9a74c914-codec" is not allowed to deploy to github-pages due to environment protection rules.
```

The `github-pages` environment carries a branch policy that allows `main` only, so the
publish job cannot run from an `arena/*` branch at all — this is not a build failure and not
a missing secret. K1 is therefore **catalogued** on the branch (its 14 roots are in
`CODEC_REPOSITORY_PACKAGES`, `PUBLISHED_CHUNKS` names `k1_shell_core`) and **published** in
the first dispatch after the merge, using `source_run_id=52743231194` so the already-green
artifacts are published as-is with no rebuild, and `carry_forward=true` so base/llvm/langs
come from the channel instead of being rebuilt (dry-run: 413 debs, 556 MB, run
`52798898826`).

Consequence for the rest of Phase 108: build and debug on the branch, publish per merge.
Every chunk batch costs one merge there instead of one publish dispatch here.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the
  manifest carries their text.
- **`ncurses-utils`** is not a root (it does not exist at the pin; it is an `ncurses`
  subpackage that arrives with the closure).
- **Card probe flags** are read from upstream documentation; the device smoke round is what
  proves them. A ✓ that never appears is a card defect fixed for-cause, not an argument.
