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

## The CSS and JSON language servers: found broken, fixed 2026-12-23, device-accepted 2026-12-24

**Found.** Their npm package was `@zed-industries/vscode-langservers-extracted`. In 4.10.8, 4.10.7, 4.10.4
and 4.10.2 the CSS and JSON servers stop with "Cannot find module" (HTML works in 4.10.8 and 4.10.7). The
two cards installed and honestly said *not verified*; the owner saw that on his phone (row 28).

**Fixed** on his answer *"Yes, fix it"*: the cards install the original, `vscode-langservers-extracted`
4.10.0 (MIT, same program names). Tried in the sandbox with the phone's versions, Node 26.4.0 and npm
11.19.0; **the phone passed rows 30–32** (owner, 2026-12-24: "Yes it worked", build 1563).

- **The old package goes first.** Both own the same program names: npm refuses the new one with `EEXIST`,
  and installing it with `--force` before removing the old one deletes all three programs. So RETRY and
  REINSTALL run `npm cache add` (stops here without internet, nothing lost), `npm uninstall -g` of the old
  one, then the install. UNINSTALL names both packages.
- **One install, three cards.** The package holds the HTML, CSS and JSON servers. After an install for one
  card, all three programs are checked; before, the other two kept their old verdict.
- **The JSON card promised too much.** The server offers nothing special for `package.json`: CodeC
  configures no schemas. The card now names what it does: completion from the `$schema` a file names, and
  of names already used in the file.
- **Security notices** (`npm audit`): the same six in both packages; the two severe ones are in the
  Markdown server's parser, which CodeC does not start.
