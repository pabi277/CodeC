# CodeC Phase 108.8 — K8 — archives and disks

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** S–M · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"Read all the documents and start phase 108"*)
> **Roots (6):** `cpio` `cabextract` `unar` `e2fsprogs` `parted` `mtools`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K8 (written 2026-12-30; every name verified against the pinned ref `1bbe6690`)

## First move: evidence, not code

The formats `zip`/`7z` do not cover (`cpio`, `.cab`, `.rar`-family via `unar`) and the tools to look inside a disk image without root. Read at the pin: `unar` pulls `libgnustep-base` and `libicu`; `e2fsprogs` needs `libarchive, libblkid, libuuid`; `mtools` and `parted` are small.

Every root name was matched against the pinned upstream tree this session (`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at `1bbe66903526df2e8af51e704316bc68ede72603`), and each recipe's `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe. Dependencies, licences and the heavy edges below are `git show` reads of those `build.sh` files.

## The review this chunk owes

**`e2fsprogs` and `parted` run unprivileged here** on purpose: they are for inspecting and repairing *image files*, not for touching Android's own partitions (which the app cannot and must not do). The card text says so, so nobody expects `mke2fs /dev/block/…` to work.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K8` in `properties.codec.sh` → recipe-override/security review → one card per root in `codec-packages/catalog/codec-package-display.json` **and** the matching `codec-package-snapshot.json` row (Phase 106 makes the display file the only author of cards, and `test_package_display.py` refuses a published root without text) → `python3 -m unittest discover -s codec-packages/tests` green locally → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish (the coverage gate needs every group in the pool) → device smoke round.

## Cards and probes (written 2026-12-30)

Four cards, two `noCard` reasons, and the reasons are the interesting half:

| Root | Binary | Probe | Note |
|---|---|---|---|
| `cpio` | `cpio` | `--version` | |
| `unar` | `unar` | `--version` | checked in XADMaster's `CSCommandLineParser.m`: `addVersionOptionNamed:@"version"`, alias `-v` |
| `e2fsprogs` | `mke2fs` | `-V` | a bundle: the card names `mke2fs`, which prints the e2fsprogs version |
| `parted` | `parted` | `--version` | |

No card, with the reason recorded rather than a probe guessed:

- **`cabextract`** — `-v` there means "list files as they are extracted", not version; no
  version switch is documented, and the schema allows only the five version flags.
- **`mtools`** — a bundle of `mcopy`/`mdir`/`mtype` with no single versioned binary we could
  verify from source this session.

Both are candidates to upgrade on the device round: if `cabextract -v` or `mtools -V` prints a
version banner on the phone, the card can be added then, with the transcript as the evidence.

## Exit condition## Exit condition

`pkg install` of the K8 roots succeeds on the owner's phone; the smoke round below passes; every new card shows a ✓ backed by its probe. A red chunk is fixed for-cause, never papered over. The measured leg duration replaces the estimate in this doc.

## Tests (plan)

- Per-root smoke script on device: the binary exists and answers its probe flag (`$PREFIX/bin/<binary> <flag>`), plus the smoke commands above.
- Host suite: `test_package_display.py` (a card for every root, or a `noCard` reason), `test_ci_guardrails.py` (group union = full list, no overlap, dry-run resolution), and the recipe-override tests for anything this chunk changes.
- CI: both arch legs green; the dispatch's own run id goes in this doc.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the manifest carries their text.
- Names that look obvious but do not exist at the pinned ref are listed, with reasons, in the census §4 — this chunk does not re-litigate them.
