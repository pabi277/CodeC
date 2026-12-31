# CodeC Phase 108.10 — K10 — languages and the JVM

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** L · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"Read all the documents and start phase 108"*)
> **Roots (9):** `perl` `lua51` `guile` `golang` `shellcheck` `openjdk-21` `openjdk-17` `kotlin` `plantuml`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K10 (written 2026-12-30; every name verified against the pinned ref `1bbe6690`)

## First move: evidence, not code

The runtimes CodeC does not publish yet and the whole JVM line. Read at the pin: `perl` needs only `libandroid-utimes`; `guile` pulls `libgc, libgmp, libunistring, libffi`; `golang` needs `clang` (published) and is a bootstrap-Go build; `openjdk-17` needs `libandroid-shmem, libandroid-spawn, littlecms, alsa-plugins, libjpeg-turbo`; `kotlin` and `plantuml` both depend on `openjdk-21`.

Every root name was matched against the pinned upstream tree this session (`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at `1bbe66903526df2e8af51e704316bc68ede72603`), and each recipe's `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe. Dependencies, licences and the heavy edges below are `git show` reads of those `build.sh` files.

## The review this chunk owes

**One JVM, built once.** `openjdk-21` is the JDK `kotlin` and `plantuml` need; `openjdk-17` stays because the older JDK is what several Java projects still target. `shellcheck` is a Haskell build — if it cannot build inside the chunk's budget it is **deferred with the reason and the measured failure in this doc**, and the other eight still ship.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K10` in `properties.codec.sh` → recipe-override/security review → one card per root in `codec-packages/catalog/codec-package-display.json` **and** the matching `codec-package-snapshot.json` row (Phase 106 makes the display file the only author of cards, and `test_package_display.py` refuses a published root without text) → `python3 -m unittest discover -s codec-packages/tests` green locally → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish (the coverage gate needs every group in the pool) → device smoke round.

## Dispatch log and the three-way split (2026-12-30)

| Run | Result |
|---|---|
| `52853390474` | 🔴 aarch64 — two causes on one leg |

The leg went red for reasons that had nothing to do with each other, which is the argument for
small legs:

1. **`ld.lld: error: unable to find library -landroid-posix-semaphore`** while linking
   `shellcheck` (the cabal/aosp-libs class). Its `TERMUX_PKG_DEPENDS="libffi, libgmp, libiconv"`
   is comma-separated and its `TERMUX_PKG_BUILD_DEPENDS="aosp-libs"` is what should provide that
   stub; the closure did not have it at link time. One root, one cause, its own group.
2. **perl.** `perl` is a root of this chunk, and its 5.42.2 recipe build is the exact step that
   killed six K2 legs. It is already published (carry-forward keeps that deb), so it moves to
   `k2_perl_deferred` with `parallel`, `moreutils` and `exiftool` rather than holding a chunk
   hostage again.

The chunk is therefore three groups: `k10_languages_jvm` (`lua51` `guile` `golang` `kotlin`
`plantuml`), `k10_jvm_heavy` (`openjdk-17` `openjdk-21` — the aosp-libs class, and their recipes
ship a postinst that is now stubbed) and `k10_shellcheck`.

### shellcheck: the fix is a declaration, not a stub hunt

Two rounds went looking for a missing `libandroid-*` library and stubbed one at a time —
`-landroid-posix-semaphore` (run 52853390474), then `-landroid-utimes` (run 52874054609). The
third round stopped guessing and read the recipes instead:

* both libraries exist as packages at the pin (`packages/libandroid-posix-semaphore`,
  `packages/libandroid-utimes`);
* `packages/ghc/build.sh` depends on both, because GHC's rts calls into them;
* `packages/shellcheck/build.sh` depends on `libffi, libgmp, libiconv` and nothing else, and
  its binary links that same rts.

So shellcheck's recipe under-declares a dependency that the linker has always needed. The
override adds the two names to `TERMUX_PKG_DEPENDS` (fail-loud if upstream rewords the line) and
the group carries both packages as roots, because a deb that links them has to depend on them on
the device as well. No version, source or hash moves.

### The JVM family is blocked by pulseaudio, not by Java

`openjdk-17`, `openjdk-21`, `kotlin` and `plantuml` all pull a JDK, the JDK pulls
`alsa-plugins`, and that chain reaches `pulseaudio`, whose meson configure stops with

```
../src/meson.build:613:14: ERROR: Dependency "sndfile" not found (tried pkg-config)
```

even though `libsndfile` is the first thing in pulseaudio's `TERMUX_PKG_DEPENDS` and this
pipeline builds every dependency into a fresh prefix. Two runs, two architectures
(`52865589618` k10_languages, `52874054609` k10_jvm_heavy), same line, 42% disk free. That is
a dependency-order question with no remote diagnosis left to guess, so those four roots stay in
`k10_jvm_heavy` — registered, counted, not published — and are the first thing to reproduce
locally.

## Exit condition

`pkg install` of the K10 roots succeeds on the owner's phone; the smoke round below passes; every new card shows a ✓ backed by its probe. A red chunk is fixed for-cause, never papered over. The measured leg duration replaces the estimate in this doc.

## Tests (plan)

- Per-root smoke script on device: the binary exists and answers its probe flag (`$PREFIX/bin/<binary> <flag>`), plus the smoke commands above.
- Host suite: `test_package_display.py` (a card for every root, or a `noCard` reason), `test_ci_guardrails.py` (group union = full list, no overlap, dry-run resolution), and the recipe-override tests for anything this chunk changes.
- CI: both arch legs green; the dispatch's own run id goes in this doc.

## Known problems this chunk is expected to meet

- **`golang` writes into `$HOME/go` on first use** — the smoke round runs `go env GOMODCACHE` to prove it lands inside the app's home, not in a read-only path.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the manifest carries their text.
- Names that look obvious but do not exist at the pinned ref are listed, with reasons, in the census §4 — this chunk does not re-litigate them.
