# CodeC UI Redesign — Documentation

> **Read first, in order:** [SESSION_RULES.md](SESSION_RULES.md) → [DOCUMENTATION_BRIEF.md](DOCUMENTATION_BRIEF.md)
> → [CONSISTENCY_LOCK.md](CONSISTENCY_LOCK.md). Then the Drive sources below.
>
> **Status (2026-12-23):** Documentation and images only. **No code written.**
> Phases 105–108 briefs live in [`../phases/`](../phases/); UI work is last /
> most time-consuming and starts only on an owner "Start Phase …" command.
> No design direction has been selected yet.

## The golden rule

Enhance, don't copy 100% and dump into the app. The **30 real screenshots are
the ground truth** for what exists (every screen, button, label, placement).
Generated mockups are *references* for direction — palette, shape, density,
motion feel — never pixel-truth, never production assets. If a mockup and a
real screenshot disagree, the screenshot wins.

## Source-of-truth hierarchy

| Priority | Source | Location |
|---|---|---|
| 1 | **30 real screenshots** (batches 1–2, 20 + 10) | Drive `CodeC - UI Screenshots` (`1HIMRmuhH3SJYRfbV_7dRry8a3aj9032i`) |
| 2 | `UI_RECREATION_SPEC.md` — all 30 pages, every button + function | Drive root (`10VynanborITOLdTP22azZoAyZU88SiS2`) |
| 3 | `CONSISTENCY_LOCK.md` — invariants for every concept | [this folder](CONSISTENCY_LOCK.md) |
| 4 | `IMAGE_AUDIT.md` — where the generator hallucinated + `_v2` fixes | [this folder](IMAGE_AUDIT.md) |
| 5 | `DESIGN_AND_MOTION.md` + `WHAT_TO_DO_NEXT.md` — motion + theme-token plan | Drive (`1Vu6jBTk0atgvHxZpQPkFfGF2XYFyRckv`, `1HomwdL5S6jElmrtTl0RiBUjxhY1neVki`) |
| 6 | Generated concepts — **references only** | Drive `redesign-concepts/17_design_directions` (`1h4dBf39L5oz9EeYBFGXM5odZwj43Ffvm`) |

## What is in this folder

| File | What it is |
|---|---|
| [SESSION_RULES.md](SESSION_RULES.md) | **Strict session rules** (email after every reply; thinking model first). Applies to all future sessions. |
| [DOCUMENTATION_BRIEF.md](DOCUMENTATION_BRIEF.md) | Consolidated brief: rule, hierarchy, 11 directions, continuity matrix, motion, issues, next steps. |
| [CONSISTENCY_LOCK.md](CONSISTENCY_LOCK.md) | Ground truth + prompt block + pre-upload checklist for every generated image. |
| [IMAGE_AUDIT.md](IMAGE_AUDIT.md) | Defect record for the generated concepts; all 10 worst regenerated as `_v2`. |

## Continuity — every screen × all 11 directions ✅

Each screen uses **identical real content** in every direction, under the
Consistency Lock, spot-checked 3 of 10 per batch. Drive subfolders under
`17_design_directions` (`1h4dBf39L5oz9EeYBFGXM5odZwj43Ffvm`):

| Screen | Drive subfolder | ID |
|---|---|---|
| Projects home | (keystone set) | — |
| Editor | `editor` | `1nbmhOnf_NFYa6sUq-BNXySywDU45hLJ1` |
| Settings | `settings` | `1Xl0c1y3bBruht9hVt21vOXCvoLTp8ICq` |
| Terminal | `terminal` | `1Rn6dMEkN7LFk7iitwRpKylQkO98R-lVz` |
| Packages | `packages` | `1majn2LBcLXPmptiyT3e8u-2Nwn93LcTH` |
| Onboarding | `onboarding` | `10f43csc-fl7f2DF9GmxSHmveZDQzc5sr` |
| AI helper | `ai_helper` | `1mBcS1p2DddelOZJqYXOH1wtdyE9fMvEz` |
| Repository | `repository` | `1mxoN979yiRNOORkdnTBQi2Y38yuZaIuR` |
| Project detail | `project_detail` | `1lUEVeNIkOLrm9hil_WnKJ8jIajGtMKHZ` |
| Drawer | `drawer` | `1L1buvRUe_hlBIdpxezxggvfzbq0Y-GGf` |
| Search | `search` | `1LvMnh9QFzVhspwWAc78Px7HdtbwHqzcr` |

Locked content per screen is tabled in [DOCUMENTATION_BRIEF.md](DOCUMENTATION_BRIEF.md) §4.

## The 11 design directions

Neon Glass (keystone) + A Paper Light, B Clay/Soft, C Terminal Mono,
D Midnight Navy, E Warm Amber, F Frosted Aurora, G Industrial,
H Neumorphic Dark, I Bold Duotone, J Monochrome Print — see the brief §3.

## Local working copy

`ui-screenshots/` in the repo root is a local, **git-ignored** working copy
of the same material (images are ~116 MB and live on Drive as source of
truth). Do not commit it. If it disappears, recover from Drive.

## Next step

Owner picks one of the 11 directions → implement as theme tokens first
(scheme + accent seed, `WHAT_TO_DO_NEXT.md` §4), then screen-by-screen
against `UI_RECREATION_SPEC.md`, mockups as visual references and real
screenshots as the check. Device-accept on a machine with the Android SDK.
