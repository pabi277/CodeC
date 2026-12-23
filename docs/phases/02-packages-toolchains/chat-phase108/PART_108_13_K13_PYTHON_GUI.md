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

## Deferred / rejected with reasons

- **No app-side work in this part.** The viewer and orchestration already exist (Phase 107).
