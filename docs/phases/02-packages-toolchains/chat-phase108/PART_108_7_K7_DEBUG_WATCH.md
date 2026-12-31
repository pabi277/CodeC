# CodeC Phase 108.7 — K7 — debug and watch

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"Read all the documents and start phase 108"*)
> **Roots (7):** `gdb` `strace` `ltrace` `lsof` `psmisc` `inotify-tools` `entr`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K7 (written 2026-12-30; every name verified against the pinned ref `1bbe6690`)

## First move: evidence, not code

Debugging a native binary on the phone, and the two tools that make the edit-run loop hands-free. Read at the pin: `gdb` needs `guile, libmpfr, libexpat, libthread-db, python, readline, zlib, zstd` plus `libdw`; `strace`/`ltrace` need `libdw`/`libelf`; `lsof` needs `libtirpc`.

Every root name was matched against the pinned upstream tree this session (`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at `1bbe66903526df2e8af51e704316bc68ede72603`), and each recipe's `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe. Dependencies, licences and the heavy edges below are `git show` reads of those `build.sh` files.

## The review this chunk owes

**`gdb` is the closure of this chunk** (`guile` is K10's root, `python` is published). Nothing here needs an override. `psmisc` provides `killall`, `pstree`, `fuser` — useful next to K1's `procps` (both can be installed together; no file overlap).

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K7` in `properties.codec.sh` → recipe-override/security review → one card per root in `codec-packages/catalog/codec-package-display.json` **and** the matching `codec-package-snapshot.json` row (Phase 106 makes the display file the only author of cards, and `test_package_display.py` refuses a published root without text) → `python3 -m unittest discover -s codec-packages/tests` green locally → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish (the coverage gate needs every group in the pool) → device smoke round.

## Dispatch log

| Run | Result |
|---|---|
| `52853390474` | 🟢 aarch64 **1h46m10s** (22:30:58 → 00:17:08), all seven roots; x86_64 leg still running |

First try, no recipe change: `gdb` is the long pole (16.3 with its own binutils closure) and
`gdb`, `strace`, `ltrace`, `lsof`, `psmisc`, `inotify-tools` all built. `entr` was already a
`noCard` root; it built here too, so the reason on file is about its missing version flag, not
about the build.

## Exit condition

`pkg install` of the K7 roots succeeds on the owner's phone; the smoke round below passes; every new card shows a ✓ backed by its probe. A red chunk is fixed for-cause, never papered over. The measured leg duration replaces the estimate in this doc.

## Tests (plan)

- Per-root smoke script on device: the binary exists and answers its probe flag (`$PREFIX/bin/<binary> <flag>`), plus the smoke commands above.
- Host suite: `test_package_display.py` (a card for every root, or a `noCard` reason), `test_ci_guardrails.py` (group union = full list, no overlap, dry-run resolution), and the recipe-override tests for anything this chunk changes.
- CI: both arch legs green; the dispatch's own run id goes in this doc.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the manifest carries their text.
- Names that look obvious but do not exist at the pinned ref are listed, with reasons, in the census §4 — this chunk does not re-litigate them.
