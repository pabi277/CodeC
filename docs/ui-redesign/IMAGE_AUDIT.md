# Image Audit — Generated Concepts vs. Real Life (CodeC)

> **Purpose:** Every AI-generated mockup in `redesign-concepts/` looks good at first glance, but
> most contain structural errors: wrong app name, invented navigation, invented data, controls in
> the wrong place, typos. This file is the correction record. **Ground truth = the 30 real
> screenshots + `UI_RECREATION_SPEC.md`.** The fix standard is `CONSISTENCY_LOCK.md`.
> No code is involved — documentation and image regeneration only.
>
> Verdicts: **KEEP** = faithful, usable. **FIX** = right screen, specific defects listed.
> **REGENERATE** = too many defects (wrong brand / wrong nav / invented data); a `_v2` version
> was generated with the Consistency Lock. 17 images were visually inspected for this audit;
> the remaining 23 are marked "generation-notes review" and inherit the pattern defects below.

---

## A. Recurring defect patterns (found in almost every image)

1. **Invented bottom navigation.** The real app has exactly one bottom nav, always in this order:
   **Editor · Terminal · Packages · Settings**. The generator invented other sets:
   `Home / Projects / Terminal / Settings` (settings, onboarding), `Home / Packages / Terminal /
   Learn / Profile` (packages), `Editor / Terminal / Projects / Community / Settings`
   (repository_installing), `Editor / Terminal / Projects / Settings` (AI helper, git commit),
   `Editor / Repository / Terminal / Settings` (repository_idle), `Editor / Projects /
   Packages / Settings` (new_project_dialog). `Repository`, `Projects`, `Home`, `Learn`,
   `Profile`, `Community` are **not** bottom-nav tabs.
2. **Wrong app name.** `DevStudio` (new_project_dialog), `CodeFlow` (git_commit_dialog).
   The app is only ever **CodeC**. Invented header taglines: "DEVELOP ANYWHERE", "BUILD > LEARN >
   CREATE", "Build. Learn. Ship.", "Code. Debug. Learn. Faster.", "Build Explore Automate".
3. **Invented data.** Projects that do not exist: `django-feed`, `Portfolio`, `DataViz`,
   `Automation`, `MyProject` (`/storage/emulated/0/MyProject`). Real projects are only
   **demo_flask** and **codec-arcade**. File sizes, "Updated …" times, descriptions, and the
   `octocat` placeholder are invented and **differ between versions** (codec-arcade: 18 files in
   the keystone, 12 files in the light variant).
4. **Invented controls.** Top tab bars `Run / Files / Search / Branch / AI` (repository_installing,
   ai_helper); search fields + filter chips on Packages; "Open Packages instead"; "Details &
   quotas"; full-width "New session" button in Terminal; `Files / Folders / Recents` chips in the
   file panel; category chips `All / Web / Python / Other` on Projects.
5. **Controls in the wrong place.** Find bar merged into the RUN bar in the editor (real: Find
   slides down from the top, under the tab row; RUN is its own control); context menu drawn as a
   large centered card instead of anchored to the tapped row; bottom nav drawn on tour story 1
   (real: tours are full-screen, no bottom nav); Settings subpages highlight the wrong nav tab.
6. **Oversized headlines** (the earlier complaint): onboarding "A coding studio in your pocket."
   is huge; Packages/Settings headlines oversized. Restrained scale is the rule.
7. **Typos / hallucinated text.** `Encrpted` (ai_helper). Any text the generator "writes" must be
   checked against the spec — it invents freely.
8. **Missing real controls.** Pause-timer control missing from tour story 1; pin icons missing
   from `packages_installing`; the 12 Editor Settings items reduced to 5; Storage / About /
   Feedback rows missing from the Settings mockup (acceptable only as "scrolled off", but the
   mockup presents itself as complete).

---

## B. Per-image findings

### Keystone lane

