# Phase 107 — Python GUI, Route A (app-only)

**Status:** 📋 PLANNED (brief only, 2026-12-23; no code written — implementation needs the
owner's "Start Phase 107"). **Owner rows:** *"a complete gui that can handle tinker, turtle etc
all"* and *"pydroid can do it"* (2026-10-14). Series roadmap:
[`PHASE103_108_ROADMAP.md`](../../../roadmaps/PHASE103_108_ROADMAP.md); research:
[`TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md`](../../../research/TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md)
§5. Depends on **104** (session/process care) and **106** (install sets). Builds everything
that does not need the packages to exist; the GUI spike is deferred to **108·K13**.

## Why this phase exists (evidence, verified 2026-12-23)

- **No GUI display exists.** Grep: zero `GuiDisplay` / RFB / VNC / Xvnc code in `app/`.
- **Tkinter is absent by one-line policy.** `apply-recipe-overrides.sh` excludes the
  `python-tkinter` subpackage and `properties.codec.sh` records why ("tk would pull the whole
  X11 closure; CodeC has no X11 use for Tkinter"). At the pinned ref that subpackage ships
  `tkinter/`, `_tkinter.*.so`, **`turtle.py`**, `turtledemo`, and `idlelib` — so published
  Python has no tkinter, no turtle, no IDLE. Route A (real Tcl/Tk against a virtual X
  display, TigerVNC Xvnc, shown in-app) reverses that exclusion in Phase 108, not here.
- **Session care is ready.** Phase 104 closed PTY truth and session facts; the server
  lifecycle in 107.2 binds to a run the way 104's sessions do.

## Parts

| Part | Title | One-line shape |
|---|---|---|
| [107.1](PART_107_1_DISPLAY_SCREEN.md) | Display screen | `GuiDisplay` renders an RFB stream (noVNC/WebView first); touch→pointer, IME→keysym, scaling |
| [107.2](PART_107_2_RUN_WITH_GUI.md) | Run-with-GUI orchestration | GUI mode in run profiles; tkinter/turtle detection offers it; server lifecycle bound to the run |
| [107.3](PART_107_3_INPUT_SCALING.md) | Input & scaling polish | Tk scaling defaults for touch, keyboard show/hide, rotation |

## Standing laws honoured

Pure protocol/policy + thin wiring, wiring-pin tests (house §6); host tests are the record, CI
is the executor; **device pass required** (touch mapping, rotation). No new dependency unless a
recorded spike proves one necessary (WebView/noVNC first). **UI order law (owner, 2026-12-23):
the reskin comes last** — display chrome uses existing tokens only.

## Exit condition (split honestly)

App-side exit here: the viewer renders an RFB stream from a developer-supplied server and
orchestration starts/stops cleanly. **GUI device acceptance (tkinter hello-world, turtle demo,
IDLE) is a deferred row executed in 108·K13**, the first moment the packages exist — per the
owner's order law. Then this README gains its `## Implementation` record.
