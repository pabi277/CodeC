# CodeC Phase 106.1 — Manifest-driven catalog

> **Status:** 🚧 IMPLEMENTED on `arena/0d5bbd40-codec` (2026-12-23), **device pass required**, not merged · **Cost:** `[client-only]` · **Effort:** M
> **Owner row (verbatim):** "the most used and working pkg will be great"

## First move: evidence, not code

- `ModuleCatalog.kt` hardcodes the three cards (GNU Binutils :82, CMake :91, GDB Debugger
  :100) with names, descriptions, and `pkg install` strings written by hand. Grep finds no
  manifest reader in the UI layer.
- `properties.codec.sh` `CODEC_REPOSITORY_PACKAGES` (33 roots) is the build-side source of
  truth; the published repository manifest is its published form. The manifest schema must be
  read at implementation start (first move, before design sign-off).

## Design

Pure policy: manifest entry → card model. A card exists iff the entry is in the manifest and
`published`; subpackage names (`file` from `libmagic`, `curl` from `libcurl`) become
installable cards of their own, linked to their root. The hand-written entries move to a
manifest-side display block (name, one-line description, category) so the app never re-authors
what the repository already states. `ModuleCatalog` becomes a thin adapter over the policy;
its hardcoded card list is deleted, not kept as a fallback. Unknown/malformed entries are
skipped and logged, never rendered.

## The Android edge

Manifest fetch reuses the existing repository client; offline → last-known manifest, with a
stale badge from existing roles only. No new dependency or permission.

## Exit condition

Device rows: a card removed from the manifest disappears with no app update; a newly published
chunk's cards appear after a manifest refresh; no card offers an unpublished package.

## Tests (plan)

- `ManifestCatalogTest` (new): published/unpublished filtering, subpackage cards, malformed
  entry skip, display-block fallback.
- `ManifestCatalogWiringTest` (new, source pin): the UI reads the policy, not `ModuleCatalog`'s
  old hardcoded list; the hardcoded card names are gone from `ModuleCatalog.kt`.
- Existing package suites stay green untouched.

## Deferred / rejected with reasons

- **User-authored cards** — rejected: the manifest is the only author (owner's truth law).

## As built (2026-12-23)

- **Where the card text lives:** `codec-packages/catalog/codec-package-display.json`: name, one line,
  category, program, check flag, install set. `generate-repository.py` copies the cards of the packages
  it publishes into `repository.json` as `display`; the APK packs the same file.
- **The rule** (`ManifestCatalog`): a card exists only if *every* package it installs is published for
  this phone's processor. The display text decides what a card says, never whether it is there.
- **The live manifest has no `display` block yet.** Until the owner republishes, the app joins the live
  package list with the text in the APK. That already covers all of today's packages and every removal.
  *New* packages from Phase 108 need the block, and it arrives with the publish that adds them.
- **Gone, because they were never published:** Binutils, CMake, GDB, GitHub CLI, Vim. The Lua card
  installed `lua`, which does not exist; the package is `lua54`.
- **New, because they were published without a card:** Autoconf, Automake, Libtool, M4, PHP, Ruby,
  Perl, SQLite, grep, sed, gawk, less, file.
- **Offline:** the last downloaded list, labelled with its date. On a phone that was never online it is
  the list packed into the APK (`codec-package-snapshot.json`), also labelled. This is a saved manifest
  and goes through the same rule; it is not a second hand-written list.
- **Limit:** that packed list was read from the `aarch64` index. An x86_64 device that has never been
  online shows almost no cards until it is; it could not install anything before that anyway.
- **Trust.** `repository.json` is not covered by the repository signature (`pkg` verifies its own files).
  So the block cannot carry a command: a card names a program and picks a flag from a fixed list, and
  both the generator and the app refuse anything else.
- `test_package_display.py` fails when a published root has neither card text nor an entry in `noCard`.
