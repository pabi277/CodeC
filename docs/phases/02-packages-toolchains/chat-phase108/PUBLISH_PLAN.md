# Phase 108 — the publishing plan (one dispatch per chunk, after the merge)

Everything below assumes **the branch is merged to `main`**. Publishing cannot happen from
`arena/*`: the deploy goes through the `github-pages` environment, whose branch policy admits
`main` only, so a branch dispatch is rejected before a step runs (run `52798247655`).

Two inputs make each publish cheap:

* `source_run_id=<branch run>` — publish the artifacts that branch run already built; nothing is
  compiled again.
* `carry_forward=true` — seed the pool from the development channel, so `base`, `llvm` and
  `langs` are not rebuilt (verified: 413 debs, 556 MB, hash-checked, run `52798898826`).

The count gate fails the publish rather than shrink the channel, so a mistake costs a red run,
never a lost package.

## Where the channel lives: GitHub Pages, or an object store

GitHub Pages is a website host with a 1 GB soft limit. The channel passed it — the Pages artifact
was **1,092,662,725 bytes** at run `53155301182` — and `preserve_packages.py` has refused to
compose a site from it since, which is why the website stopped deploying. Nothing about the
packages was wrong; the host was.

So the apt tree moved to an S3-compatible object store (Cloudflare R2 by default) and the channel
was split into **family repositories**, the way Termux ships `termux-main`, `termux-x11` and
`termux-root` instead of one giant repository. Pages keeps the website, which is what it is good
at.

**Nothing changes until the six settings below exist.** With any of them missing the publish job
takes the old path — one signed tree, deployed to Pages — so this change cannot break a publish
that was working.

| Kind | Name | Example |
|---|---|---|
| secret | `CODEC_APT_S3_ENDPOINT` | `https://<account-id>.r2.cloudflarestorage.com` |
| secret | `CODEC_APT_S3_BUCKET` | `codec-apt` |
| secret | `CODEC_APT_S3_ACCESS_KEY` | R2 API token access key id |
| secret | `CODEC_APT_S3_SECRET_KEY` | R2 API token secret |
| var | `CODEC_APT_PUBLIC_URL` | `https://packages.codec.dev` |
| var | `CODEC_APT_S3_PREFIX` | `apt` (default; one directory inside the bucket) |

Switching provider is these four secrets and nothing else: R2, B2, Wasabi, MinIO and a bare VPS
all speak the same S3 API, and `publish-apt-tree.sh` names no provider. Rolling back is deleting
the secrets — the next publish goes back to a single Pages tree.

### The families

`codec-packages/catalog/channel-families.txt` maps each dispatch group to one of eight families:
`core`, `tools`, `net`, `langs`, `text`, `gui`, `media`, `docs`. `split-channel.py` then puts
every **root** in its group's family and **every other deb in `core`**, so:

* no family has to carry a dependency of its own — `core` always has the whole closure;
* no deb is published twice;
* a family can be republished alone.

Each family is generated, signed and validated exactly like the single tree was, and the keyring
travels inside every family tree (`<family>/keys/`), because an object store has no sibling
directory to put it in. A client adds only the families it wants; the app's repository list is the
client half of this change.

### The client half

The app ships `PACKAGE_REPOSITORY_BASE_URL = "https://packages.codec.dev/apt"` and enables
**`core` only**; the other seven are added when the user wants them:

```
pkg family              # what is on, what is off
pkg family add net      # then the new index is fetched immediately
pkg family remove net
```

Every family is signature-checked before apt reads a byte of it, and `core` cannot be disabled —
it carries the dependency closure every other family expects. The catalogue the Packages screen
shows is the union of all eight families' `repository.json`, so a card never disappears just
because its family is off.

A device that has not migrated yet keeps working: the pkg frontend remembers which layout
answered in `var/lib/codec-pkg/layout` and flips to the other one when the first `InRelease`
fetch fails — old single tree now, family repositories once the store is live. Builds read the
same switch: `properties.codec.sh` turns `CODEC_APT_PUBLIC_URL` into
`<url>/<prefix>/core`, because every dependency a build downloads lives in `core`.

