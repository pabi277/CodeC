# CodeC Phase 107.2 — Run-with-GUI orchestration

> **Status:** 📋 PLANNED · **Cost:** `[client-only]` · **Effort:** M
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
