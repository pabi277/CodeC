# Consistency Lock — Real-Life Ground Truth for Every Generated Image

> Every mockup in this folder must follow **real life** (the 30 screenshots /
> `UI_RECREATION_SPEC.md`) and only then add visual enhancement. If an image contradicts
> this file, the image is wrong — not this file. No code is involved; this is a prompt and
> review standard for image generation.
>
> How to use: prepend the prompt block in §3 to every generation prompt, and run §4 as a
> checklist before uploading. Defects already found in the current set are recorded in
> `IMAGE_AUDIT.md`.

---

## 1. Ground truth (never invent)

- **Brand:** the app is only ever **CodeC**. No DevStudio, CodeFlow, or other names. No invented
  header taglines ("DEVELOP ANYWHERE", "BUILD > LEARN > CREATE", etc.).
- **Projects that exist:** `demo_flask` (Python server) and `codec-arcade` (Web). Nothing else.
- **demo_flask contents (project detail):** `.codec`, `app.py` 2.1 KB, `index.html` 607 B,
  `README.md` 634 B. Breadcrumb: `demo_flask / app.py`.
- **Resume banner:** "Pick up where you left off", path `codec-arcade/index.html`, button **Continue**.
- **Bottom nav (every main screen):** exactly **Editor · Terminal · Packages · Settings**, left to
  right, in that order. Repository, Projects, Home, Learn, Profile, Community are **never**
  bottom-nav tabs. The active tab matches the current screen; Settings subpages highlight
  **Settings** (never Editor or Terminal).
- **Editor:** header on top (drawer icon, file name, search, run). Tab row directly under the
  header: `index.html` (active, unsaved dot) + `README.md`. Code fills the middle. Snippet keys
  row directly above the bottom nav. Find/Replace bar slides down **from the top, under the tab
  row** — never merged into a RUN bar. Overflow menu anchored top-right.
- **File panel:** file list for `codec-arcade`. Context menu **anchored to the tapped row**, not a
  centered card. Items: Open, Open in Editor, Rename, Duplicate, Move, Copy Path, Share, Delete
  (red).
- **Settings (full scroll, one unified row pattern):** Editor Settings (12), CodeC Keys (5),
  Compiler (5), Terminal (4), Terminal Extra-Keys & Shortcuts, Package Repository & Trust,
  GitHub Account (not connected), Appearance, Storage (5), About (19), Feedback & Support (3).
  App Theme: Auto (follow system) / Light / Dark.
- **Packages:** GNU Binutils, CMake, GDB Debugger. Status pills AVAILABLE, pin icons on cards,
  `$ pkg install …` command boxes with copy, INSTALL buttons. Installing state: progress bar,
  "Installing... · Ns", "Running in the background — stay here". (Search/chips = enhancement.)
- **AI helper (real screen is config, not chat):** title "AI helper · Google Gemini". Provider
  manual selection: **Google Gemini selected**, NVIDIA Build "dev/test only". Gemini API key field
  (masked, eye icon), model `gemini-3-flash-preview`, "Get a key in Google AI Studio".
  No typos — "Encrypted", never "Encrpted".
- **Terminal:** session header on top (e.g. "Session 1"), terminal fills the middle, extra-keys
  row directly above the bottom nav (ESC, TAB, CTRL, ALT, /, -, |, ↑, ↓). Error state:
  friendly "Terminal failed to start" + Retry (replaces the raw `libandroid-support.so` error).
- **Repository:** idle = "Git is not installed" + outlined INSTALL GIT. Installing = INSTALLING
  pill, "Installing git... · 2s", progress bar, "Running in the background — stay here".
  Repository is reached from the drawer/editor context — it has no bottom-nav tab and no
  `Run / Files / Search / Branch / AI` top tab bar.
- **Onboarding (5 stories):** full-screen, **no bottom nav**. Progress segments on top, Skip top,
  content vertically centered, Next/Back at the bottom, Pause-timer control, auto-advance timer.
  Story 5 adds the privacy consent checkbox. Story 1 never shows the notification-permission
  dialog (that is deferred).
- **Navigation drawer:** NAVIGATION grid = Projects, Editor, Settings, Terminal, Packages.
  RECENT = `demo_flask`, `codec-arcade` only.
- **Positions that must never move:** header → top. Bottom nav → bottom. FAB → bottom-right,
  above the nav. Dialogs → centered over a dimmed screen. Sheets (commit, files) → slide up from
  the bottom. Menus → anchored to the control that opened them.

## 2. Fixed visual rules

- **Scale:** moderate headlines, compact buttons. No hero-sized text on any screen.
- **One style per image set.** Changing the direction changes colors, radius, shadow, and type —
  never layout, data, or navigation.
- **Text is copied, not invented.** Every label, size, and description must come from §1 or
  `UI_RECREATION_SPEC.md`. Placeholder code ("My Website") is allowed only where the real file
  contents are unknown, and must be marked as placeholder.
- **Enhancements are allowed but must be visible as enhancements** (search on Packages, AI chat,
  background install notice): keep them in the right position and never let them displace a real
  control.

## 3. Prompt block — prepend to EVERY generation

```
CODEC CONSISTENCY LOCK (follow exactly): The app name is "CodeC" only — never any other name,
no invented taglines. Bottom navigation is ALWAYS exactly four tabs, left to right:
Editor, Terminal, Packages, Settings — never add, remove, rename, or reorder them, and highlight
the tab of the current screen (Settings subpages highlight Settings). Header always at the top,
bottom navigation always at the bottom. Only real data: projects "demo_flask" and "codec-arcade",
no invented projects, file sizes, paths, or descriptions. No top tab bars, no invented chips,
search fields, or buttons. Place controls exactly where real life puts them: tabs under the
header, code filling the middle, keys row above the bottom nav, find bar under the tab row,
FAB bottom-right above the nav, dialogs centered, sheets from the bottom, menus anchored to the
tapped row. Restrained scale: moderate headline, compact buttons, no hero text. Spelling must be
perfect — check every word.
```

## 4. Pre-upload checklist

- [ ] App name is CodeC everywhere? No other brand, no tagline?
- [ ] Bottom nav = Editor · Terminal · Packages · Settings, correct active tab? (Tour = no nav.)
- [ ] Only demo_flask / codec-arcade; sizes and paths match §1?
- [ ] Every control in its real position (header top, nav bottom, keys above nav, find under tabs)?
- [ ] No invented controls (search/chips/tab bars) unless marked as enhancement?
- [ ] No typos, no invented marketing copy, no oversized headline?
- [ ] Compared against `UI_RECREATION_SPEC.md` for this page?
