# CodeC Phase 108.5 — K5 — build tools around the compiler

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"Read all the documents and start phase 108"*)
> **Roots (8):** `cmake` `ninja` `pkg-config` `bison` `flex` `ccache` `gettext` `binutils`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K5 (written 2026-12-30; every name verified against the pinned ref `1bbe6690`)

## First move: evidence, not code

A C/C++ project needs more than a compiler: a generator (`cmake`), a fast runner (`ninja`), a flag finder (`pkg-config`), parser generators (`bison`, `flex`), a cache (`ccache`), translations (`gettext`) and the binutils programmes. Read at the pin: `cmake` pulls `libarchive, libcurl, jsoncpp, libuv, rhash`; `binutils` is `libc++, zlib, zstd`.

Every root name was matched against the pinned upstream tree this session (`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at `1bbe66903526df2e8af51e704316bc68ede72603`), and each recipe's `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe. Dependencies, licences and the heavy edges below are `git show` reads of those `build.sh` files.

## The review this chunk owes

**`binutils` must never ship `cc`.** The app's TCC frontend owns `$PREFIX/bin/cc` (standing invariant, `rule.md` §6). The binutils recipe does not provide `cc`, and the chunk's smoke round checks `command -v cc` still resolves to the TCC frontend after install. If a future pin changes that, `apply-recipe-overrides.sh` strips it the way the `libllvm` clang subpackage strips its `bin/cc`.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K5` in `properties.codec.sh` → recipe-override/security review → one card per root in `codec-packages/catalog/codec-package-display.json` **and** the matching `codec-package-snapshot.json` row (Phase 106 makes the display file the only author of cards, and `test_package_display.py` refuses a published root without text) → `python3 -m unittest discover -s codec-packages/tests` green locally → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish (the coverage gate needs every group in the pool) → device smoke round.

## Exit condition

`pkg install` of the K5 roots succeeds on the owner's phone; the smoke round below passes; every new card shows a ✓ backed by its probe. A red chunk is fixed for-cause, never papered over. The measured leg duration replaces the estimate in this doc.

## Tests (plan)

- Per-root smoke script on device: the binary exists and answers its probe flag (`$PREFIX/bin/<binary> <flag>`), plus the smoke commands above.
- Host suite: `test_package_display.py` (a card for every root, or a `noCard` reason), `test_ci_guardrails.py` (group union = full list, no overlap, dry-run resolution), and the recipe-override tests for anything this chunk changes.
- CI: both arch legs green; the dispatch's own run id goes in this doc.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the manifest carries their text.
- Names that look obvious but do not exist at the pinned ref are listed, with reasons, in the census §4 — this chunk does not re-litigate them.
