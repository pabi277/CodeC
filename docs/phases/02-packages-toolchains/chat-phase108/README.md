## Where Phase 108 stands (2026-12-31, 02:30 UTC)

**Nothing is published yet.** The development channel still serves the 47 roots it served
before this phase. What changed overnight is that the machinery works, the catalog is complete,
and the chunks that build have started to go green.

| Chunk | Groups | State |
|---|---|---|
| K1 shell core | `k1_shell_core` | 🚀 **published** `52962523680` — the first chunk of the 122 to reach the channel; green under `-F` (`52927496460`) |
| K2 files/text/search | `k2_files_compression` | 🟢 both arches, 12m / 15m |
| " | `k2_text_search` | 🟢 both arches, 19m / 20m |
| " | `k2_perl_deferred` | ⏸ 4 roots: `perl` `parallel` `moreutils` `exiftool` |
| K3 network/ssh | `k3_network_ssh` | 🟡 `libmd`'s mirrors now collapse to the source that answered (`52943647472`) |
| K4 editors | `k4_editors` | 🔴 `libmd` extract bug — vim built, then `tar: libmd-1.1.0.tar.xz: Cannot open` (`52934817365`, both arches); fixed after that run started |
| K5 build tools | `k5_build_tools` | 🟢 both arches, **49m / 72m** (`52878348720`) |
| K6 source intelligence | `k6_source_intelligence` | 🟢 both arches, **57m / 48m** (`52880434874`) |
| K7 debug/watch | `k7_debug_watch` | 🟢 both arches, **105m / 106m** (`52853390474`) |
| K8 archives/disks | `k8_archives_disks` | 🟡 dispatched 03:11 |
| K9 git extras | `k9_git_extras` | 🟢 both arches **under `-F`**, 124m / 101m (`52927496460`) |
| K10 languages | `k10_languages_jvm` | 🟢 both arches (`52886541793`) — `lua51` `guile` `golang` |
| " | `k10_jvm_heavy` | 🟡 re-dispatched with the `built:` annotation |
| " | `k10_shellcheck` | 🟢 both arches (`52896401745`) — the fix was the dependency declaration |
| K11 rust | `k11_rust` | 🔴 `LLVMInitializeM68kTarget`: rustc reads the host llvm's target list, our `libllvm` trim builds `AArch64;X86`; fix touches `llvm`+`rust` together, deferred on the record |
| K12 Go/Rust CLIs | `k12_go_rust_clis` | 🟢 both arches, **21m / 19m** (`52858003882`) |
| K13 python/gui | `k13_python_gui` | 🟡 dispatched 03:12 |
| K14 media | `k14_media` | 🟡 dispatched 03:12 |
| K15 docs/web | `k15_docs_web` | 🟡 all nine roots built; the gate refused `gdk-pixbuf`'s postinst — stubbed + swept, re-dispatched (`52941671786`) |
| K16 additions | `k16_additions` | 🟢 both arches, 34m / 29m (`52775270569`) |
| K16 heavy | `k16_heavy` | 🔴 never finished a leg (`imagemagick` closure, 36 deep) |

**Nine of sixteen chunks are green on both architectures**: K1 and K9 under `-F` — the flag the
channel needs, since it makes the pool self-contained — plus K2 (12 of 14 roots), K5, K6, K7,
K10's shellcheck and languages, K12 and K16's additions. K1 and K9 are the first two that can be
published without a re-run.

**Catalog:** 152 cards, 20 `noCard` reasons, 153 snapshot rows — all 136 census roots plus the two
infrastructure roots are covered.

### The finding that shapes the phase

Publishing from an `arena/*` branch is **impossible**: the publish job deploys through the
`github-pages` environment, whose branch policy admits `main` only, so a branch dispatch is
rejected in one second before a step runs (run `52798247655`). Build and debug on the branch,
**publish per merge**, with `source_run_id=<branch run>` (publish what already built) and
`carry_forward=true` (seed the pool from the channel — verified: 413 debs, 556 MB, hash-checked,
run `52798898826`).

