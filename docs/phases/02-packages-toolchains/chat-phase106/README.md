# Phase 106 — Packages tell the truth (app-only)

**Status:** ✅ DEVICE-ACCEPTED (2026-12-23, CSS/JSON rows 30–32 on 2026-12-24) and ✅ MERGED to `main` via [PR #126](https://github.com/pabi277/CodeC/pull/126) (owner: *"Merge it"*, 2026-12-24).
**Owner command:** *"Ok you complete from 105 & 106 phase"*. Device rows:
[`DEVICE_ROUND.md`](../../05-run-output-preview/chat-phase105/DEVICE_ROUND.md), section 2. **Owner rows:** *"the most used and working pkg will be great"* and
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

## Implementation

Commits `34af98be` (the phase), `585bff90` (Libtool), `67c21a2a` (validator), `6bea1e0c` (nesting limit).
Build APK ✅ green `51358933674` on `6bea1e0c`; package repository tests ✅ green `51358172814` on `67c21a2a`.

Pure: `RepositoryManifest`, `ManifestCatalog`, `InstallSet`, `PackageTruth`, `PackagesState`. Wiring:
`PackagesViewModel` (belongs to the activity, because INSTALL sends the user to the Terminal) and
`ModulesScreen`. Repository side: `package_display.py`, used by the generator and the validator. Tests:
`ManifestCatalogTest`, `ManifestCatalogWiringTest`, `InstallSetTest`, `InstallSetWiringTest`,
`test_package_display.py`, and two cases that run the real `pkg` script. The package suites were not
edited. `TouchTargetTest` counts icon buttons and went 22 → 23 for the refresh button.

**Owner action, not urgent:** the next publish of the package repository puts the card text into the live
manifest. Before Phase 108 publishes its first chunk this has to have happened, or happen with it.

**Two defects the checks found, both fixed:**
- *The repository validator opened a `.deb` before comparing its hash.* The newer `dpkg-deb` on the CI
  runner refuses a damaged archive by itself, so the test for a changed package went red with the wrong
  message. Size and SHA-256 now come first: a file that is not the published one is never opened.
- *A manifest of nothing but opening brackets overflowed the stack* and would have closed the app.
  `SnippetJson` now stops at 64 levels. Reproduced first, then fixed.

**From the device round:** pip advertised its own upgrade, and `python-pip` refuses that. The recipe's
setup script turns the notice off, and CodeC strips setup scripts. The shell now sets
`PIP_DISABLE_PIP_VERSION_CHECK=1`.

**After the acceptance:** the CSS and JSON language servers fixed and device-accepted (Part 106.2, last
section); device rows 30–32 passed (owner, 2026-12-24: "Yes it worked", build 1563).

**Not claimed:** the exit condition. It needs the owner's phone.
