# CodeC Phase 106.2 — Install sets + honest probes

> **Status:** 🚧 IMPLEMENTED on `arena/0d5bbd40-codec` (2026-12-23), **device pass required**, not merged · **Cost:** `[client-only]` · **Effort:** M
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

## As built (2026-12-23)

- **Sets.** Node is `nodejs` then `npm`; Python is `python` then `python-pip`. The set is sent as one line
  joined with `&&`, so it finishes even if the user leaves Packages, and progress is read from the line
  `pkg` writes for each package.
- **Five faces** (`CardTruth`): available · incomplete (names what is missing) · installed, not checked ·
  not verified (names what did not run) · ✓. Only the last one has a tick.
- **A verdict belongs to one file.** It is stored with the program's size and date in
  `$PREFIX/var/lib/codec-pkg/probes`. If the file changes, the tick goes away by itself.
- **Probes run after an install and on the refresh button, never otherwise.** So after updating CodeC,
  packages that were already installed read *"Installed, not checked yet"* until refresh is tapped once.
- **Retry needed a new flag.** A plain `pkg install` of a damaged package answers "already the newest
  version" and changes nothing. `pkg install --reinstall` downloads and installs it again. RETRY uses it
  for the broken package only; REINSTALL uses it for the whole card (before, REINSTALL did nothing).
- **Uninstall** now names the real packages (the Lua, IntelliSense and clangd cards named wrong ones). It
  is not offered for what the package manager or the shell itself needs: Bash, coreutils, grep, sed,
  gawk, less, tar, gzip, diffutils, curl.
- **A running script is not rewritten.** Every prepared shell used to rewrite `bin/pkg`; a check during an
  install could have cut the running script off. Unchanged scripts are now left alone.
- **Language servers.** The three `vscode-*` servers have no version flag; a healthy one stops with
  "Use arguments of createConnection". That sentence is their check.

## Found, not fixed: the CSS and JSON language servers

Their npm package, `@zed-industries/vscode-langservers-extracted`, is broken: in 4.10.8, 4.10.7, 4.10.4
and 4.10.2 the CSS and JSON servers stop with "Cannot find module" (HTML works in 4.10.8 and 4.10.7; run
in the sandbox, not on a phone). The two cards install and then honestly say *not verified*. The original
package, `vscode-langservers-extracted` 4.10.0, starts all three. Changing the publisher of a package
that users install is the owner's decision, and `IntelliSenseCatalogTest` pins the present one.

**For the fix:** both packages claim the same program names, so `npm install -g` of the original stops with
`EEXIST` where the broken one is installed. `npm uninstall -g @zed-industries/vscode-langservers-extracted`
first (it succeeds when nothing is there), then the install: all three start (tried in the sandbox).
