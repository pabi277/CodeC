# CodeC Phase 105.2 — Send to terminal + cwd

> **Status:** 📋 PLANNED · **Cost:** `[client-only]` · **Effort:** M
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
