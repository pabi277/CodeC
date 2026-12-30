# Phase 107 — Python GUI, Route A (app-only)

**Status:** 🚧 IMPLEMENTED on `arena/4afeb662-codec` (2026-12-30), **device pass required**
(viewer rows against a developer-supplied server), not merged · **GUI device acceptance
(tkinter hello-world, turtle, IDLE) deferred to 108·K13.** **Owner command:** *"Read all the
documents and start phase 107"* (2026-12-30). **Owner rows:** *"a complete gui that can handle
tinker, turtle etc all"* and *"pydroid can do it"* (2026-10-14). Series roadmap:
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
| [107.1](PART_107_1_DISPLAY_SCREEN.md) | Display screen | `GuiDisplayScreen` renders the RFB framebuffer through a pure-Kotlin client; touch→pointer, IME→keysym, scaling |
| [107.2](PART_107_2_RUN_WITH_GUI.md) | Run-with-GUI orchestration | tkinter/turtle detection offers GUI mode; `Xvnc` + script started as one run, always reaped |
| [107.3](PART_107_3_INPUT_SCALING.md) | Input & scaling polish | Touch-sized framebuffer geometry, integer-step scaling, keyboard toggle, rotation |

## Standing laws honoured

Pure protocol/policy + thin wiring, wiring-pin tests (house §6); host tests are the record, CI is
the executor; **device pass required** (touch mapping, rotation). **No new dependency:** the
brief's "noVNC in a WebView first" was corrected at implementation start (recorded in Part 107.1
§As built) — noVNC is a third-party JS library (MPL-2.0, ~0.5 MB) and the WebView route would
have left the pointer/keysym policies as decoration. A small pure-Kotlin RFB client (raw
encoding, None security, loopback) is both dependency-free and host-testable byte for byte.
**UI order law (owner, 2026-12-23): the reskin comes last** — display chrome uses existing
roles and tokens only. No new permission, DataStore key or Settings control.

## Exit condition (split honestly)

App-side exit here: the viewer renders an RFB stream from a developer-supplied server and
orchestration starts/stops cleanly. **GUI device acceptance (tkinter hello-world, turtle demo,
IDLE) is a deferred row executed in 108·K13**, the first moment the packages exist — per the
owner's order law. Then this README gains its `## Implementation` record.

## Implementation (2026-12-30)

**Owner command:** *"Read all the documents and start phase 107"*. Every governing document was
read first (`prompt.md`, `rule.md` §1–§9, `docs/phases/README.md`, the category index, the
103–108 roadmap, the research dossier, `HOW_TO_CREATE_A_PHASE.md`, and the Phase 103/104/106
records); the brief above was the plan, the part docs' `## As built` sections say what changed.

**Code — pure, host-tested (`app/src/main/java/com/codeci/ide/ui/gui/`):**
`RfbWire` (every client message as bytes, ServerInit/rectangle parsing, raw pixel decode;
clean-room from the public RFB spec, fetched 2026-12-30), `Framebuffer`, `RfbClient`
(3.3/3.7/3.8 handshake, security None, raw rectangles, Bell/ServerCutText, one outstanding
update request, exactly-once disconnect), `RfbSocketTransport`, `RfbEndpoint` +
`RfbBindPolicy` (loopback only, port = 5900 + display), `DisplayScale` + `PointerMapping` +
`PointerTracker` + `PointerButtons` (integer-step fit, finger→pixel, first-pointer rule,
hold = right button), `KeysymMapping` + `Keysyms` + `KeyCodes` + `GuiImePolicy`
(characters and Android key codes → X11 keysyms; composing text never sent),
`GuiScriptDetector` + `PythonSource` (import detection past comments and strings),
`GuiLaunchPolicy` + `GuiDisplayNumber` + `GuiServerWait` + `GuiAvailability` + `GuiOfferPolicy`
(loopback Xvnc arguments, touch-sized geometry, free display number, port wait, readiness,
ask-once), `GuiKeyboardPolicy`, `GuiOffer` + `GuiReadinessProbe`, `GuiKeyView` (the IME
surface).

**Code — wiring:** `GuiRunViewModel` (activity-scoped: foreground notification → `Xvnc`
directly → wait for the port → the script with `DISPLAY` → either side ending reaps both),
`GuiDisplayViewModel` (one RFB client per display, the Bitmap bridge), `GuiDisplayScreen`
(Canvas at the fit, gestures, status pill, output strip, keyboard/sharp-scale/stop buttons,
router-driven Back), `Screen.Gui` route in `MainActivity`, the offer in `EditorViewModel`
(`offerGuiRun` in both RUN ▶ paths) and its dialog in `EditorScreen`. Strings under
`gui_*` in `values/strings.xml`.

**Tests (host, pre-validated 117/0 on the kotlinc/JRE harness before CI):**
`RfbWireTest` 11 · `RfbClientTest` 9 · `PointerMappingTest` 12 · `KeysymMappingTest` 8 ·
`GuiDetectionTest` 9 · `GuiLifecycleTest` 10 · `KeyboardPolicyTest` 4 ·
`GuiDisplayWiringTest` 7 · `GuiOrchestrationWiringTest` 7 · `BackHandlerWiringTest` +1
(the display's handler) — 78 new cases. The harness caught one real production fault before
CI (the framebuffer geometry's floor/shrink factors were combined with `min`, so a tiny
screen was never grown to the 320 px floor) and five test slips.

**CI:** `Build APK` ✅ GREEN — run [`52698948728`](https://github.com/pabi277/CodeC/actions/runs/52698948728) (assemble debug + release, `:app:testDebugUnitTest`, `:app:lintDebug`), tip `e74d7a5`. The first push (`42f3e4e`, run `52697400519`) failed to compile — the Android-only files are the ones the host harness cannot see — and the second (`3617837`, run `52698265526`) caught four more type errors; both fix rounds are recorded in JOURNEY §2026-12-30.

**Not claimed:** the exit condition. The viewer rows need the owner's phone
([`DEVICE_ROUND.md`](DEVICE_ROUND.md)); the GUI rows wait for 108·K13.
