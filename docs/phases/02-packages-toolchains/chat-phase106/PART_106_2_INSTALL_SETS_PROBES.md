# CodeC Phase 106.2 — Install sets + honest probes

> **Status:** 📋 PLANNED · **Cost:** `[client-only]` · **Effort:** M
> **Owner row (verbatim):** "the most used and working pkg will be great"

## First move: evidence, not code

- Phase 20.1 device record: `npm` only worked when `nodejs`+`npm` were installed together.
  The current catalog has no set concept — each card installs one root.
- Grep for probe logic in the install path at implementation start: the ✓ state today is
  assumed from a completed install, not verified by running the binary.

## Design

Pure policy: a card declares an **install set** (ordered roots, e.g. Node = `nodejs` then
`npm`); install runs the set in order and reports per-root progress. A ✓ is shown only when
**every** probe in the set passes — each probe is a pure function of (root, run-result) with
one canonical command per root (`<binary> --version`-class, pinned in the manifest display
block). A failed probe leaves the card in an honest "installed but not verified" state with the
failing root named; retry re-runs only the failing root. Probes never run automatically in the
background — they run on install completion and on manual refresh.

## The Android edge

Install UI reuses the existing progress presentation (Phase 103-era installing card); no new
dependency or permission. Probes run in the prefix shell, not the interactive session.

## Exit condition

Device rows: Node card installs nodejs+npm in order; ✓ appears only after both probes pass;
breaking one root's binary flips its card back to unverified with the root named.

## Tests (plan)

- `InstallSetTest` (new): set ordering, partial-failure state, probe gating of ✓, retry of
  failing root only.
- `InstallSetWiringTest` (new, source pin): install writes through the set policy; no direct
  `pkg install` string is built in the UI.
- Existing package suites stay green untouched.

## Deferred / rejected with reasons

- **Automatic background re-probing** — rejected: probe-on-install + manual refresh is enough,
  and background probing would surprise users with shell activity.
