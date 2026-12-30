# CodeC Phase 108.13 — K13 Python GUI (tkinter / turtle / IDLE)

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** L · **Gate:** 103–107 merged + owner command
> **Roots:** `python-tkinter` (subpackage of `python`) — census for the full K13 set pending;
> the tkinter reversal below is the chunk's defining work.

## First move: evidence, not code

- Research §2 (2026-10-14): `apply-recipe-overrides.sh` excludes the `python-tkinter`
  subpackage; `properties.codec.sh` records the reason ("tk would pull the whole X11
  closure; CodeC has no X11 use for Tkinter"). At pinned ref `1bbe6690`,
  `packages/python/python-tkinter.subpackage.sh` ships `lib/python3.x/tkinter/`,
  `lib-dynload/_tkinter.*.so`, **`turtle.py`**, `turtledemo`, and `idlelib`.
- Phase 107.2's run-with-GUI orchestration and 107.1's display screen are built and waiting
  for exactly this chunk; 107's device acceptance (tkinter hello-world, turtle demo, IDLE)
  is a deferred row executed here.

## The motion

Reverse the exclusion in `apply-recipe-overrides.sh` (with the X11-closure consequence
accepted deliberately, per Route A) → add roots + `CODEC_REPOSITORY_GROUP_K13_PYTHON_GUI`
→ override review → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish → device
smoke round.

## Exit condition

`pkg install` of the K13 roots succeeds on device; smoke: tkinter hello-world renders in
`GuiDisplay`, turtle demo draws, IDLE starts. This executes Phase 107's deferred acceptance
rows — all three pass or the chunk is fixed for-cause.

## Tests (plan)

Per-root smoke script; the three GUI acceptance rows from Phase 107 recorded here as the
chunk's device record. CI leg green for both architectures.

## Handed over by Phase 107 (2026-12-30) — what this chunk must settle

- **The root census is this chunk's first move.** Named so far: `python-tkinter`. The app
  launches **`Xvnc` by name** (`GuiLaunchPolicy.XVNC_BINARY`) and offers GUI mode only when
  `$PREFIX/bin/Xvnc` and `$PREFIX/lib/python3.x/lib-dynload/_tkinter*` exist
  (`GuiReadinessProbe`), so K13 **must also publish a TigerVNC/Xvnc root** (or the probe's
  binary name is changed to the root K13 picks — one line, recorded either way).
- **Where the K13 `Xvnc` puts its socket and lock decides one listing.** The display-number
  discovery reads `$TMPDIR` (or `$PREFIX/tmp`) and its `.X11-unix`; an X server's socket
  directory is fixed by its build. Confirm on the first device boot; a one-line change if wrong.
- **X11 closure accepted deliberately** (Route A): reversing the exclusion pulls Tk's X
  dependencies; that is the recorded reason the exclusion existed and the reason it now goes.
- **Owner's order (2026-12-30):** complete 108 first, then test — Phase 107's twelve device rows
  ([`DEVICE_ROUND.md`](../../07-platform-capabilities/chat-phase107/DEVICE_ROUND.md)) run in
  one sitting once this chunk's packages are on the phone; the three GUI rows are recorded here
  as the chunk's device record.

## Deferred / rejected with reasons

- **No app-side work in this part.** The viewer and orchestration already exist (Phase 107).
