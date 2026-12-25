# Phase 108 — The curated package program (built LAST)

**Status:** 📋 PLANNED (brief only, 2026-12-23; no code, no package builds authorized — entry
gate: **103–107 merged AND an owner command** "start packages" or per-chunk). **Owner rows:**
*"create phases plan with all new pkgs but the pkg build will be after everything ends in other
phases … write all ~150 pkgs name that are most used and useful"* and *"the most used and
working pkg will be great"* (2026-10-14). Series roadmap:
[`PHASE103_108_ROADMAP.md`](../../../roadmaps/PHASE103_108_ROADMAP.md); research:
[`TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md`](../../../research/TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md)
§6. Depends on **103–107 merged**.

## Why this phase exists (evidence, verified 2026-12-23)

- **The program is value-first and chunked.** 33 roots are already published
  (`properties.codec.sh` `CODEC_REPOSITORY_PACKAGES`); 126 more are planned = **159 named
  roots** (roadmap). One 6-hour CI leg cannot build them all (Phase 20.1: dispatches killed at
  the 360-minute ceiling; libllvm is the long pole), so 108 is 15 small chunks, each its own
  dispatch and device smoke round.
- **Cards follow automatically.** Phase 106 makes the manifest the only author of Packages-tab
  cards, so a chunk appears in the app the moment it publishes — no app release per chunk.
- **Census status (honest).** The roadmap table names **K1–K3**; K4–K15 roots are **not
  written yet** — the roadmap file ends mid-K3 row. Their parts below are motion templates
  marked `census pending`; the census (names verified at pinned ref `1bbe6690`) is written at
  each chunk's dispatch, per the roadmap's per-chunk re-measure rule.

## The fast motion (owner, 2026-12-23: most time-consuming work goes fast like new packages)

Every chunk repeats **one** proven motion, in order: (1) add roots + one
`CODEC_REPOSITORY_GROUP_<NAME>` in `properties.codec.sh` → (2) recipe-override/security review
→ (3) one CI dispatch (2 arch legs, target ≪ 6 h/arch) → (4) publish → (5) **device smoke
round** (every root's binary runs). Bootstrap archives stay byte-identical (repository-only
law). Per-chunk exit: `pkg install <roots>` on device + smoke tests pass; a red chunk is fixed
for-cause, never papered over. **UI order law: the UI reskin is the last phase of all** — it
comes after 108, because it is the most time-consuming work; 108 itself touches no app UI.

## Parts (one per chunk)

| Part | Chunk | Roots | Status |
|---|---|---|---|
| [108.1](PART_108_1_K1_SHELL_CORE.md) | K1 shell-core | 14 | named |
| [108.2](PART_108_2_K2_FILES_TEXT_SEARCH.md) | K2 files·text·search | 14 | named |
| [108.3](PART_108_3_K3_NETWORK_SSH.md) | K3 network·ssh | 14 | named |
| [108.4](PART_108_4_K4_CENSUS_PENDING.md) … [108.15](PART_108_15_K15_CENSUS_PENDING.md) | K4–K15 | — | census pending |

## pandas: approved by the owner for right after 105 + 106 are merged, ahead of 107

His answer to that question, 2026-12-23: *"Yes you do"*. The approval covers this package only.

**Started 2026-12-24, right after the 105 + 106 merge (PR #126). Brief and decided route:
[PANDAS_WHEEL.md](PANDAS_WHEEL.md).**

**`pandas`, and `numpy` under it.** `pip install pandas` cannot work on the phone today: there is no
ready-made Android build for Python 3.14, so pip compiles pandas, then numpy, then `ninja`, then `cmake`.
Read on 2026-12-23:

- PyPI has Android wheels for Python 3.14 of **numpy 2.6.0rc1 only**. pandas, matplotlib, pillow, scipy,
  scikit-learn, lxml, cryptography, cffi, pyyaml and psutil have none.
- **Those wheels load in CodeC.** The owner's arm64 phone installed `numpy==2.6.0rc1` with pip and ran it
  (`2.6.0rc1 10`), so CodeC's Python takes standard Android wheels and needs no numpy package of its own.
- `packages/python-numpy` exists at the pinned ref (2.4.4, needs `libopenblas`). There is **no** pandas
  recipe there. Two ways: write one, or build a pandas wheel with `cibuildwheel` against the official
  numpy wheel. The second one follows upstream; decide it in the chunk's brief.
- **The wheel route is now the recommended one.** `pandas-dev/pandas#63405` built Android wheels of the 2.3
  line with `cibuildwheel` (closed unmerged in May 2026: the maintainers lean against supporting Android, so
  do not wait for them). What it needed has been merged since: `cibuildwheel#2695`, `meson-python#824`,
  `numpy#30412`. Its author saw smoke tests pass and some full-suite failures. pandas 3.1.2 is not tried.

## Standing laws honoured

Repository-only: bootstrap archives byte-identical; no app release per chunk. Per-chunk owner
command required. Heavies isolated so no leg nears the 6-hour ceiling; per-chunk re-measure of
estimates is part of each part's record. **Device smoke round required** for every chunk.

## Exit condition (the phase)

All 15 chunks published and smoke-green on the owner's device, with the Packages tab showing
only manifest-backed, probe-verified cards. Then this README gains its `## Implementation`
record and the series hands over to the UI reskin phase.
