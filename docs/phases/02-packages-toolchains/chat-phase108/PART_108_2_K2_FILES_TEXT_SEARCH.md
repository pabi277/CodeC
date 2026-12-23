# CodeC Phase 108.2 — K2 files·text·search (14 roots)

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged + owner command
> **Roots:** `zip` `unzip` `7zip` `unrar` `liblzma` (→`xz-utils`) `jq` `yq` `fzf` `zoxide`
> `eza` `ncdu` `pv` `parallel` `moreutils`

## First move: evidence, not code

Roadmap `PHASE103_108_ROADMAP.md` §Phase 108, K2 row (names verified at pinned ref
`1bbe6690`, 2026-08-20). `liblzma` ships the `xz-utils` subpackage — its card is a 106.1
subpackage card, not a root card.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K2_FILES_TEXT_SEARCH` in `properties.codec.sh` →
override review → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish → device smoke
round.

## Exit condition

`pkg install` of the K2 roots succeeds on device; smoke: `jq .` on real JSON, `7z`
round-trip, `xz` round-trip via `xz-utils`.

## Tests (plan)

Per-root smoke script (binary exists + `--version`-class probe) run on device; CI leg green
for both architectures. Re-measure the leg duration into this part's record.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically.
