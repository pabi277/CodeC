# CodeC Phase 107.3 — Input & scaling polish

> **Status:** 📋 PLANNED · **Cost:** `[client-only]` · **Effort:** S–M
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
