# CodeC Phase 107.2 — Run-with-GUI orchestration

> **Status:** 🚧 IMPLEMENTED on `arena/4afeb662-codec` (2026-12-30), **device pass required** (orchestration rows), not merged · **Cost:** `[client-only]` · **Effort:** M
> **Owner row (verbatim):** "a complete gui that can handle tinker, turtle etc all"

## First move: evidence, not code

- Run profiles exist (`LanguageRunProfile` registry, Phase 21) with no GUI mode. Grep: no
  `tkinter`/`turtle` detection, no Xvnc launch path in `app/`.
- Research §5: the detection trick is Pydroid's behaviour — scan the script for `import
  tkinter` / `import turtle` and offer GUI mode. Clean-room behaviour, no code copied.

## Design

Pure detection policy over script text (imports, not string accidents: `import tkinter`,
`from tkinter import …`, `import turtle`). Run profiles gain a GUI mode: start the virtual
display server on demand, run the script with `DISPLAY` set, open `GuiDisplay` (107.1), and bind
the server lifecycle to the run — start on demand, localhost-only RFB, always reaped,
including under phantom-process pressure (foreground service, per the session-care pattern
from Phase 104). The offer is a prompt, not a silent switch: the user confirms GUI mode.

## The Android edge

Server lifecycle is process management in the existing session layer, not a new service type
unless the spike proves one necessary. No new permission.

## Exit condition

App-side: GUI mode offers itself on a tkinter script and starts/stops cleanly with the run;
no server process survives the run. **Device acceptance (tkinter hello-world, turtle, IDLE)
is deferred to 108·K13**, when the packages exist.

## Tests (plan)

- `GuiDetectionTest` (new): import forms, comments/strings excluded, `turtle` vs `turtle.py`
  filename, no-import scripts unaffected.
- `GuiLifecycleTest` (new): start/stop pairing, orphan reap on run cancel, localhost-only
  binding recorded.
- `GuiOrchestrationWiringTest` (new, source pin): run profiles call the detection policy
  before launching.
- Existing run suites stay green untouched.

## Deferred / rejected with reasons

- **Auto GUI mode without asking** — rejected: a headless run that suddenly opens a display
  surprises the user; the offer prompt is the Pydroid behaviour that works.

## As built (2026-12-30)

**Detection** (`GuiScriptDetector` + `PythonSource`): a small Python tokenizer strips comments
and string literals (prefixes, triple quotes, escapes, line and bracket continuation) and then
reads **import statements only** — `import tkinter`, `import tkinter.ttk as ttk`,
`from tkinter import …`, `import turtle`, `from turtle import …`, comma lists, parenthesised
imports. Not detected: comments, strings, `tkinterx`/`mytkinter`, a file merely named
`turtle.py`. Added on purpose: a `.pyw` file is GUI by the windowed-Python convention.
Limitation recorded: `__import__("tkinter")` hides in a string and is not seen.

**The offer** (`EditorViewModel.offerGuiRun`, called in both RUN ▶ paths for Python files
before anything starts): a prompt, never a silent switch. "Run with GUI" starts the run with a
display; "Run without GUI" replays the same RUN headless; both answers are remembered for that
file for the editor session (`GuiOfferPolicy` — the no-nag law); dismissing runs nothing. Before
the offer, `GuiReadinessProbe` reads two facts from the prefix: the `Xvnc` binary and
`_tkinter` under the Python lib's `lib-dynload`. A phone without either gets **no offer** —
the headless run proceeds exactly as before with one sentence in the Output panel
(`gui_needs_xvnc` / `gui_needs_tkinter`), so nothing dead-ends until 108·K13 publishes both.

**The run** (`GuiRunViewModel`, activity-scoped like the terminal's): the foreground
notification (`RunForegroundService`, the same service every long run uses — no second service
type) → `ShellBootstrap.prepare` → `Xvnc` started **directly** via `ProcessBuilder` with
`GuiLaunchPolicy.serverArgs` (`:n -localhost -nolisten tcp -securitytypes None -ac -depth 24
-dpi 120 -geometry WxH -rfbport 5900+n`) so the handle is the server itself → `GuiServerWait`
polls the loopback port (8 s) → the script runs through `ExecutionRunner` with
`DISPLAY=:n` in its environment → either side ending ends both: the script exits → the server
is reaped; the server dies (a 500 ms heartbeat sees it — phantom-process pressure included) →
the script is killed. Stop, Back and `onCleared` do the same. Everything is reaped in one
`finally`; `destroy()` then `destroyForcibly()`. A failure before "Running" (no server, a port
that never opens, the server dying with its own words) is shown with that reason.

**Display number:** the first free `X<n>` / `.X<n>-lock` from 1 (`GuiDisplayNumber`), read from
`$TMPDIR` (or `$PREFIX/tmp`) and its `.X11-unix` — **not** a hard-coded `/tmp`, which Android
does not have. Where the K13 `Xvnc` build actually puts its lock and socket is decided by that
build; confirm both listings against it when the package is real (a one-line change if they
differ). The same check applies to `GuiReadinessProbe`'s two paths (`$PREFIX/bin/Xvnc`,
`$PREFIX/lib/python3.x/lib-dynload/_tkinter*`). Both are listed in the README's *What is left*.

**Exit condition — app side, met in code; "starts/stops cleanly" is a device row**
(`DEVICE_ROUND.md` D7–D9, which need the K13 packages; until then they are **deferred rows**).
**Device acceptance (tkinter hello-world, turtle demo, IDLE) is deferred to 108·K13.**

**Tests:** `GuiDetectionTest` 9 · `GuiLifecycleTest` 10 (loopback-only arguments, `DISPLAY`,
geometry floor and ceiling, free display number, the port wait on a fake clock, readiness
matrix, ask-once, the endpoint refusing a non-loopback host) · `GuiOrchestrationWiringTest` 7
(detection before launch in both paths, remembered answers, the dialog's two buttons, the
activity-owned run, the direct loopback-bound launch with a `finally` reap, the policy as the
only author of server flags, no second service type).
