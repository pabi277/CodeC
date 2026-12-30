# CodeC Phase 108.6 — K6 — source intelligence and generators

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"Read all the documents and start phase 108"*)
> **Roots (8):** `ctags` `cscope` `global` `doxygen` `swig` `re2c` `patchelf` `indent`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K6 (written 2026-12-30; every name verified against the pinned ref `1bbe6690`)

## First move: evidence, not code

Tag files are how `vim`/`neovim` navigate a project without an LSP; `cscope` and `global` do it for C specifically, which is what CodeC is for. `swig` and `re2c` are build-time tools for C libraries, `patchelf` repairs a rebuilt binary's interpreter, `indent` formats C. Read at the pin: `ctags` needs `libjansson, libxml2, libyaml` (`libxml2` is K15's root); `global` needs `libltdl`.

Every root name was matched against the pinned upstream tree this session (`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at `1bbe66903526df2e8af51e704316bc68ede72603`), and each recipe's `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe. Dependencies, licences and the heavy edges below are `git show` reads of those `build.sh` files.

## The review this chunk owes

No override expected. `doxygen` builds documentation with the published `python`; it is the chunk's longest recipe but has no unusual closure.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K6` in `properties.codec.sh` → recipe-override/security review → one card per root in `codec-packages/catalog/codec-package-display.json` **and** the matching `codec-package-snapshot.json` row (Phase 106 makes the display file the only author of cards, and `test_package_display.py` refuses a published root without text) → `python3 -m unittest discover -s codec-packages/tests` green locally → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish (the coverage gate needs every group in the pool) → device smoke round.

## Cards and probes (written 2026-12-30)

All eight roots get a card. Three probes are not the obvious `--version`:

| Root | Binary | Probe | Note |
|---|---|---|---|
| `ctags` | `ctags` | `--version` | universal-ctags |
| `cscope` | `cscope` | `-V` | prints the version, then usage |
| `global` | `global` | `--version` | GNU GLOBAL's query tool (the package also ships `gtags`) |
| `doxygen` `re2c` `patchelf` `indent` | same | `--version` | |
| `swig` | `swig` | `-version` | SWIG spells it with one dash |

Snapshot rows carry the pin versions: 6.2.1 (ctags, epoch `2:` stripped), 15.9, 6.7, 1.18.0,
4.5.0, 4.5.1, 0.19.1, 2.2.13.

## Exit condition## Exit condition

`pkg install` of the K6 roots succeeds on the owner's phone; the smoke round below passes; every new card shows a ✓ backed by its probe. A red chunk is fixed for-cause, never papered over. The measured leg duration replaces the estimate in this doc.

## Tests (plan)

- Per-root smoke script on device: the binary exists and answers its probe flag (`$PREFIX/bin/<binary> <flag>`), plus the smoke commands above.
- Host suite: `test_package_display.py` (a card for every root, or a `noCard` reason), `test_ci_guardrails.py` (group union = full list, no overlap, dry-run resolution), and the recipe-override tests for anything this chunk changes.
- CI: both arch legs green; the dispatch's own run id goes in this doc.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the manifest carries their text.
- Names that look obvious but do not exist at the pinned ref are listed, with reasons, in the census §4 — this chunk does not re-litigate them.
