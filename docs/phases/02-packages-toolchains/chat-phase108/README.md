# Phase 108 — The curated package program (built LAST)

**Status:** 🚧 STARTED 2026-12-30 (owner: *"Read all the documents and start phase 108"*). The
**entry gate is met**: Phases 103–107 are merged to `main` (107 via PR #131, `main` @ `bcbccf7`)
and the owner's command is on the record. **Chunk K1 (shell-core) is implemented in the
repository** — roots, group, 13 cards + the `noCard` reason, 13 snapshot rows, the `zsh`
recipe override, and the two CI guardrails every later chunk inherits — with its dispatch and
device smoke round owed. **Chunks K2–K15 are 📋 PLANNED with their census written**
([`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md)):
136 new roots across 16 chunks, 33 already published → **169 named roots** (the owner added
K16's ten on 2026-12-30).
Series roadmap: [`PHASE103_108_ROADMAP.md`](../../../roadmaps/PHASE103_108_ROADMAP.md).

## Where Phase 108 stands (2026-12-30, end of session)

**Nothing is published yet.** 33 roots remain the published promise; the branch holds the
machinery, the catalog for every planned root and the fixes the first dispatches demanded.

| Item | State |
|---|---|
| Chunk groups | **all 16 registered** in `properties.codec.sh` (136 roots, disjoint, pinned by test) |
| Display text | **152 cards + 19 documented `noCard` reasons** = every one of the 136 roots covered |
| K1 legs | 🟢 `52743231194` — x86_64 38m22s, aarch64 54m36s |
| K16 light legs | 🟢 `52775270569` — aarch64 29m11s, x86_64 33m52s |
| K16 heavy legs | 🔴 still running when the session closed (2 h+, `imagemagick`'s closure) |
| K2 legs | split in two: 🟢 `k2_files_compression` (both arches, 12m/15m) · 🔴 `k2_text_search` at parallel's download |
| K9 legs | 🟢 `52819680152` — x86_64 36m54s, aarch64 51m25s (four rounds, three fixes) |
| Publish | ⛔ blocked by GitHub: the `github-pages` environment allows `main` only |
| Host suite | 131 tests, 0 failures, 4 skipped |

### The finding that shapes the rest of the phase

Publishing from an `arena/*` branch is **impossible** — the publish job deploys through the
`github-pages` environment, whose branch policy admits `main` only, so a branch dispatch is
rejected in one second before a step runs (run `52798247655`). Build and debug on the branch;
**publish per merge**. Two dispatch flags make that publish cheap:

* `source_run_id=<branch run>` — publish the artifacts that already built, no rebuild;
* `carry_forward=true` — seed the pool from the development channel so base/llvm/langs are not
  rebuilt (verified: 413 debs, 556 MB, fetched and hash-checked in one job, run `52798898826`).

### What went red, and why (all fixed for-cause)

1. **apr-util 1.6.5 → 404.** Apache's live mirror keeps only current releases (1.6.6 now), and
   `subversion` pulls apr-util. Override: that one SRCURL moves to `archive.apache.org/dist/apr/`
   — same tarball, same SHA-256 (`52800534173`).
2. **subversion's `mv` onto a non-empty directory.** The recipe relocates its SWIG perl bindings
   with `mv`, which fails on a non-pristine prefix (`52804952209`). Override: the step is
   redefined last and merges with `cp -a` instead.
3. **subversion copying into a read-only perl tree.** The merge got further and hit
   `Permission denied` (`52812346371`). Override: reopen just that tree (`chmod -R u+w`) and
   create it with `install -d -m 0755`. The next round decides whether that is enough; if not,
   `subversion` is deferred to its own part rather than holding the other five K9 roots.
4. **GNU parallel download from mirrors.kernel.org** killed both K2 legs at the banner, saying
   nothing (`52809572225`). Override: `ftp.gnu.org` (canonical host, same hash).
5. **The annotation channel itself was broken twice.** Forty consecutive `Skip shebang fix`
   lines used every slot; then a filter hid a curl error between progress lines. The failure
   step now emits, in this order: the package banner, the **raw** last six lines, the fatal
   lines, a filtered tail, and a wider window — pinned by four tests.

Pattern worth carrying into the remaining chunks: **the red is a host or a recipe step, not the
plan** — every root in K2/K3/K6/K8 stayed on the list.

**Owner rows:** *"create phases plan with all new pkgs but the pkg build will be after everything
ends in other phases … write all ~150 pkgs name that are most used and useful"* and *"the most
used and working pkg will be great"* (2026-10-14); *"Read all the documents and start phase
108"* (2026-12-30).

## Why this phase exists (evidence, verified 2026-12-30)

- **The program is value-first and chunked.** 33 roots are published
  (`properties.codec.sh` `CODEC_REPOSITORY_PACKAGES`); 136 more are planned = **169 named
  roots**. One 6-hour CI leg cannot build them all (Phase 20.1: dispatches killed at the
  360-minute ceiling; `libllvm` is the long pole), so 108 is 15 small chunks, each its own
  dispatch and device smoke round.
- **Measured calibration** (Actions API, run `33669069048`): `llvm` 2 h 17 m aarch64 / 2 h
  13 m x86_64; `langs` 2 h 37 m / 3 h 00 m; `base` ~2 h from the round-3 record. Every chunk
  estimate in the census is a band from these numbers and each recipe's closure.
- **Cards follow automatically — but only when the text exists.** Phase 106 made the manifest
  the only author of Packages-tab cards, and `test_package_display.py` refuses to let a root
  publish without display text. So a chunk writes cards + snapshot rows *together with* its
  roots; that is why this phase touches `codec-packages/catalog/`, and why it still touches
  no app screen.
- **The census did not exist.** The 2026-10-14 dossier and roadmap were committed truncated
  (the roadmap's table stops mid-K3 with a literal `…[truncated 3881 chars]` marker; the
  research file stops mid-§2), so K4–K15 were "census pending" placeholders. This phase's
  first move was to write it, mechanically against the pinned ref `1bbe6690`: 3 145 recipe
  directories listed with `git ls-tree`, every planned name matched exactly, every
  `TERMUX_PKG_NAME` read so the publish coverage gate can key on the recipe name.

## The fast motion (owner, 2026-12-23: most time-consuming work goes fast like new packages)

Every chunk repeats **one** proven motion, in order: (1) roots + one
`CODEC_REPOSITORY_GROUP_K<N>_<SLUG>` in `properties.codec.sh` → (2) recipe-override/security
review → (3) **one card per root + its snapshot row** (or a `noCard` reason) → (4) host suite
green locally → (5) one CI dispatch (2 arch legs, target ≪ 6 h/arch) → (6) publish, with the
new **coverage gate** proving every requested group's roots are in the merged pool for both
architectures → (7) **device smoke round** (every root's binary runs). Bootstrap archives stay
byte-identical (repository-only law). A red chunk is fixed for-cause, never papered over.
**UI order law: the UI reskin is the last phase of all** — it comes after 108, because it is
the most time-consuming work; 108 itself touches no app UI.

## Parts (one per chunk)

| Part | Chunk | Roots | Status |
|---|---|---|---|
| [108.1](PART_108_1_K1_SHELL_CORE.md) | K1 shell-core | 14 | ✅ build green (`52743231194`, 38m22s / 54m36s); publish dispatch + device round owed |
| [108.2](PART_108_2_K2_FILES_TEXT_SEARCH.md) | K2 files·text·search | 14 | 📋 census written |
| [108.3](PART_108_3_K3_NETWORK_SSH.md) | K3 network·ssh | 14 | 📋 census written (truncated roadmap row repaired) |
| [108.4](PART_108_4_K4_EDITORS.md) | K4 editors·pagers·file manager | 8 | 📋 census written |
| [108.5](PART_108_5_K5_BUILD_TOOLS.md) | K5 build tools | 8 | 📋 census written |
| [108.6](PART_108_6_K6_SOURCE_INTELLIGENCE.md) | K6 source intelligence | 8 | 📋 census written |
| [108.7](PART_108_7_K7_DEBUG_WATCH.md) | K7 debug·watch | 7 | 📋 census written |
| [108.8](PART_108_8_K8_ARCHIVES_DISK.md) | K8 archives·disks | 6 | 📋 census written |
| [108.9](PART_108_9_K9_GIT_EXTRAS.md) | K9 git extras | 6 | 📋 census written |
| [108.10](PART_108_10_K10_LANGUAGES_JVM.md) | K10 languages·JVM | 9 | 📋 census written |
| [108.11](PART_108_11_K11_RUST.md) | K11 rust (isolated heavy) | 1 | 📋 census written |
| [108.12](PART_108_12_K12_GO_RUST_CLIS.md) | K12 Go/Rust CLIs | 10 | 📋 census written |
| [108.13](PART_108_13_K13_PYTHON_GUI.md) | K13 Python GUI (+ tkinter reversal) | 6 | 📋 census written |
| [108.14](PART_108_14_K14_MEDIA.md) | K14 media | 6 | 📋 census written |
| [108.15](PART_108_15_K15_DOCS_WEB.md) | K15 documents·web | 9 | 📋 census written |
| [108.16](PART_108_16_K16_ADDITIONS.md) | K16 additions (owner, 2026-12-30) | 10 | 🚧 `k16_additions` ✅ build green (`52775270569`, 29m11s / 33m52s); `k16_heavy` in flight |
| | **total** | **136** | |

## pandas: approved by the owner for right after 105 + 106 are merged, ahead of 107

His answer to that question, 2026-12-23: *"Yes you do"*. The approval covers this package only.
Brief and decided route: [PANDAS_WHEEL.md](PANDAS_WHEEL.md) (wheel built and hosted
2026-12-24, run `51790749461`; the app-side wiring is merged).

## Implementation record — chunk K1 (2026-12-30)

**What changed (repository only; no app code):**

- `codec-packages/properties.codec.sh` — K1's 14 roots in a new
  `CODEC_REPOSITORY_GROUP_K1_SHELL_CORE`; the group comment now describes the Phase 108
  mechanism (one group per chunk, dispatched alone, merged for publishing; **a chunk's roots
  join `CODEC_REPOSITORY_PACKAGES` in the commit that publishes them**, because that list is
  the published promise the public site is checked against).
- `codec-packages/scripts/apply-recipe-overrides.sh` — **`zsh` loses `termux-tools`**, the
  official Termux command set that owns `pkg` (CodeC writes its own frontend). Fail-loud and
  idempotent, the same shape as the bash removal. Verified against the real pinned tree.
- `codec-packages/catalog/codec-package-display.json` — 13 cards (a binary and a probe flag
  from the fixed lists, one-line summaries, existing categories) + `bash-completion` in
  `noCard` with its reason; `codec-package-snapshot.json` — the 13 versions read from the
  pinned recipes.
- `.github/workflows/package-repository.yml` — the dispatchable group names are now **derived
  from `properties.codec.sh`**, and `publish-dev` gained a **chunk coverage gate**: every root
  of every group in the dispatch must have a `.deb` for both architectures before signing;
  a missing salvaged leg is named and stops the publish.
- `codec-packages/tests/` — the guardrail suite derives the group set from the file (union =
  full list, no overlap, every extra group is a `k<N>_<slug>`), asserts the new workflow
  wiring, and the override suite gained the `zsh` cases.

**Host suite: 105 cases, `OK (skipped=4)`** (`python3 -m unittest discover -s
codec-packages/tests -p 'test_*.py'`, this session).

**Owed:** K1's CI dispatch (run id lands here and in the part doc) and its device smoke round;
then K2 in the same motion.

## Standing laws honoured

Repository-only: bootstrap archives byte-identical; no app release per chunk. Per-chunk owner
command. Heavies isolated (`rust` alone, `ffmpeg`'s chunk, `openjdk` with the JVM) so no leg
nears the 6-hour ceiling; per-chunk re-measure of estimates is part of each part's record.
**Device smoke round required** for every chunk. `cc` is never overwritten (`binutils` is
checked for it). No new dependency, permission or DataStore key — this phase ships packages,
not code.

## Exit condition (the phase)

All 16 chunks published and smoke-green on the owner's device, with the Packages tab showing
only manifest-backed, probe-verified cards. Then this README gains its full `## Implementation`
record and the series hands over to the UI reskin phase.
