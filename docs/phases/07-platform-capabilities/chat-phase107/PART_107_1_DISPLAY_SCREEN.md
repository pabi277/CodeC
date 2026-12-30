# CodeC Phase 107.1 — Display screen

> **Status:** 🚧 IMPLEMENTED on `arena/4afeb662-codec` (2026-12-30), **device pass required** (viewer rows), not merged · **Cost:** `[client-only]` · **Effort:** L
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

## As built (2026-12-30)

**One correction to the brief, recorded so it is not re-litigated.** The plan said "noVNC in a
WebView first". At implementation start that turned out to be a **new dependency** — noVNC is a
third-party JavaScript library (MPL-2.0, roughly half a megabyte to vendor into `assets/`) — and
the house law is "no new dependency unless a recorded spike proves one necessary". It would also
have left this part's pure policies as decoration: noVNC does its own pointer scaling and key
handling in JavaScript, so `PointerMapping`/`KeysymMapping` would have had nothing to do, which
is exactly what the wiring-pin tests exist to prevent. The route taken instead: a **small
pure-Kotlin RFB client** (handshake, raw encoding, security None, loopback) that the policies
genuinely drive, host-testable byte for byte. The "native client" upgrade in the Deferred list
below therefore arrived early and without native code; what stays deferred is the heavier work
(ZRLE/Tight decoding, cursor pseudo-encoding, clipboard) until the K13 spike shows raw pixels
over loopback are too slow.

**Where (`app/src/main/java/com/codeci/ide/ui/gui/`):**
- `RfbWire.kt` — the wire format as pure functions over bytes: version strings, `SetPixelFormat`
  (32 bpp, little-endian, red at bit 16 so a pixel decodes straight to `ARGB_8888`),
  `SetEncodings` (raw), `FramebufferUpdateRequest`, `KeyEvent`, `PointerEvent`, `ServerInit` and
  rectangle-header parsing, raw-pixel decode with the alpha byte forced opaque. Clean-room from
  the public specification (`rfbproto/rfbproto`, "The RFB Protocol", §7.1–7.5; fetched 2026-12-30;
  confirmed there that a 3.8 server sends `SecurityResult` for the None type too).
- `Framebuffer.kt` — the client's copy of the screen (`IntArray`, one lock).
- `RfbClient.kt` — handshake (3.3/3.7/3.8, None only, a password-asking server is refused with
  a sentence), then the blocking read loop on one reader thread: FramebufferUpdate → raw
  rectangles painted, SetColourMapEntries skipped, Bell and ServerCutText reported, one update
  request outstanding, `onDisconnected` exactly once. `RfbTransport` is an interface so the host
  tests drive the real client with a scripted byte stream; `RfbSocketTransport` is the app's.
- `RfbEndpoint.kt` — `RfbBindPolicy`: loopback only, port = 5900 + display number.
- `PointerMapping.kt` — `DisplayScale.fit` (integer steps preferred at ≥ 85 % coverage, else a
  fractional fit; centred letterbox), `toFramebuffer` (null on a letterbox bar) and
  `clampToFramebuffer` (a drag stays on the edge), `PointerTracker` (first-pointer rule),
  `PointerButtons` (left/middle/right; a 500 ms hold is the right button).
- `KeysymMapping.kt` — Latin-1 printable → code point, everything else → X11's Unicode keysym
  block (Bengali letters included), control characters → Return/Tab/BackSpace/Escape, Android
  key codes → the special keys, `GuiImePolicy` (composing text sends nothing; committed text
  sends every key once).

**The Android edge:** `GuiDisplayViewModel` (one client per display, copies the framebuffer
into a `Bitmap` on the main thread with at most one copy queued) and `GuiDisplayScreen` (a
`Canvas` drawn at the fit; the gesture hovers on press, clicks on release, presses left when
the finger drags past the touch slop, presses right after the hold; a status pill; the
`GuiKeyView` IME surface; router-driven Back). `Screen.Gui` carries the title only — the port
comes from the activity-scoped run, never from a replayed route argument. **Bell and clipboard,
as built:** the client reports both, but the app ignores the Bell and only keeps the last
ServerCutText in a `StateFlow` — it is not written to the Android clipboard, and ClientCutText
(phone → remote paste) is not sent. Both stay in the Deferred list below until a device row asks
for them.

**Tests:** `RfbWireTest` 11 (byte-exact messages, parsers, decode in both byte orders, refusal
of an undecodable format, framebuffer clipping) · `RfbClientTest` 9 (a real 3.8 handshake
through `SecurityResult`, a 3.3 server, a password-asking server, failed results, an unknown
encoding, Bell/clipboard, pointer/key bytes on the wire, exactly-once disconnect) ·
`PointerMappingTest` 12 · `KeysymMappingTest` 8 · `GuiDisplayWiringTest` 7 ·
`BackHandlerWiringTest` +1. Pre-validated 117/0 with the other parts on the kotlinc/JRE harness.

**Exit condition — app side, met in code; the "renders a stream from a developer-supplied
server" row is a device row** (`DEVICE_ROUND.md` D1–D6; a desktop `Xvnc`/`vncserver` with
security None forwarded to the phone's loopback over `adb reverse` is the developer server).
