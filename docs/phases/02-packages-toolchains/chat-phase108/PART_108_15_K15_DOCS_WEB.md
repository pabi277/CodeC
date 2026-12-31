# CodeC Phase 108.15 — K15 — documents and the web

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M–L · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"Read all the documents and start phase 108"*)
> **Roots (9):** `qpdf` `poppler` `ghostscript` `lynx` `w3m` `tidy` `libxml2` `xmlstarlet` `html2text`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K15 (written 2026-12-30; every name verified against the pinned ref `1bbe6690`)

## First move: evidence, not code

PDF and HTML on a phone: `pdftotext`/`pdftoppm` (poppler), `qpdf` to repair/split/decrypt, `ghostscript` to convert, two text browsers, `tidy`, `xmllint` (libxml2) and `xmlstarlet`. Read at the pin: `poppler` build-depends on `boost`, `g-ir-scanner`; `ghostscript` needs `jbig2dec, leptonica, libidn, openjpeg, littlecms`, `tidy` needs `libxslt`.

Every root name was matched against the pinned upstream tree this session (`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at `1bbe66903526df2e8af51e704316bc68ede72603`), and each recipe's `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe. Dependencies, licences and the heavy edges below are `git show` reads of those `build.sh` files.

## The review this chunk owes

**Licence review:** `ghostscript` is AGPL-3.0-or-later. Distributing it unmodified is fine and CodeC links none of it; the fact is recorded here rather than discovered later. `libxml2` is the closure many other chunks share (`ctags` in K6, `cmake` in K5 build against it), so its leg is shorter than the recipe list suggests.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K15` in `properties.codec.sh` → recipe-override/security review → one card per root in `codec-packages/catalog/codec-package-display.json` **and** the matching `codec-package-snapshot.json` row (Phase 106 makes the display file the only author of cards, and `test_package_display.py` refuses a published root without text) → `python3 -m unittest discover -s codec-packages/tests` green locally → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish (the coverage gate needs every group in the pool) → device smoke round.

## Exit condition

`pkg install` of the K15 roots succeeds on the owner's phone; the smoke round below passes; every new card shows a ✓ backed by its probe. A red chunk is fixed for-cause, never papered over. The measured leg duration replaces the estimate in this doc.

## Tests (plan)

- Per-root smoke script on device: the binary exists and answers its probe flag (`$PREFIX/bin/<binary> <flag>`), plus the smoke commands above.
- Host suite: `test_package_display.py` (a card for every root, or a `noCard` reason), `test_ci_guardrails.py` (group union = full list, no overlap, dry-run resolution), and the recipe-override tests for anything this chunk changes.
- CI: both arch legs green; the dispatch's own run id goes in this doc.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the manifest carries their text.
- Names that look obvious but do not exist at the pinned ref are listed, with reasons, in the census §4 — this chunk does not re-litigate them.
