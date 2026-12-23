# Phase 106 — Packages tell the truth (app-only)

**Status:** 📋 PLANNED (brief only, 2026-12-23; no code written — implementation needs the
owner's "Start Phase 106"). **Owner rows:** *"the most used and working pkg will be great"* and
*"a powerful terminal directly connected with editor just like i want"* (2026-10-14). Series
roadmap: [`PHASE103_108_ROADMAP.md`](../../../roadmaps/PHASE103_108_ROADMAP.md); research:
[`TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md`](../../../research/TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md)
§6. This phase builds **nothing** — it is what makes Phase 108 chunks appear in the app the
moment they publish, with no app release per chunk.

## Why this phase exists (evidence, verified 2026-12-23)

- **The catalog is hardcoded.** `ModuleCatalog.kt` defines the cards in Kotlin (`GNU Binutils`
  :82, `CMake` :91, `GDB Debugger` :100). A card can exist for a package that is not published,
  and a published package has no card without a code change.
- **The source of truth already exists.** `properties.codec.sh` (`CODEC_REPOSITORY_PACKAGES`)
  lists the 33 published roots; the repository manifest is the published form of that list.
  106.1 makes the manifest the only author of cards.
- **The Node/npm lesson is on the device record.** Phase 20.1 established that `npm` needed
  `nodejs`+`npm` together; today the catalog has no notion of an install *set*, and a ✓ can
  show for a half-installed set.

## Parts

| Part | Title | One-line shape |
|---|---|---|
| [106.1](PART_106_1_MANIFEST_CATALOG.md) | Manifest-driven catalog | Cards generated from the repository manifest; no card for an unpublished package; subpackage names installable |
| [106.2](PART_106_2_INSTALL_SETS_PROBES.md) | Install sets + honest probes | Sets install together (Node = nodejs+npm); ✓ only when every probe in the set passes |

## Standing laws honoured

Pure policy + thin wiring, wiring-pin tests (house §6); host tests are the record, CI is the
executor; **device pass required** (install flows). No new dependency or permission. **UI order
law (owner, 2026-12-23): the reskin comes last** — this phase changes data flow and truth,
not visuals; existing tokens only.

## Exit condition (the phase, not the parts)

On the owner's device: every visible card installs; every ✓ is probe-backed; removing a package
from the manifest removes its card with no code change. Then this README gains its
`## Implementation` record.