### What the overnight rounds bought (nine fixes, each with its run id)

1. **apr-util 1.6.5 → 404** — Apache keeps only current releases; that SRCURL moves to
   `archive.apache.org`, same tarball and hash (`52800534173`).
2. **subversion's perl relocation** — `mv` onto a non-empty tree, then a read-only tree; the step
   is redefined to merge with `cp -a` after reopening just that destination (`52804952209`,
   `52812346371`, green in `52819680152`).
3. **GNU parallel from mirrors.kernel.org** — the leg died at the banner saying nothing
   (`52809572225`); `ftp.gnu.org` now.
4. **The failure channel itself** — forty `Skip shebang fix` lines once used every annotation
   slot; then a filter hid a curl error; then a 120-line window was cut from the wrong end so it
   arrived as perl man pages with the failure missing. Order is now banner (with disk) → raw tail
   (120 lines, cut from the end) → downloads → fatal → tail → context, pinned by tests.
5. **Disk sampler** — K2 died five times with curl's progress header as its last output; sampling
   `df` every 30 s proved space was never the problem (84 GB free at death).
6. **K2 split in two** — the leg carried Perl-from-source, Go and Rust at once; `k2_files_compression`
   went green first try (12m/15m), and removing the two perl roots took the other half green
   (19m/20m).
7. **Per-recipe maintainer-script stubs** — `gh`, `pandoc`, `ffmpeg`, `openjdk-17`, `openjdk-21`,
   `openssh`, `glib`, each with its consequence on the record; K12's red was our own gate refusing
   gh's postinst after ten roots had built (`52853390474` → 🟢 `52858003882`).
8. **Payload parser** — `dpkg-deb --contents` prints paths with spaces (`cmake`'s
   `Borland Makefiles.rst`), and the old pattern refused a package that had already built
   (`52865589618` K5). Members are parsed after the first ` ./`, symlink targets only for mode `l`.
9. **lua51's alternatives declaration removed** — termux generates postinst/prerm from it, which
   policy forbids outside the five reviewed packages; `lua5.1`/`luac5.1` keep their own names.

10. **`-f` downloaded dependencies into the wrong prefix** — the finding of the night.
    `build-package.sh` fetches dependency debs from the upstream termux repository when it can,
    and those are built for `com.termux`; extracted into a `com.codeci.ide` build their files sit
    at a path nothing looks at. That is why pulseaudio could not find `sndfile` although
    `libsndfile` leads its `DEPENDS`, and why `imagemagick`'s legs never finished. The flag is
    now `-F`: the closure is built here, from the pinned recipes, into this prefix — slower, and
    the only way a published chunk can hold a complete dependency graph.

11. **A retried leg re-patched a patched tree** — every patch in the override stage is written to
    apply exactly once, and several fail loudly when their input has already been rewritten. A
    retry re-runs the script in the same workspace, so attempt 2 died with
    `failed to rewrite apt sources.list block (matches=0)` and the leg failed with neither a
    recipe error nor a build (`53095693391`, every aarch64 leg). The tree is now put back on its
    pin with `git checkout -- .` before patching again — tracked files only, so the workspace's
    own output survives — and each patch that must stay keyed on its own output is
    (`53097714813`).
12. **w3m's maintainer scripts are not in its recipe** — they are generated from
    `w3m.alternatives` by `termux_step_create_alternatives.sh`, which the debscripts sweep cannot
    see. K15 built all nine roots twice and the gate refused the pool over
    `postinst, prerm` (`52990869505`, aarch64 leg 4h16m). Any `.alternatives` declaration outside
    the five reviewed packages is removed and named — except `lua51`/`lua54`, which have
    dedicated patches that remove the file *and* ship plain symlinks and fail loudly if it is
    already gone; the sweep deleted lua54's and the lua54 block refused to continue, which only
    showed up by running the override stage against the pinned tree locally.
