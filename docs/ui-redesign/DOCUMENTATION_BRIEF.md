# CodeC UI Redesign — Documentation Brief

> **Date:** 2026-12-23 · **Status:** Documentation only. No code written.
> This brief consolidates everything produced so far into one starting point
> for implementation. It does **not** replace the detailed documents — it
> points at them and states the rules they all share.

---

## 1. The golden rule: enhance, don't copy 100%

The generated images are **references, not production assets**. They are good
for *direction* — palette, shape, density, motion feel — but they must never
be dumped into the app as-is, and the app must never be pixel-copied from a
mockup.

- The **30 real screenshots are the ground truth** for what exists: every
  screen, every button, every label, every placement. If a mockup and a
  real screenshot disagree, the screenshot wins.
- The mockups are used to **enhance**: better hierarchy, calmer scale,
  consistent cards, smoother transitions — while preserving the real
  controls, their order, and their functions.
- Every enhancement is built **token-driven** in Compose (colors, radii,
  shadows, motion) so one direction switch restyles the whole app. No
  hard-coded colors per screen, no pasted image assets.

## 2. Source-of-truth hierarchy

| Priority | Source | Role |
|---|---|---|
| 1 | **30 real screenshots** (Drive `CodeC - UI Screenshots`) | What the app actually does. Wins every dispute. |
| 2 | `UI_RECREATION_SPEC.md` | All 30 pages recreated in text, every button + function, ✅ Verified / 🔶 Expected. |
| 3 | `CONSISTENCY_LOCK.md` | Invariants every concept must obey (nav, header, scale, real text only). |
| 4 | `IMAGE_AUDIT.md` | Where the generator hallucinated, and the `_v2` corrections. |
| 5 | `DESIGN_AND_MOTION.md` + `WHAT_TO_DO_NEXT.md` | Motion system + theme-token plan (§4). |
| 6 | **Generated concepts** (Drive `redesign-concepts/17_design_directions`) | Visual references only. Never source of truth for text. |

## 3. The 11 design directions

One locked set, applied identically to every screen. **None is selected
yet** — the owner picks one; the other ten remain as comparison material.

| Key | Direction | Character |
|---|---|---|
| — | **Neon Glass (keystone)** | Charcoal `#121216`, lime `#8dff4d`, aurora glow, glass cards, glowing hairlines, floating glass nav. |
| A | Paper Light | `#FAFAF8`, ink, deep green `#1F7A4D`; flat, hairlines, no glow. |
| B | Clay / Soft | `#EEF0F3`, violet `#6C5CE7`; dual soft shadows, 20–28 dp radii, pill buttons. |
| C | Terminal Mono | Pure black, `#33FF66`, monospace, square corners, no gradients. |
| D | Midnight Navy | `#0A1128`, cyan `#22D3EE`; frosted glass, blue glow. |
| E | Warm Amber | `#FBF6EF`, `#D97706`; warm shadows, gentle radii. |
| F | Frosted Aurora | Pastel mint/lavender/blush gradient, frosted glass, `#34C759`. |
| G | Industrial | `#1A1A1C`, `#FF6B35`; 8 dp corners, hard borders. |
| H | Neumorphic Dark | `#2E2E33`, lime `#A3E635`; dual shadows, no borders. |
| I | Bold Duotone | Black/white/electric blue `#2563EB`, square, thick borders, blue header band. |
| J | Monochrome Print | Black & white only, serif headings, hairline rules, editorial. |

## 4. Continuity — every screen, all 11 directions

Each screen uses **identical real content** in every direction, generated
under the Consistency Lock and spot-checked (3 of 10 per batch). Drive:
`redesign-concepts/17_design_directions` (`1h4dBf39L5oz9EeYBFGXM5odZwj43Ffvm`).