| File | Verdict | Defects (vs. real screenshots) |
|---|---|---|
| `01_projects_home/projects_home_keystone.png` | REGENERATE | Project `django-feed` invented (real: `demo_flask`); codec-arcade "18 files · 2 hours ago" inconsistent with light variant (12 files); nav order correct. |
| `02_onboarding/onboarding_story_1.png` | REGENERATE | Bottom nav present (real: none on tours); invented nav `Home/Learn/Projects/Profile`; headline oversized; invented copy/chips; no Pause-timer control; demo card itself is good. |
| `03_editor/editor.png` | REGENERATE | RUN bar and Find bar merged ("0 matches" + chevrons inside the RUN bar); keys row includes a stray `0` key; code content invented ("My Website"). Nav order correct. |
| `04_files_panel/files_panel_sheet.png` | FIX (generation-notes) | Not re-inspected; apply Lock: file list for `codec-arcade`, sheet from bottom, no invented chips. |
| `05_terminal/terminal_error_state.png` | FIX (generation-notes) | Friendly error + Retry is the planned fix — keep; verify extra-keys row above nav, session header on top. |
| `06_settings/settings.png` | REGENERATE | Bottom nav wrong (`Home/Projects/Terminal/Settings`); GitHub form expanded with invented `octocat` placeholder; Storage/About/Feedback absent. Content counts (12/5/5/4) are correct — preserve them. |
| `07_packages/packages.png` | REGENERATE | Bottom nav wrong (5 tabs incl. `Learn/Profile`); invented header bar + search + category chips. Card content (AVAILABLE, Pin, `pkg install` box, INSTALL) is excellent — preserve. |
| `08_ai_helper/ai_helper.png` | REGENERATE | Bottom nav wrong (`Projects` instead of `Packages`); invented top tab bar `Run/Files/Search/Branch/AI`; typo `Encrpted`; invented subtitle. Provider/model/key content is faithful — preserve. |
| `09_repository/repository_installing.png` | REGENERATE | Bottom nav wrong (5 tabs, `Community`); invented top tab bar; invented header `BUILD > LEARN > CREATE`; "Open Packages instead" invented. Installing card ("Installing git... · 2s", 60%) is faithful. |
| `10_onboarding_stories/story_2–5.png` | FIX (generation-notes) | Apply Lock: no bottom nav, progress segments on top, Next/Back bottom, Skip top, privacy checkbox only on story 5. |
| `11_project_detail/project_detail_demo_flask.png` | FIX (generation-notes) | Must show real data: green `demo_flask / app.py` breadcrumb, `.codec`, `app.py 2.1 KB`, `index.html 607 B`, `README.md 634 B`. |
| `12_navigation_drawer/navigation_drawer.png` | FIX (generation-notes) | NAVIGATION grid must be `Projects / Editor / Settings / Terminal / Packages`; RECENT only `demo_flask`, `codec-arcade`. |
| `13_search_and_find/search_panel.png` | FIX (generation-notes) | Search panel + Find/Replace bar: match counter, Aa / `\b` / `.*` toggles, bar slides from top under tabs. |
| `13_search_and_find/find_replace_bar.png` | FIX (generation-notes) | Same as above; bar position is the critical point. |
| `14_menus_and_dialogs/editor_overflow_grouped.png` | FIX (generation-notes) | 17 items grouped Edit/File/Actions/Run/Share — verify grouping; menu anchored top-right. |
| `14_menus_and_dialogs/new_file_dialog.png` | FIX (generation-notes) | Dialog centered; verify it is a dialog over the editor, not a sheet. |
| `14_menus_and_dialogs/file_context_menu.png` | REGENERATE | Menu is a large centered card covering the list (real: anchored to the tapped row); invented project `MyProject` + path; invented `Files/Folders/Recents` chips; invented file sizes. Items Open/Open in Editor/Rename/Duplicate/Move/Copy Path/Share/Delete are correct. |
| `14_menus_and_dialogs/new_project_dialog.png` | REGENERATE | App rebranded **DevStudio**; invented projects Portfolio/DataViz/Automation; chips `All/Web/Python/Other` + `Recent` dropdown wrong; bottom nav `Projects` invented, `Terminal` missing. Dialog itself (name field, Empty/Python Flask/Web templates, Cancel/Create) is the right shape. |
| `15_settings_subpage/editor_settings_subpage.png` | REGENERATE | Active nav tab is **Editor** (real: Settings); invented group headings and subtitle; only 5 of the real 12 Editor Settings items. |
| `15_settings_subpage/terminal_settings_subpage.png` | REGENERATE | Active nav tab is **Terminal** (real: Settings); real Terminal settings count is 4, image shows 5 + Reset. |
| `16_light_theme/projects_home_light.png` | KEEP | Most faithful image in the set: real projects, resume banner, chips All/Recent/+ Create, nav correct. Only defect: invented card descriptions ("A lightweight Flask project"). |
| `05_terminal/terminal_idle.png` | FIX | Invented tagline "Build Explore Automate"; full-width "New session" button invented (session control belongs in the header). Prompt, extra-keys row, nav all correct. |
| `07_packages/packages_installing.png` | FIX | Nav correct. Defects: invented subtitle, invented search + filter button (enhancement, not real), missing pin icons. Installing state itself ("62%", "Installing... · 4s") is faithful. |
| `09_repository/repository_idle.png` | REGENERATE | Bottom nav invented (`Editor/Repository/Terminal/Settings`); invented second card "No repository detected"; invented subtitle. "Git is not installed" + INSTALL GIT is faithful. |
| `09_repository/git_commit_dialog.png` | REGENERATE | App rebranded **CodeFlow**; invented file tree behind the sheet; active nav tab is Editor. Sheet structure (message, file checklist, Cancel/Commit) is correct and in the right place. |
| `08_ai_helper/ai_helper_chat.png` | FIX | Chat is a **new feature** (real app is config-only) — allowed as enhancement if labeled, but active nav tab is Editor and "Code. Debug. Learn. Faster." is invented. |

### Design directions (17_design_directions/)

All 10 were generated from one content prompt (resume banner, All/Recent/+ Create chips,
`demo_flask` + `codec-arcade`, FAB, bottom nav) and viewed at generation time. They are the most
consistent set, but each must still be checked against the Lock before use: (a) nav order
Editor · Terminal · Packages · Settings; (b) no invented descriptions or taglines; (c) headline
scale restrained. Directions themselves: A Paper Light, B Clay/Soft, C Terminal Mono,
D Midnight Navy, E Warm Amber, F Frosted Aurora, G Industrial, H Neumorphic Dark,
I Bold Duotone, J Monochrome Print. No direction has been selected yet.

---

## C. What "fixed" means here

- **REGENERATE** images were re-generated as `*_v2.png` in the same folders, using the
  Consistency Lock prompt block, keeping the good parts (card content, installing states,
  dialog shapes) and removing the defects above.
- **FIX** images keep their file but the corrected spec in this document (and the Lock) is what the
  next regeneration must follow; do not use them as ground truth for text.
- **KEEP** images may be referenced as-is.
- Enhancements (Packages search, AI chat, background Git install, Settings search, App Theme
  code preview) are **not errors** — they are new features. They are flagged so they are never
  mistaken for "what the real app does today". Real behavior stays in `UI_RECREATION_SPEC.md`.
