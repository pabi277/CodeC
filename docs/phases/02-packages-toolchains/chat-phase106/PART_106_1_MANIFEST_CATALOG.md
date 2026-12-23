# CodeC Phase 106.1 — Manifest-driven catalog

> **Status:** 📋 PLANNED · **Cost:** `[client-only]` · **Effort:** M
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