13. **fossies.org expires its releases** — `libpcap-1.10.5.tar.xz` answers `410 Gone`, and a 410
    is not a timeout, so the retry loop never fired; both k3 legs ended mid-closure
    (`52943647472`). tcpdump.org is the release's origin, same pinned hash, tried first.
14. **a resume is not a retry** — k15's aarch64 leg died without saying anything inside
    poppler, and `-c` resumed from the step termux had recorded, which was the install: so the
    install was skipped and the massage found an empty tree, `ERROR: No files in package.`, twice,
    on two consecutive resumes (`53100578658`). Only a pass that ended inside a download resumes
    now; a silent death restarts the root it died on, and the script's own per-root marker still
    skips the roots that already finished.
15. **an empty subpackage is not a channel hole** — `tree-sitter-parsers_0.26_all.deb` installs
    nothing (it is architecture-independent and its payload held only directories), and our own
    generator refused the whole k4 pool for it after seven roots had built (`53100578658`).
    Empty debs are skipped and named; an empty **root** is still fatal, because that is a package
    silently disappearing from the channel.
16. **a silent death has an exit status** — four legs stopped with no error at all (k15's
    x86_64 inside the symbol check, k4's x86_64 twice inside mc, k14's both arches inside
    libwebp; runs `52941671786`, `53112560869`, `53106266542`) and every post-mortem line
    we print describes the machine *after* the fact. `build_one` now captures the
    container's status and prints `CodeC: <pkg> for <arch> exited <status>` as its last
    line; 137 is spelled out as an OOM kill, and a retry that sees one halves the
    compiler's jobs instead of repeating the build at the same width.
17. **K13 does not fit in one leg** — aarch64/k13_python_gui was cancelled at the
    six-hour ceiling having built tcl and tk (`53106266542`). The chunk is unchanged, its
    dispatch unit is not: `k13_python_gui` is the toolkit half and `k13_desktop_servers`
    the X11 half (tigervnc, xorg-server, xorg-xauth), which makes the census 16 chunks as
    22 groups.
18. **a subpackage carries its own scripts, and that was the "silent death"** — every leg
    that stopped after building everything (k4's mc, k15's pixman, k14's libwebp; runs
    52941671786, 53106266542, 53174571226) died in our own gate: `update-info-dir`, a
    *subpackage of texinfo*, creates its postinst/prerm through
    `termux_step_create_subpkg_debscripts`, which the per-recipe stub list never touched —
    nineteen `.subpackage.sh` files define it. The sweep stubs them all and names each one,
    the generator now names every deb before reading it, and the forbidden-identity scan
    streams instead of loading a whole deb. A pool refusal is no longer retried: it costs
    hours of rebuild to be told the same thing.
19. **four hosts, four chunks, one policy** — lynx (invisible-mirror.net), poppler
    (poppler.freedesktop.org), ffmpeg (www.ffmpeg.org) and libwebp (github.com's redirect to
    codeload) all failed in the download with the version and hash untouched. Each recipe
    gains a second endpoint that carries the same release, `CODEC_SRCURL_MIRRORS` takes the
    first one that verifies against the pinned SHA-256, and no version or hash is ever
    bumped to dodge a 404 or a timeout.

### What is still red, and what each needs

* **`k10_jvm_heavy`** (`openjdk-17`, `openjdk-21`, `kotlin`, `plantuml`) — pulseaudio's meson
  cannot find `sndfile` although `libsndfile` leads its `TERMUX_PKG_DEPENDS`. Dependency order;
  reproduce locally.
* **`k10_shellcheck`** — GHC's rts links a family of `libandroid-*` stubs that a normal termux
  build gets from the bootstrap prefix; `-landroid-posix-semaphore` and then `-landroid-utimes`
  went missing even with `aosp-libs` built first.
* **`k16_heavy`** (`imagemagick` `fastfetch` `pandoc` `zig`) — never finished a leg; the closure
  is 36 runtime dependencies deep.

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
