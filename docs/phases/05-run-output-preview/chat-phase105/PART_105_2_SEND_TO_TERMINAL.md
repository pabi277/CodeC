# CodeC Phase 105.2 — Send to terminal + cwd

> **Status:** 🚧 IMPLEMENTED on `arena/0d5bbd40-codec` (2026-12-23), **device pass required**, not merged · **Cost:** `[client-only]` · **Effort:** M
> **Owner row (verbatim):** "a powerful terminal directly connected with editor just like i want"

## First move: evidence, not code

- Grep: no `sendToTerminal` anywhere in `app/` — the editor and terminal share no write path
  today. `TerminalViewModel` / `PtySession` own session input; the editor owns the open file
  and the 103.1 selection model.
- `SessionFacts` (Phase 104.3, on `main`) already carries cwd inheritance between sessions;
  this part extends the same facts object, not a parallel cwd store.

## Design

Two editor actions, both pure-policy first: (1) **Send file path** — emits the open file's
absolute path as a command line to the active session (quoted, shell-escaped by a pure
function); (2) **Send selection as command** — takes the 103.1 selection (or nothing, never
the transcript fallback), joins soft-wrapped lines, and writes it as input. Cwd policy: when a
project opens, the *next* session starts in the project root; existing sessions are untouched
(their cwd is truth, per 104.3). All three go through one `SendToTerminal` policy object so
escaping rules cannot drift between actions.

## The Android edge

Actions live in the editor overflow menu (grouped, per the UI redesign spec) and, if a device
row asks, the editor header. No new dependency, permission, or Settings control.

## Exit condition

Device rows: send path → shell prints the path and `ls` lists the file; send a selected
command → it executes; open a project → new session prompt shows the project directory.

## Tests (plan)

- `SendToTerminalTest` (new): shell escaping (spaces, quotes, `$`, backticks), selection join
  reuse, empty-selection rejection, cwd policy for new vs existing sessions.
- `SendToTerminalWiringTest` (new, source pin): actions write through `TerminalViewModel`,
  not a direct PTY call.
- Existing terminal suites stay green untouched.

## Deferred / rejected with reasons

- **Streaming editor edits into a live `cat`** — rejected: that is paste territory (103.1's
  toolbar), not a send action.

## As built (2026-12-23)

- Two rows in the editor's ⋮ menu, from the pure `SendToTerminal`.
- **Send path** saves the file first, then types its path, quoted for the shell, with a space after it
  and **no Enter**: the user decides what happens to it.
- **Run selection** sends exactly the selected text and Enter. Control characters are dropped, several
  lines go in as one bracketed paste, and with nothing selected the row is off; it never falls back to
  the whole file.
- **Directory.** The first tab opened after a project was opened starts in that project; later tabs
  follow the previous tab (104.3). No `cd` is typed into a tab that is already running, because it could
  land inside a running program.