| Screen | Drive subfolder | Locked real content |
|---|---|---|
| Projects home | (keystone set) | Real project cards; Editor highlighted (Projects lives inside the Editor tab). |
| Editor | `editor` | Open file, top rail Run/Files/Search/Source control/AI, keys row. |
| Settings | `settings` | 12 / 5 / 5 / 4 / 5 / 19 / 3 chevron rows; GitHub "Not connected"; App Theme Auto/Light/Dark. |
| Terminal | `terminal` | "Terminal", "Session 1" pill, `codec@device:~$`, extra-keys ESC/TAB/CTRL/ALT / − \| ↑ ↓. |
| Packages | `packages` | GNU Binutils, CMake, GDB Debugger — AVAILABLE pills, `pkg install -y …` boxes, INSTALL. |
| Onboarding | `onboarding` | Story 1: 5 progress segments, Skip, pause timer 0:08, `main.c` demo, Back/Next. **No bottom nav.** |
| AI helper | `ai_helper` | Provider (manual selection): Google Gemini selected, NVIDIA Build "dev/test only"; masked key, Save key, "Encrypted on this phone (Android Keystore), never backed up."; model `gemini-3-flash-preview`. |
| Repository | `repository` | Header "Repository"; **one card only**: "Git is not installed" + outlined INSTALL GIT. |
| Project detail | `project_detail` | Back, `demo_flask` / "Python server", ⋮; exactly `.codec`, `app.py`, `index.html`, `README.md`. |
| Drawer | `drawer` | "Navigation" 3×2 grid: Projects, Editor, Settings / Terminal, Packages, empty cell; "Recent": `demo_flask` · "6 minutes ago". |
| Search | `search` | "Search" + `.*` / `Aa` / `Ab\|` / `⌫`; `demo_flask · saved files`; "Find Text"; "Results" — **blank empty state**. |

## 5. Consistency Lock (invariants)

- Bottom nav is **always exactly four tabs**: Editor, Terminal, Packages,
  Settings. Highlight only where the real app does (e.g. Editor on
  Projects / Project detail / Drawer / Search; none on AI helper /
  Repository; none at all on Onboarding).
- Header always at top, nav always at bottom. No invented tab bars,
  controls, projects, or brands. App name is always **CodeC**.
- **Real text only** — no hallucinated labels. Known generator traps:
  "Encrpted" (now spelled "Encrypted" everywhere), invented cards, the
  Repository screen pushed down the page, tab bars above the header.
- Restrained scale: moderate headlines, compact buttons. No oversized
  front/headline treatment.

## 6. Motion (enhance, don't invent behaviour)

From `DESIGN_AND_MOTION.md`, wired to existing APIs (`CodecMotion.kt`):

- Panels/sheets slide; tab underline and nav indicator glide; tour
  progress segments fill progressively. No sliding nav indicator is
  *observed* in captures — it is a proposal, not a fact.
- Glass is **faked** with translucent surfaces + hairline borders (the
  codebase has no blur). ~85–90% of the mockups' look is reproducible;
  ~70% needs no new logic.
- Needs real logic (not UI-only): background Git install + notification,
  AI Test connection, Undo snackbar. Flagged in the brief review.
- The terminal `libandroid-support.so` crash is a native runtime bug,
  not a UI issue — tracked separately.

## 7. Known issues to fix during implementation

The 17 cross-cutting issues in `UI_RECREATION_SPEC.md` §6, including:
permission prompt interrupting Tour Story 1; inconsistent Delete danger
styling; duplicate "+ Create" chip + FAB; placeholder-as-label fields;
no match counter in Find & Replace; unlabeled icons; blank Search empty
state; Repository install trapping the user ("stay here"); and the
unexplained green breadcrumb second line on Project detail. Fix or
consciously keep each — do not let mockups silently decide.

## 8. Where this sits in the roadmap

- Phases 103–104 are ✅ closed / device-accepted on main.
- Phases 105–108 briefs are written (`docs/phases/`), docs only, and
  **UI work is last / most time-consuming**; package chunks are fast,
  repetitive motion. No implementation starts without an owner
  "Start Phase …" command; Phase 108 additionally needs 103–107 merged.
- The theme-in-settings idea is documentation only (`WHAT_TO_DO_NEXT.md`
  §4): token-driven Material 3 scheme + contrast-correcting accent
  engine, zero new dependencies. All theme code was reverted by order.

## 9. Next step

1. Owner picks **one** of the 11 directions.
2. Implement it as theme tokens first (scheme + accent seed), then
   screen-by-screen against `UI_RECREATION_SPEC.md`, using the matching
   mockups as visual references and the real screenshots as the check.
3. Device-accept on a machine with the Android SDK (this sandbox has
   none — nothing here has been compiled or tested).
