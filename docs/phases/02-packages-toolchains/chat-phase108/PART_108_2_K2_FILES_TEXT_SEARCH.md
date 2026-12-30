# CodeC Phase 108.2 — K2 files · text · search (14 roots)

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"start phase 108"*)
> **Roots (14):** `zip` `unzip` `7zip` `unrar` `liblzma` (ships `xz-utils`) `jq` `yq` `fzf`
> `zoxide` `eza` `ncdu` `pv` `parallel` `moreutils`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K2

## First move: evidence, not code

Every name matched against the pinned tree this session (`1bbe6690`), every
`TERMUX_PKG_NAME` read. Read from the recipes:

- `liblzma` is the root; **`xz-utils` is its subpackage** (the CLI), so the card is a 106.1
  subpackage card (`"partOf": "liblzma"`), exactly like `file`→`libmagic` and `curl`→`libcurl`.
- `eza`, `zoxide` are cargo builds; `fzf`, `yq` are `go build`; `parallel` is Perl
  (`perl` is K10's root, and the build resolves it through the closure); `moreutils` needs
  `perl` and `libbsd`-class helpers only.
- **Licence review:** `unrar` is `TERMUX_PKG_LICENSE="non-free"` — distributed unmodified,
  as Termux does. Recorded in the census §3 and §6; it is not a chunk we can quietly forget.
- `7zip` is the `7zip` recipe (the upstream-maintained p7zip successor at this pin), not a
  vendor binary.

## The motion

Roots + `CODEC_REPOSITORY_GROUP_K2_FILES_TEXT_SEARCH` → 13 cards + the `xz-utils` subpackage
card + 14 snapshot rows → host suite → one dispatch (estimated 45–70 min/arch) → publish with
every group in the pool (coverage gate) → device smoke round.

## Exit condition

`pkg install` of the 14 roots succeeds on device; smoke below passes; every card's ✓ appears.

## Tests (plan)

- Device smoke: `jq .` on the live `repository.json`, `7z` create/extract round-trip,
  `tar -cJf`/`tar -xJf` through the `xz-utils` subpackage, `fzf --version`,
  `zoxide --version`, `eza --version`, `ncdu --version`, `pv --version`, `parallel
  --version`, `sponge` (moreutils).
- Host: `test_package_display.py` (cards cover the roots; `liblzma`'s card names its recipe),
  `test_ci_guardrails.py`, and any override test this chunk adds.
- Re-measure the leg duration into this part's record.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically.
- `lz4` and `webp` (the obvious neighbours) do not exist at the pin; `liblz4` exists only as
  a library and `libwebp` is K14's root.
