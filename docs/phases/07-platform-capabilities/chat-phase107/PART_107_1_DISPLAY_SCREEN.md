# CodeC Phase 107.1 — Display screen

> **Status:** 📋 PLANNED · **Cost:** `[client-only]` · **Effort:** L
> **Owner row (verbatim):** "a complete gui that can handle tinker, turtle etc all"

## First move: evidence, not code

- Grep: no `GuiDisplay`, RFB, VNC, or Xvnc code in `app/`. `WebPreviewScreen` is the existing
  WebView host — the noVNC-first route reuses its plumbing instead of a second WebView stack.
- Research §5 (2026-10-14) is the route decision: real Tcl/Tk against a virtual X display
  (TigerVNC Xvnc), shown in-app. Native RFB client is the recorded upgrade, not the first
  move.

## Design

A `GuiDisplay` screen rendering an RFB stream via noVNC in a WebView first. Pure, host-testable
policy pieces: pointer mapping (touch → framebuffer coordinates with scaling factors),
keysym mapping (IME key events → RFB keysyms), and scaling (display size vs framebuffer size,
letterboxing policy). The WebView layer is thin wiring over those policies; a native RFB
client may replace it later behind the same mapping policy, recorded as an upgrade decision.

## The Android edge

WebView surface only — no new native dependency for the first move. Rotation keeps the
framebuffer orientation policy explicit (107.3). No new permission.

## Exit condition

App-side: the viewer renders an RFB stream from a developer-supplied server; taps land on the
expected framebuffer pixel; typing reaches the remote application.

## Tests (plan)

- `PointerMappingTest` (new): scaling, letterbox offsets, multi-touch first-pointer rule.
- `KeysymMappingTest` (new): printable keys, IME composition boundaries, special keys.
- `GuiDisplayWiringTest` (new, source pin): the screen reads mapping policy, not raw touch
  coordinates.
- Existing suites stay green untouched.

## Deferred / rejected with reasons

- **Native RFB client first** — rejected for the first move: the WebView route proves the
  mapping policies cheaply; native work starts only if the spike shows a real gap.
