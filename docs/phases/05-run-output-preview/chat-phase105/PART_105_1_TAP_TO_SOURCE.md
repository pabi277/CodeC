# CodeC Phase 105.1 — Tap `file:line` → editor

> **Status:** 🚧 IMPLEMENTED on `arena/0d5bbd40-codec` (2026-12-23), **device pass required**, not merged · **Cost:** `[client-only]` · **Effort:** M
> **Owner row (verbatim):** "a powerful terminal directly connected with editor just like i want"

## First move: evidence, not code

- `OutputLineParser.kt:7–8` — already matches Clang `file:line:col: error:` and TCC
  `file:line: error:` forms. `CompilerDiagnostics.kt:32` documents the TCC shape. The span
  detection is therefore a *policy* extension (which columns are tappable, relative-path
  resolution), not a new parser.
- `OutputPanelView.kt:123` — diagnostics already render as two rows; there is no click handler
  opening the editor. Grep: no `openAtLine` in `app/`.
- `EditorViewModel` / `EditorFileReader` (Phase 103-era, on `main`) already open files by path —
  the tap target reuses that entry point.

## Design

Pure, Android-free policy: given a parsed diagnostic (file, line, col?) and the current
project root, resolve to an absolute path (relative diagnostics resolve against the terminal's
cwd — 104.3's `SessionFacts`, never the process cwd). The policy returns `null` for diagnostics
whose file does not exist on disk, for stdin/`-` pseudo-files, and for line numbers beyond the
file's end (clamped, recorded). Compose wiring: tappable span on the diagnostic row, plus the
full-line fallback (tap anywhere on the row). Opening reuses the existing file-open path and
scrolls to the line (existing editor scroll-to-line if present; otherwise a recorded follow-up).

## The Android edge

Tap target ≥ 48 dp; visual affordance is an underline/colour from existing roles only (Phase
40.5 law). No new dependency.

## Exit condition

Device rows: gcc error, Python traceback, and `grep -n` output each open the editor at the
exact line; a diagnostic for a missing file does nothing (no crash, no empty editor).

## Tests (plan)

- `DiagnosticSpanTest` (new): Clang/TCC shapes, relative vs absolute paths, missing-file and
  out-of-range-line rejection, stdin rejection.
- `TapToSourceWiringTest` (new, source pin): the output row calls the resolver before opening;
  no second file-open path is introduced.
- Existing `OutputLineParser` / `CompilerDiagnostics` suites stay green untouched.

## Deferred / rejected with reasons

- **Syntax-aware hyperlinking inside code** — out of scope; this part is diagnostics only.
- **Opening files outside the project root** — rejected for now: the resolver is root-scoped
  until a device row proves the need.

## As built (2026-12-23)

- `DiagnosticSpan` finds the span (gcc/clang/TCC, Python traceback, `grep -n`), `SourceTargetResolver`
  finds the file, `EditorJump` moves the cursor, `LogicalLines` joins a wrapped terminal line before it
  is read. All pure. A tap works in the Output panel **and** in the Terminal tab.
- **A line past the end goes to the last line, with no column.** The brief asked for both "clamp" and
  "do nothing"; an edited file is the common case, and landing near the place is more useful.
- **Relative paths are looked up in the output's own directory only.** Guessing in other folders could
  open the wrong file of the same name.
- **A missing file does nothing.** The compiler's temporary copy (`source_<stamp>.c`) means the file that
  is open.
- A terminal tap accepts the rows next to it, up to 48 dp, but never from the cursor row down, where the
  tap belongs to the keyboard.
