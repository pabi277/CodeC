# CodeC Phase 107.3 — Input & scaling polish

> **Status:** 🚧 IMPLEMENTED on `arena/4afeb662-codec` (2026-12-30), **device pass required** (feel rows), not merged · **Cost:** `[client-only]` · **Effort:** S–M
> **Owner row (verbatim):** "a complete gui that can handle tinker, turtle etc all"

## First move: evidence, not code

- 107.1's mapping policies are the substrate; this part tunes them against real Tk behaviour.
  No device acceptance is possible until 108·K13 — so this part is written against the
  protocol policies and a developer-supplied server, and its device rows are recorded as
  deferred to K13 alongside 107.2's.
- Research §5 records the Tk scaling question: default Tk scaling makes widgets phone-sized;
  touch-sized defaults (larger font scale, bigger hit targets) are set where the protocol
  allows.

## Design

Pure policy extensions: (1) scaling defaults — a framebuffer-to-screen scale policy that
prefers integer steps when the display allows, letterboxing otherwise; (2) keyboard
show/hide — tied to Entry/Text focus where the protocol allows, with a manual toggle always
available; (3) rotation — framebuffer re-request on configuration change, pointer mapping
recomputed, never a stale transform. All three are policy-first, host-tested; the wiring is
the `GuiDisplay` surface.

## The Android edge

No new dependency. Keyboard handling reuses the existing IME plumbing.

## Exit condition

App-side: rotation re-requests the framebuffer and taps stay aligned; keyboard shows on
Entry focus and hides on unfocus (where the protocol allows). Device acceptance of the
scaling feel is deferred to 108·K13.

## Tests (plan)

- `DisplayScaleTest` (new): integer-step preference, letterbox fallback, rotation recompute.
- `KeyboardPolicyTest` (new): focus-driven show/hide, manual override wins.
- `InputWiringTest` (new, source pin): `GuiDisplay` reads the scale/keyboard policies.
- Existing suites stay green untouched.

## Deferred / rejected with reasons

- **Custom Tk theming** — rejected: display plumbing first; widget theming is a polish
  phase after K13 acceptance.

## As built (2026-12-30)

**Scaling defaults for touch** (`GuiLaunchPolicy.geometryFor`, `DEFAULT_DPI = 120`): the
framebuffer is the phone's screen in pixels divided by 1.5 (720×1333 on a 1080×2000 screen),
clamped to a 320 px floor and a 1024×1600 ceiling with the aspect kept, so a Tk widget drawn
for a desktop lands about one and a half times larger under a finger; Xvnc reports 120 dpi so
Tk's point-based text follows. Both numbers are constants for the K13 spike to tune on a real
device — recorded, not guessed again.

**The scale policy** (`DisplayScale`): integer steps are preferred when they keep at least 85 %
of the best fractional fit (2× at 2.0–2.35×, else fractional); the framebuffer is centred with
letterbox bars; a framebuffer larger than the view scales down fractionally (no step below 1).
The user can switch to "sharp" (integer only) or fill with one button on the display.

**Keyboard** (`GuiKeyboardPolicy`): RFB carries no focus notification, so "an Entry has focus"
is a hint the protocol **cannot** give today; the keyboard is therefore the user's toggle
(its button on the display, `GuiKeyView.showIme()`), and a remote-focus hint, when a K13 hook
can supply one, applies only until the user has overridden it. The end of a run puts it away.

**Rotation:** the fit is `remember`-keyed on the measured view size and recomputed from it — no
transform is cached — and a size change asks for every pixel again (`requestFullUpdate`).
The letterbox bars are never clickable; a drag that leaves the window stays on its edge.

**Tests:** `DisplayScaleTest` and `PointerMappingTest` live together in `PointerMappingTest` 12
(integer-step rule both ways, the switch-off, three real viewports, rotation recompute, 1:1,
an unmeasured view, finger→pixel at integer and fractional scale, letterbox, edge clamp,
first-pointer rule, hold = right button) · `KeyboardPolicyTest` 4 · `GuiDisplayWiringTest` pins
the recompute-and-refresh and the policy-driven toggle.

**Exit condition — app side, met in code; "rotation keeps taps aligned" is a device row**
(`DEVICE_ROUND.md` D4–D6). The scaling *feel* is deferred to 108·K13 with the other GUI rows.
