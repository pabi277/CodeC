# Phase 105 — Editor ⇄ terminal connection

**Status:** ✅ ACCEPTED on the device (owner, 2026-12-23: *"105 all pass"*) and ✅ MERGED to `main` via [PR #126](https://github.com/pabi277/CodeC/pull/126) (owner: *"Merge it"*, 2026-12-24).
**Owner command:** *"Ok you complete from 105 & 106 phase"*. Device rows for 105 and 106:
[`DEVICE_ROUND.md`](DEVICE_ROUND.md). **Owner rows:** *"a powerful terminal directly connected with editor
just like i want"* (2026-10-14) — the differentiator of the 103–108 series. Series roadmap:
[`PHASE103_108_ROADMAP.md`](../../../roadmaps/PHASE103_108_ROADMAP.md); research:
[`TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md`](../../../research/TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md)
§4. Depends on **103** (selection/copy paths) — closed 2026-12-23.

## Why this phase exists (evidence, verified 2026-12-23)

- **The parser exists; the tap does not.** `OutputLineParser.kt` already matches both diagnostic
  forms (`file:line:col: error: …` and the TCC `file:line: error: …`), and
  `OutputPanelView.kt:123` renders diagnostics as two rows — but grep finds no tap-to-source,
  `openAtLine`, or send-to-terminal anywhere in `app/`. The connection is a missing layer on a
  working parser, not a rebuild.
- **Selection now works.** Phase 103.1 closed the drag-handle selection and deleted the
  transcript-fallback copy; 105.2's "send selection" rides on that model instead of inventing a
  second one.
- **cwd is now truthful.** Phase 104.3 closed new-session cwd inheritance; 105.2's "terminal cwd
  follows the open project" composes with it instead of fighting it.

## Parts

| Part | Title | One-line shape |
|---|---|---|
| [105.1](PART_105_1_TAP_TO_SOURCE.md) | Tap `file:line` → editor | Pure span-detection policy on the existing parser; tap opens the editor at that line |
| [105.2](PART_105_2_SEND_TO_TERMINAL.md) | Send to terminal + cwd | Editor actions: send path, send selection as a command line; terminal cwd follows the open project |
| [105.3](PART_105_3_SELECT_URL_SHARE.md) | Select URL + share | Long-press menu gains Select-URL (Termux's dialog); Share transcript / Share selected text |

## Standing laws honoured

Pure Android-free policy + thin Compose wiring, wiring-pin tests (house §6); host tests are the
record, CI (`Build APK`) is the executor; **device pass required** (tap targets, cwd behaviour).
No new dependency, permission, DataStore key, or Settings control. **UI order law (owner,
2026-12-23): the reskin comes last** — this phase uses existing theme roles/tokens only; no
direction, glass, or motion redesign is smuggled in.

## Exit condition (the phase, not the parts)

On the owner's device: run a Python file that errors → tap the traceback line → the editor opens
at that exact line; send the open file's path to the terminal and the shell shows it; a long
command typed in the terminal follows the open project's directory. Then this README gains its
`## Implementation` record.

## Implementation

Commit `a49fa44d` (21 files under `app/`); Build APK ✅ green `51350962257`. Six new test files:
`DiagnosticSpanTest`, `TapToSourceWiringTest`, `SendToTerminalTest`, `SendToTerminalWiringTest`,
`UrlScanTest`, `SelectUrlWiringTest`. No new dependency, permission, DataStore key or setting. What was
decided on the way, and where the brief was changed, is in each part's *As built*.

**Exit condition:** met. The owner ran rows 1–16 on his phone and reported *"105 all pass"*.
