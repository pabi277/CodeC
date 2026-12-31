# CodeC Phase 108.11 — K11 — rust, alone

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** L (isolated) · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"Read all the documents and start phase 108"*)
> **Roots (1):** `rust`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K11 (written 2026-12-30; every name verified against the pinned ref `1bbe6690`)

## First move: evidence, not code

`rust` depends on `libllvm`, `lld`, `clang`, `openssl` and `zlib` at runtime, so its leg **rebuilds libllvm first** — the measured 2 h 17 m (aarch64) / 2 h 13 m (x86_64) long pole from run `33669069048`. That is why this chunk has one root, the same precedent as the `llvm` group itself.

Every root name was matched against the pinned upstream tree this session (`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at `1bbe66903526df2e8af51e704316bc68ede72603`), and each recipe's `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe. Dependencies, licences and the heavy edges below are `git show` reads of those `build.sh` files.

## The review this chunk owes

**Recorded fallback:** if a libllvm bump pushes this leg past ~4.5 h, `rust` moves into `CODEC_REPOSITORY_GROUP_LLVM` (one line in `properties.codec.sh`) instead of getting its own leg — the census says so before the dispatch, not after a timeout.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K11` in `properties.codec.sh` → recipe-override/security review → one card per root in `codec-packages/catalog/codec-package-display.json` **and** the matching `codec-package-snapshot.json` row (Phase 106 makes the display file the only author of cards, and `test_package_display.py` refuses a published root without text) → `python3 -m unittest discover -s codec-packages/tests` green locally → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish (the coverage gate needs every group in the pool) → device smoke round.

## Exit condition

`pkg install` of the K11 roots succeeds on the owner's phone; the smoke round below passes; every new card shows a ✓ backed by its probe. A red chunk is fixed for-cause, never papered over. The measured leg duration replaces the estimate in this doc.

## Tests (plan)

- Per-root smoke script on device: the binary exists and answers its probe flag (`$PREFIX/bin/<binary> <flag>`), plus the smoke commands above.
- Host suite: `test_package_display.py` (a card for every root, or a `noCard` reason), `test_ci_guardrails.py` (group union = full list, no overlap, dry-run resolution), and the recipe-override tests for anything this chunk changes.
- CI: both arch legs green; the dispatch's own run id goes in this doc.

## Known problems this chunk is expected to meet

- The leg's duration is the number the whole estimate rests on; it is recorded here.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the manifest carries their text.
- Names that look obvious but do not exist at the pinned ref are listed, with reasons, in the census §4 — this chunk does not re-litigate them.