The switch itself lives in two workflow steps and must stay in step: `package-repository.yml`
("Is an object store configured?" → `split`) and `website-pages.yml` ("Is the apt tree hosted on
Pages?" → `external`). Both check the same six settings; `codec-packages/tests/test_channel_split.py`
fails if they drift apart.

## Before publishing a chunk built before 2026-12-31 03:50: rebuild it with `-F`

Until that commit the build script passed `-f`, which forces the ROOT to rebuild but lets
`build-package.sh` **download dependency debs from the upstream termux repository**
(`scripts/build/termux_step_get_dependencies.sh`). Those debs are built for the `com.termux`
prefix, so extracting them into a `com.codeci.ide` build puts their files at a path nothing
looks at — a dependency that is "installed" and invisible at the same time. That mechanism is
real and is the reason `-F` is the default now, but it is **not** the pulseaudio story: with
`-F` the leg still reports `Dependency "sndfile" not found` while `libsndfile` is both in the
closure and in `built:` on the same prefix (`52923489347`), and making `libsndfile` an explicit
root changed nothing. The package now lists `$PREFIX/lib/pkgconfig/*.pc` after every root so
the next leg answers the question instead of inviting another theory (see the table below).

`-F` now forces the closure to be built here, from the pinned recipes, into this prefix. It also
means the pool contains a deb for **every** dependency, which is what a self-contained channel
needs: a chunk published from a `-f` build can carry a package whose dependencies exist only in
the upstream repository.

So every chunk that went green before that change gets one re-run before it is published — and
the re-run is also the proof that the closure is complete:

| Chunk | Rebuild cost (measured) |
|---|---|
| K1 `k1_shell_core` | ✅ re-run with `-F`: green, 59m / 56m (`52927496460`) |
| K9 `k9_git_extras` | ✅ re-run with `-F`: green, **124m / 101m** (`52927496460`) — 2.4× the `-f` time |
| K12 `k12_go_rust_clis` | 21m / 19m |
| K16 `k16_additions` | 34m / 29m |
| K2 `k2_files_compression` | ✅ re-run with `-F`: **25m / 29m** (`52895901984`), vs 12m / 15m with `-f` |
| K2 `k2_text_search` | 19m / 20m (rebuild owed) |
| K5 `k5_build_tools` | 49m / 72m |
| K6 `k6_source_intelligence` | 57m / 48m |
| K7 `k7_debug_watch` | 105m / 106m |

They can be dispatched in parallel waves; the clause that keeps this honest is the count gate,
which refuses to publish a repository smaller than the one already served.

## Published to the development channel

| Chunk | Roots | Published by | Build run |
|---|---|---|---|
| K1 `k1_shell_core` | 14 | `52962523680` | `52927496460` |
| K9 `k9_git_extras` | 6 | `52964048407` | `52927496460` |
| K10 `k10_shellcheck` | 4 | `52965651765` | `52896401745` |
| K2 `k2_files_compression` | 5 | `52967101170` | `52895901984` |
| K12 `k12_go_rust_clis` | 10 | `52974754275` | `52967329305` |
| K2 `k2_text_search` | 7 | `52976302918` | `52967329305` |
| K16 `k16_additions` | 6 | `52981702778` | `52971771361` |
| K6 `k6_source_intelligence` | 8 | `53093122476` | `52977891167` |
| K10 `k10_languages_jvm` | 3 | `53093122476` | `52977891167` |
| K7 `k7_debug_watch` | 7 | `53093922486` | `52990869505` |
| K5 `k5_terminals_prompts` | 6 | `53094754941` | `52990869505` | <!-- that group name is not in properties.codec.sh today: the chunk was published from an earlier split, and the served index (unreachable from the sandbox) is the only record of which six roots it carried. Its successor group `k5_build_tools` (8 roots) is still to build. -->
| K8 `k8_archives_disks` | 6 | `53127846928` | `53106266542` |
| K3 `k3_network_ssh` | 14 | `53148734377` | `53130586338` |
| K13 `k13_python_gui` | 3 | `53152421631` | `53145682810` |
| K4 `k4_editors` | 8 | `53155301182` | `53136586178` |

**107 of the 140 roots are on the channel** — the sum of the rows above, which is the only
number that can be checked without the served index (the sandbox cannot reach
`pabi277.github.io`, so the deploy is taken on the count gate's word: it refuses to publish a
repository smaller than the one already served). The earlier "78" and "84" were running
totals written from memory between publishes; this table is the record, so the total is its
sum., every one of them built inside this prefix under
`-F`. The deploy is the proof: the count gate refuses to publish a repository smaller than the
one already served, so a green publish is a grown channel.

Three things stood between the merge and the first byte of the channel, and all three
were ours, not the chunk's:

* the website check pinned the packages page to the build union with `len(roots)==33` —
  true when the union *was* the channel, false the moment Phase 108 split it into groups
  (`633bed73`);
* a refused publish arrived as a bare `Process completed with exit code 1`, because the
  merge/sign/validate step wrote only to the job log (`b0ed7f98`);
* the chunk coverage gate demanded a per-arch deb for every root, so no chunk that
  contains an architecture-independent root could publish at all — `bash-completion` is
  one, and it refused K1 with *"root 'bash-completion' has no aarch64 package"* even
  though the leg was complete and `generate-repository.py` had already indexed the deb
  through `binary-all` (`3caa79a8`).

A push to any branch also cancels a *queued* publish: both workflows share the
`codec-pages` concurrency group and GitHub keeps only the newest waiting run. Dispatch the
publish, confirm it is `in_progress`, and only then push.

## Chunks that are green and have a run to point at

| Chunk | Group | `source_run_id` | Leg durations |
|---|---|---|---|
| K1 | `k1_shell_core` | `52927496460` | 59m / 56m |
| K2 archives | `k2_files_compression` | see PART_108_2 | 12m / 15m |
| K2 text | `k2_text_search` | see PART_108_2 | 19m / 20m |
| K5 | `k5_build_tools` | `52878348720` | 49m / 72m |
| K6 | `k6_source_intelligence` | `52880434874` | 57m / 48m |
| K7 | `k7_debug_watch` | `52853390474` | 105m / 106m |
| K9 | `k9_git_extras` | `52927496460` | 124m / 101m |
| K12 | `k12_go_rust_clis` | `52858003882` | 21m / 19m |
| K16 additions | `k16_additions` | `52775270569` | 34m / 29m |

## The command

```
gh workflow run package-repository.yml --ref main \
  -f groups=<group> -f publish=true \
  -f source_run_id=<run> -f carry_forward=true
```

One chunk per dispatch. A dispatch may carry several groups (`-f groups=a,b,c`) when they were
built in the same run — that is what `max_parallel` exists for — but each publish should be
small enough that a failure names one chunk.

## Order

Publish in the order the chunks went green, so the channel grows steadily and a red publish
leaves the previous state intact: **K1 → K9 → K12 → K16 additions → K2 archives → K2 text →
K5 → K6 → K7**, then the chunks below as they turn green.

## Still to build before they can be published

| Chunk | Why it is not ready |
|---|---|
| K3 network/ssh | `libmd` — the pinned URL list was `hadrons.org` → `cdn.netbsd.org`, and both timed out inside one leg (`52916364532`: nine roots built, then `curl: (28)` at `netcat-openbsd`, retries exhausted). The list is now `deb.debian.org` first (`52934818906`); the Debian pool carries `libmd_1.1.0.orig.tar.xz` behind the same SHA-256, so a mirror that has never failed is tried first and the two slow ones are fallbacks. |
| K4 editors | a `libmd` consumer too (`mg` → `libbsd`), so the Debian-first run `52934817365` is the test of that reorder for both chunks at once. |
| K10 JVM heavy | **a dependency cycle, not a missing file.** `libmpg123` has `TERMUX_PKG_BUILD_DEPENDS="pulseaudio"`, `libsndfile` DEPENDS `libmpg123`, and `pulseaudio` DEPENDS `libsndfile` — so the closure of `libsndfile` contains `pulseaudio` (verified offline with the pinned tree: `python3 scripts/buildorder.py packages/libsndfile` lists 92 packages, `pulseaudio` among them). On a cycle termux **downloads a prebuilt deb** instead of building the link (`termux_step_get_dependencies.sh`, "A circular dependency was found"), and those debs carry the `com.termux` prefix, so the only `libsndfile` pulseaudio ever sees is one extracted where nothing looks for it. `-F` cannot fix a cycle. The container proves the rest: after that step the prefix holds `opus.pc`, `vorbis.pc`, `ogg.pc`, `soxr.pc`, `speexdsp.pc`, `flac.pc`, `lame.pc`, `dbus-1.pc`, `glib-2.0.pc` — 313 `.pc` files — and **no `sndfile.pc`**, because `libsndfile` is the ROOT and builds last. Making `pulseaudio` a root ordered before it would put a real `sndfile.pc` in the prefix, but mpg123's own build dependency on pulseaudio then has nothing installed to build against, and `openjdk`'s closure (cups, libtiff, littlecms, libx11…) makes each attempt a multi-hour leg. Deferred on the record: five roots are not worth the runner hours the other 119 need. |
| K15 docs/web | **all nine roots built** and our own gate refused the pool: `generate-repository: ERROR: gdk-pixbuf_2.44.8_aarch64.deb: maintainer scripts are not allowed: postinst, prerm` (`52908251752`). The policy is absolute, so `gdk-pixbuf` is now stubbed with its consequence recorded, and a sweep catches every other recipe in `packages/` and `x11-packages/` that generates maintainer scripts — this class has now cost ten built roots (gh), a K5 leg (glib) and all of K15. Re-dispatched as `52941671786`. |
| K11 rust | x86_64: `ld.lld: error: undefined reference: LLVMInitializeM68kTarget` (`52896383680`). `rustc` asks its LLVM which backends it has and emits an init call per backend; the `llvm-config` it consults is the **host** build's, which upstream leaves at LLVM's default target set, while our `libllvm` trim builds only `AArch64;X86` on the target side (D10). The fix is to trim the host build's target list the same way — one line — but it invalidates the `llvm` group and `rust` in one go. Deferred deliberately: one root is not worth two of the longest legs in the tree while the channel still has greens to collect. |
| K16 heavy | never finished a leg — the `imagemagick` closure is 36 deep |
| K2 perl deferred | `perl`'s own build is the fault; `parallel`, `moreutils`, `exiftool` wait with it |
| K10 shellcheck | dependency now declared (posix-semaphore + utimes); dispatched `52896401745` |
