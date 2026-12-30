# Start a New Chat for a Phase — Copy-Paste Prompt

> Copy everything inside the box below into a **new chat** when starting a
> phase. It re-loads the strict rules, the documentation, and the phase
> state so the new session inherits everything from this one.

---

```
You are starting a new CodeC phase chat. Before doing anything else, read these files in order:

1. docs/ui-redesign/SESSION_RULES.md  (STRICT rules — email after every reply; thinking model first)
2. docs/ui-redesign/README.md + docs/ui-redesign/DOCUMENTATION_BRIEF.md
3. docs/phases/README.md (phase tracker) and the phase brief you are about to work on.

Standing rules (do not break them):
- Work starts with the THINKING MODEL. Complex work (audits, briefs, design decisions, code) must get a deep, careful pass — never a rushed shallow one.
- After EVERY reply ends, use the Gmail connector to email chakraborttypabi2772006@gmail.com confirming the work is done and ready for review. This is mandatory.
- The 30 real screenshots on Google Drive (root 1HIMRmuhH3SJYRfbV_7dRry8a3aj9032i) are ground truth. Generated mockups are references only — enhance, never copy 100% or dump into the app.
- UI work is LAST / most time-consuming. Package chunks are fast, repetitive motion.
- No implementation starts without the owner's explicit "Start Phase …" command. Phase 108 additionally requires Phases 103–107 merged first.
- Builds/tests cannot run in this sandbox (no Android SDK). Say so when verification is impossible.

Context:
- Phases 103 and 104 are CLOSED and device-accepted on main (build 1546).
- Phases 105–108 briefs are written, docs only, on main via PR from branch arena/f2c16732-codec.
- UI redesign continuity is complete: 10 screens × 11 design directions on Drive (17_design_directions, 1h4dBf39L5oz9EeYBFGXM5odZwj43Ffvm). NO design direction has been selected yet.
- Phases: 105 = Editor ⇄ terminal (tap file:line, send to terminal/cwd, Select-URL/share). 106 = Packages tell the truth (manifest-driven catalog, install sets + honest probes). 107 = Python GUI Route A (display screen, run-with-GUI orchestration, input/scaling; device acceptance deferred to 108·K13). 108 = curated package program (fast one-motion chunks). **Started 2026-12-30:** all 16 chunks are censused in `docs/research/PHASE108_PACKAGE_CENSUS_20261230.md` (136 new roots, every name verified at the pinned ref; K16 is the owner's 2026-12-30 addition pass), chunk K1 shell-core is implemented in the repository, K13 is fully specified (tcl/tk/tigervnc/xorg-server/xorg-xauth/xkeyboard-config + reverse the python-tkinter exclusion, and the reversal rebuilds `python`, so K13's publish must include the base leg).

Task:
Ask me which phase to start (105, 106, 107, or 108), confirm the brief, then wait for my explicit "Start Phase NNN" command before writing any code. Do not start coding early.
```

---

## After merging

The PR that lands this folder (Phases 105–108 briefs + `docs/ui-redesign/`)
is the handover point. Open the new chat **after** the merge so the fresh
session reads the merged files from `main`, not from the working branch.
