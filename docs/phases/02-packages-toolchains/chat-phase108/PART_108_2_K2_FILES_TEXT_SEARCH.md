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

## Cards and probes (written 2026-12-30, run 52800534173 in flight)

Cards key on the **deb name**, not the recipe root — the same rule that made `curl` a card
under `libcurl`. So eleven of the fourteen roots get a card:

| Root | Card / binary | Probe | Evidence |
|---|---|---|---|
| `zip` `unzip` | `zip`, `unzip` (Info-ZIP) | `-v` | Info-ZIP prints the version banner from `-v` |
| `liblzma` | `xz-utils` / `xz`, `partOf: liblzma` | `--version` | the CLI ships as the `xz-utils` subpackage |
| `jq` | `jq` | `--version` | |
| `yq` | `yq` | `--version` | mikefarah's Go build |
| `fzf` | `fzf` | `--version` | |
| `zoxide` | `zoxide` | `--version` | |
| `eza` | `eza` | `--version` | |
| `ncdu` | `ncdu` | `--version` | **pinned at 1.22** — a 1.x release; `src/main.c` carries `{'v', 0, "-v,-V,--version"}` |
| `pv` | `pv` | `--version` | |
| `parallel` | `parallel` | `--version` | GNU parallel |

Three roots get a `noCard` reason instead of a card whose check would fail. The card schema
allows only the five version flags (`package_display.PROBE_FLAGS`), and the app re-applies
that list, so a tool without such a flag cannot be expressed:

- **`7zip`** — 7-Zip's console parser has no version switch at all. The switch table in
  `CPP/7zip/UI/Common/ArchiveCommandLine.cpp` at tag 26.07 carries only `?`, `h`, `-help`
  plus the `i` info command, and `i` is not one of the five allowed probes.
- **`unrar`** — prints its banner on bare invocation and has no version switch; `-v` is the
  archive-listing switch, so it must not be borrowed.
- **`moreutils`** — a collection with no single versioned binary (`sponge`, `ts`, `vidir`
  … each take their own options); nothing to probe.

`liblzma` therefore stays a *root with a card* (via `xz-utils`), unlike `libcurl`/`libsqlite`,
whose CLIs were never roots. Seventeen cards and seventeen snapshot rows in total (K2 + K9).

## The motion

Roots + `CODEC_REPOSITORY_GROUP_K2_FILES_TEXT_SEARCH` → 11 cards + 3 `noCard` reasons + 11
snapshot rows → host suite → one dispatch (estimated 45–70 min/arch) → publish (carry-forward:
no base/llvm/langs rebuild) → device smoke round.

## Correction (2026-12-31, from K3's evidence)

The perl reading below was correlation, and a later leg shows what the mechanism actually was:
K3's aarch64 leg built every root and then died with `curl: (28) Connection timed out after
30002 milliseconds` four times against `archive.hadrons.org` for libmd's tarball, ending in
`Failed to download` (run `52880434874`). That is exactly the signature the K2 legs left — the
log stops at curl's progress header with nothing after it — and the build step now retries a leg
once when the log says `Failed to download`.

So the honest summary of K2 is: **the trigger was a source host timing out**, the roots that
went out first happened to be the ones whose tarball came from a slow host, and the perl rebuild
is a *cost* (twenty minutes and thousands of files) rather than a proven fault. `parallel`,
`moreutils`, `perl` and `exiftool` stay deferred for the weaker but still true reason that they
are the archive's only perl consumers and the rebuild is not worth paying on every leg.

## Result

| Round | Groups | Outcome |
|---|---|---|
| `52834838476` | both halves, split for the first time | 🟢 compression 12m11s / 15m24s · 🔴 text/search at parallel |
| **`52849893602`** | `k2_text_search` without the two perl roots | 🟢 **both arches** — aarch64 19m51s, x86_64 18m59s |

**Twelve of K2's fourteen roots build on both architectures.** `parallel` and `moreutils` are
registered as `k2_perl_deferred` and are the diagnosis for a future round: the fault is the
from-source perl build their closure pulls in, not the two recipes.

## The perl rebuild is the fault (2026-12-30, six rounds)

Six dispatches, both architectures every time, the same line. What the widened annotation
finally showed is that the last thing the leg does is *install perl's man pages* and start a
download; the leg then stops with nothing written after curl's progress header. Disk is measured,
not assumed: **84 GB free, 40% used** (`52840389396`).

`build-package-repository.sh` says it plainly in its header — every dependency is rebuilt, never
downloaded — so `parallel` and `moreutils` (both `TERMUX_PKG_DEPENDS="perl"`) force a full perl
5.42.2 build from source, ~20 minutes and several thousand files, on every attempt. That rebuild
is the only thing the failing nine-root half has that no green chunk has.

So the two roots are **deferred to `k2_perl_deferred`** — registered, counted, not dispatched,
with the evidence on this page. Nothing is dropped from the program and nothing is published
until the group is green. The other seven roots (`jq` `yq` `fzf` `zoxide` `eza` `ncdu` `pv`) need
no perl and go out now.

## Split: K2 became two groups (2026-12-30)

Five red dispatches (`52809572225`, `52815993366`, `52822050026`, `52828776423`) all stopped at
the same line — GNU parallel's download — with nothing after curl's progress header. Disk was
measured, not guessed: **free=84 GB, used 42%** at death. The leg had Perl-from-source, Go and
Rust in one closure, so the chunk is now two, on the K16 precedent:

| Group | Roots | First dispatch |
|---|---|---|
| `k2_files_compression` | `zip` `unzip` `7zip` `unrar` `liblzma` | 🟢 `52834838476` — aarch64 **12m11s**, x86_64 **15m24s** |
| `k2_text_search` | `jq` `yq` `fzf` `zoxide` `eza` `ncdu` `pv` `parallel` `moreutils` | 🔴 same run, both arches, still at parallel's download |

The split paid for itself on the first try: five roots moved from "never built" to built and
green, and the fault is now provably confined to the nine-root half rather than smeared over
fourteen. `k2_text_search` still dies at the same line with 84 GB free — so the next question is
narrow: what is `parallel`'s download doing, and the answer has to come from the log itself.

Same 14 roots, same cards, same 136 in the program — only the leg boundary moved, so a
toolchain-heavy package can no longer hide eleven innocent ones. Whichever half stays red is
diagnosed on its own.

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
