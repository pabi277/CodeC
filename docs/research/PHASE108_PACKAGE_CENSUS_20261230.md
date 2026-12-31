# Research — Phase 108 package census: the 136 new roots, chunk by chunk

> **Date:** 2026-12-30 · **Status:** the census for the Phase 108 program (chunks K1–K16; K16
> added the same day on the owner's request),
> written because the 2026-10-14 dossier and roadmap were both committed truncated: the
> roadmap table stops in the middle of the K3 row (`docs/roadmaps/PHASE103_108_ROADMAP.md`
> line 140 ends at `whois` inside a line that literally contains `…[truncated 3881 chars]`),
> and `docs/research/TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md` stops mid-§2. The
> 15 part docs in `docs/phases/02-packages-toolchains/chat-phase108/` consequently said
> `census pending` for K4–K15. This file replaces the lost §6 and is the record each chunk's
> dispatch is checked against.
>
> **Owner rows:** *"create phases plan with all new pkgs but the pkg build will be after
> everything ends in other phases … write all ~150 pkgs name that are most used and useful"*
> and *"the most used and working pkg will be great"* (2026-10-14); **"Read all the documents
> and start phase 108"** (2026-12-30) is the entry-gate command.
>
> **Evidence law (house format).** Every name below was verified **mechanically, this
> session**, against the pinned upstream ref — not from memory. Method:
> `git clone --filter=blob:none --no-checkout https://github.com/termux/termux-packages`,
> `git fetch --depth 1 origin 1bbe66903526df2e8af51e704316bc68ede72603`,
> `git checkout --detach`, then `git ls-tree --name-only HEAD:packages/`,
> `HEAD:x11-packages/`, `HEAD:root-packages/` → **3 145 recipe directories** (2 135
> `packages/`, 939 `x11-packages/`, 71 `root-packages/` in the listing used here). Each of
> the 126 planned names was matched exactly against that listing, and each recipe's
> `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe (no name override in
> any of the 126, so the publish coverage gate can key on the recipe name). Runtime and
> build dependencies, licences and the heavy edges quoted below come from `git show` of each
> `build.sh` at that ref. The measured CI numbers come from the Actions API of run
> `33669069048` (the 2026-09-02 publish), read this session.
>
> **Clean-room law:** termux-packages is GPL-3.0; CodeC reuses its *recipes* exactly as the
> existing `codec-packages/` overlay always has (same upstream, rebuilt against the CodeC
> prefix). No Termux app code is copied. Every root is built from source in CodeC's own CI —
> official `com.termux` `.debs` are never installed or bundled.

---

## 1. What this program is

`CODEC_REPOSITORY_PACKAGES` publishes **33 roots** today. This census adds **136 roots**, one
chunk at a time, for **169 named roots** — the owner's "~150" plus the ten he asked for on
30 December (`imagemagick`, `fastfetch`, `nnn`, `screen`,
`lua-language-server`, the three root promotions `libcurl`/`openssl`/`libsqlite`, `pandoc` and
`zig` — §3 K16). Chunks exist because one
GitHub job cannot build them all: Phase 20.1's dispatches `33506104710` and `33547475854`
were killed at the 360-minute ceiling, which created the group mechanism. Each chunk is one
group, one dispatch, one publish, one device smoke round.

Measured calibration (Actions API, run `33669069048`, 2026-09-02; `base` from the round-3
record):

| Leg | aarch64 | x86_64 | What it contains |
|---|---|---|---|
| `base` | ~2 h (round 3 measurement) | ~2 h | the round 1–3 catalog (26 roots) + bootstrap archive |
| `llvm` | 2 h 17 m | 2 h 13 m | `libllvm` alone — the long pole |
| `langs` | 2 h 37 m | 3 h 00 m | nodejs, npm, php, ruby, lua54 |

The estimates in §3 are bands from those numbers and from each recipe's closure. **Every
part doc records the chunk's real leg duration after its dispatch** — the estimate is not
the record.

## 2. The motion every chunk repeats (and what "done" means)

1. **Census → group.** Add one `CODEC_REPOSITORY_GROUP_K<N>_<SLUG>` holding the chunk's
   roots to `codec-packages/properties.codec.sh`. **The roots stay in that group only until
   the chunk publishes**; the commit that publishes the chunk moves them into
   `CODEC_REPOSITORY_PACKAGES`, which is the *published* promise — the public website's
   package table is checked for exact equality against it
   (`web_docs/chat-web9/checks/check_site.py`), so the site can never claim a package the
   repository does not have. The guardrail tests prove the three catalog groups partition
   that published list exactly, and that chunk groups are named `k<N>_<slug>`, non-empty and
   disjoint from it and from each other.
2. **Recipe-override / security review.** Runtime edges that would drag Termux-only
   machinery (`termux-tools`, `termux-am*`, official repositories) are removed in
   `apply-recipe-overrides.sh`, fail-loud, with a host test — the shape Phase 108.1 used for
   `zsh`. Maintainer scripts stay forbidden for every package (the standing stub).
3. **Cards.** Phase 106 made `codec-packages/catalog/codec-package-display.json` the only
   author of Packages-tab cards, and `test_package_display.py` refuses to publish a root
   without text. So a chunk writes one card per root (name, one line, category, binary,
   probe flag from the fixed list) plus the matching row in
   `codec-package-snapshot.json` (name, version read from the recipe, architecture). A root
   that has no binary of its own (`bash-completion` is files only) goes into `noCard` with
   its reason.
4. **One dispatch.** `groups=<the chunk>` builds 2 arch legs. Publishing needs the whole
   repository, so the publish dispatch names every group (or salvages the other legs with
   `reuse_run_id`); a new **coverage gate** in `publish-dev` proves every root of every
   requested group is in the merged pool for both architectures before anything is signed.
5. **Device smoke round.** `pkg install` the roots on the owner's phone and run every
   binary. A red chunk is fixed for-cause; a wrong probe flag is a defect the smoke round
   finds, not something to argue with.
6. **Publish bookkeeping.** After the publish run is green, the chunk's roots move from its
   group into `CODEC_REPOSITORY_PACKAGES` and the public table in
   `website/guides/packages.html` gains its rows in the same commit — the site's inventory
   and the properties list are the same list, by test.

**UI order law:** Phase 108 touches no app screen. Cards appear on the next refresh because
the manifest carries their text; the reskin is the last phase of all.

## 3. The census — 16 chunks, 136 roots

Roots are recipe names (what `pkg install` takes). Where the user-facing program lives in a
subpackage, that is noted.

### K1 · shell-core — 14 roots — *implemented 2026-12-30*
`zsh` `fish` `bash-completion` `starship` `util-linux` `findutils` `procps` `inetutils`
`mandoc` `bc` `dialog` `dos2unix` `which` `time`

The shell people actually live in. `fish` pulls `bc` + `mandoc` (both roots here, so the leg
builds that closure once); `zsh` carries the one review item of the chunk — its recipe
depends on `termux-tools`, the official Termux command set that owns `pkg`, so that single
edge is dropped (Part 108.1). Smoke: `zsh -c exit`, `fish -c exit`, `man ls` renders
through mandoc, `starship -V`. Estimated 40–60 min/arch.

### K2 · files · text · search — 14 roots
`zip` `unzip` `7zip` `unrar` `liblzma` (ships `xz-utils`) `jq` `yq` `fzf` `zoxide` `eza`
`ncdu` `pv` `parallel` `moreutils`

Archives, JSON/YAML, and the search tools a phone terminal wants. `liblzma` is the root and
`xz-utils` is its subpackage (same shape as `libmagic`→`file`): the CLI arrives with it.
**Licence review:** `unrar` is `TERMUX_PKG_LICENSE="non-free"` — distributed unmodified, as
Termux does; recorded, not hidden. Three cargo roots (`eza`, `zoxide`, and `starship` in K1)
build with the toolchain already in the image (`ripgrep` and `fd` proved that path). Smoke:
`jq .` on the manifest, `7z` round-trip on a real archive, `fzf --version`. Estimated
45–70 min/arch.

### K3 · network · ssh — 14 roots
`openssh` `rsync` `aria2` `lftp` `socat` `websocat` `mosh` `dnsutils` `netcat-openbsd`
`whois` `nmap` `traceroute` `iperf3` `sshpass`

The network chunk. **Review item:** the `openssh` recipe patches `auth-passwd.c` to use
`termux-auth`, so `termux-auth` is built from source here (it is GPL-3.0, source-built, not
an official `.deb`) and is recorded as a real dependency of the sshd path. The recipe also
links its service scripts at `$PREFIX/var/service/sshd`; `termux-services` is only a
suggestion, so those links dangle harmlessly — recorded rather than patched. Licences:
`nmap` is `custom` (Nmap NPSL — unmodified redistribution; review recorded), `dnsutils`
MPL-2.0. Smoke: `ssh -V`, `rsync --version`, `dig` a name, `nmap --version`. Estimated
45–75 min/arch.

### K4 · editors and pagers — 8 roots
`vim` `neovim` `micro` `most` `ne` `joe` `mg` `mc`

The editors, plus `mc` as the file manager. `vim`'s build depends on `luajit, perl, python,
ruby, tcl` — four of those are already published and `tcl` arrives in K13, so the leg is
long but its closure is largely shared. Smoke: `vim -es +q`, `nvim --version`, `micro
-version`, `mc -V`. Estimated 60–90 min/arch. **Note for the app:** `ManifestCatalogTest`
currently asserts `vim` has *no* card ("the packages that were offered without being
published are gone"); that assertion is retired in this chunk because the package now
exists.

### K5 · build tools — 8 roots
`cmake` `ninja` `pkg-config` `bison` `flex` `ccache` `gettext` `binutils`

What a C/C++ project needs around the compiler CodeC already ships. `binutils` gives `ld`,
`as`, `objdump`, `nm` — it never ships `cc` (the app's TCC frontend owns that name; the
standing invariant). Smoke: `cmake --version`, `ninja --version`, `objdump --version`.
Estimated 40–60 min/arch.

### K6 · source intelligence and generators — 8 roots
`ctags` `cscope` `global` `doxygen` `swig` `re2c` `patchelf` `indent`

Navigation and binding tools: tag files for `vim`/`neovim`, `cscope` for C, `swig` for
bindings, `patchelf` for fixing a rebuilt binary. Smoke: `ctags --version`, `cscope -V`,
`doxygen --version`. Estimated 30–50 min/arch.

### K7 · debug and watch — 7 roots
`gdb` `strace` `ltrace` `lsof` `psmisc` `inotify-tools` `entr`

Debugging a native binary on the phone, and re-running a command when a file changes. `gdb`
depends on `guile`, `libmpfr`, `python` — a longish closure but nothing exotic. Smoke:
`gdb --version`, `strace -V`, `lsof -v`, `entr` on a file. Estimated 40–60 min/arch.

### K8 · archives and disks — 6 roots
`cpio` `cabextract` `unar` `e2fsprogs` `parted` `mtools`

Formats `zip`/`7z` do not cover, and the tools to look at a disk image. `unar` pulls
`libgnustep-base` (its only heavy edge). Smoke: `cpio --version`, `cabextract -v`,
`mke2fs -V`. Estimated 30–45 min/arch.

### K9 · git extras — 6 roots
`tig` `hub` `git-crypt` `subversion` `gitui` `lazygit`

What a user of the Git panel wants next: a TUI, a hub-style CLI, encrypted files, and
subversion for the repos that still use it. `gitui` is a cargo build. Smoke: `tig --version`,
`lazygit --version`, `svn --version`. Estimated 35–55 min/arch.

### K10 · languages and the JVM — 9 roots
`perl` `lua51` `guile` `golang` `shellcheck` `openjdk-21` `openjdk-17` `kotlin` `plantuml`

Runtimes that are not yet published, and the JVM line. `golang` needs `clang` (published),
`kotlin` needs `openjdk-21`, `plantuml` needs `openjdk-21` too — so the JVM is built once in
this leg. `shellcheck` is a Haskell build (`aosp-libs` build dependency) and is the chunk's
uncertain edge; if it cannot build inside the budget it is deferred **with the reason
recorded**, not silently dropped. Smoke: `perl -v`, `lua5.1 -v`, `go version`,
`java -version`, `kotlinc -version`, `shellcheck --version`. Estimated 60–110 min/arch.

### K11 · rust — 1 root
`rust`

Isolated on purpose, exactly like `llvm`: `rust` depends on `libllvm` and `lld`, so its leg
**rebuilds libllvm first** (2 h 15 m measured) and then rustc. Estimate 3–3.5 h/arch —
inside the 6-hour job ceiling with the measured numbers, which is why it is alone. Smoke:
`rustc --version`, `cargo --version`, `cargo new` + `cargo build` on a hello world.
**Recorded risk:** if a future libllvm bump pushes the leg past ~4.5 h, rust must move into
the `llvm` group instead.

### K12 · Go and Rust command-line tools — 10 roots
`gh` `git-lfs` `shfmt` `glow` `lf` `age` `rclone` `restic` `dust` `tokei`

The modern CLI set: GitHub CLI, LFS, shell formatting, rendering, a file manager, encryption,
cloud sync, backups and two measurement tools. Nine are `go build`/`cargo` recipes with no
runtime closure to speak of. Smoke: `gh --version`, `age --version`, `rclone version`,
`restic version`. Estimated 40–70 min/arch.

### K13 · Python GUI — 6 roots *(+ the `python-tkinter` reversal)*
`tcl` `tk` `tigervnc` `xorg-server` `xorg-xauth` `xkeyboard-config`

The chunk Phase 107 waits for, and the one that executes its deferred GUI acceptance. Two
facts decide its dispatch, both from this census:

- **`tigervnc`, `xorg-server`, `xorg-xauth` and `xkeyboard-config` are `x11-packages/`,
  not `packages/`** (verified in the 939-entry x11 listing). They are the first X11 roots
  CodeC builds; the docker image and `build-package.sh` handle the directory, but this is
  the chunk's build risk and is settled by its own dispatch. Phase 107 launches
  `$PREFIX/bin/Xvnc` by name and `GuiReadinessProbe` requires it, so `tigervnc` must ship
  `Xvnc` — confirmed at the first device boot (107's recorded open item).
- **The `python-tkinter` reversal rebuilds `python`, which lives in `base`.** Reversing the
  exclusion in `apply-recipe-overrides.sh` only changes what `python` *produces*, so K13's
  publish must include the `base` group (or salvage a base leg rebuilt after the override).
  If it does not, tkinter never ships and the GUI never starts. This is written down here
  because it is exactly the kind of thing that looks like a viewer bug.

Licence: `tcl`/`tk` are `custom` (BSD-like), `ghostscript`-style concerns do not apply.
Smoke: `tclsh` + `wish` start, `Xvnc -version`, and Phase 107's three GUI rows (tkinter
hello world renders, turtle demo draws, IDLE starts). Estimated 60–100 min/arch + the base
leg.

### K14 · media — 6 roots
`ffmpeg` `sox` `mediainfo` `exiftool` `atomicparsley` `libwebp`

The heaviest closure in the whole program: `ffmpeg`'s recipe lists **50+ runtime
dependencies** (aom, rav1e, x264, x265, svt-av1, libjxl, vulkan, …). It is kept in one chunk
with the small tools and gets the chunk's whole budget; if the leg approaches the ceiling,
ffmpeg becomes a chunk of its own and the four small tools stay here — the isolation
precedent is `llvm`. Smoke: `ffmpeg -version`, `sox --version`, `mediainfo --version`,
`exiftool -ver`. Estimated 60–120 min/arch, ffmpeg-dominated.

### K15 · documents and the web — 9 roots
`qpdf` `poppler` `ghostscript` `lynx` `w3m` `tidy` `libxml2` `xmlstarlet` `html2text`

PDF and HTML on a phone: `pdftotext`/`pdftoppm` (poppler), `qpdf` to repair or split,
`ghostscript` to convert, two text browsers, `tidy`, `xmllint` (libxml2) and
`xmlstarlet`. **Licence review:** `ghostscript` is AGPL-3.0-or-later — fine to distribute
unmodified, and CodeC links none of it. Smoke: `pdftotext -v`, `qpdf --version`, `xmllint
--version`, `lynx -version`. Estimated 60–100 min/arch.

### K16 · additions — 10 roots, two dispatch groups — *owner-requested 2026-12-30*

`imagemagick` `fastfetch` `nnn` `screen` `lua-language-server` `libcurl` `openssl`
`libsqlite` `pandoc` `zig`

The owner's addition pass, made **before** any of it was built, so nothing has to be
retrofitted into a chunk that already ran. Three groups of work:

- **Three root promotions — and the check that corrected the reasoning.** `libcurl` (ships
  `curl`), `openssl` (the CLI) and `libsqlite` (ships `sqlite3`) are *already in the published
  repository* as dependencies — `git` pulls `libcurl`, `git`/`wget`/`python` pull `openssl`,
  `python` pulls `libsqlite` — so `pkg install curl sqlite3 openssl` already worked. Inspecting
  the catalog before writing cards showed the cards are **finer-grained than the roots**:
  `generate-repository.py` builds the manifest from every `.deb` in the pool and copies the
  card whose `package` equals the deb's name, so `curl` and `sqlite` **already had cards and
  snapshot rows** (`codec-package-display.json`, versions read 2026-12-23). `openssl` did not.
  So the promotions buy the **coverage gate, the site-table row and the publish promise** for
  the library roots, `openssl` additionally gets its card, and `libcurl`/`libsqlite` are
  recorded in `noCard` with the reason that their CLI is carded under the subpackage name —
  the same shape as `libmagic`→`file`. Build cost is one rebuild each; the artifacts already
  ship.
- **Five small tools.** `imagemagick` (convert/resize images on the phone — the biggest real
  gap left after `curl`), `fastfetch` (system info; `neofetch` is deprecated upstream and was
  not added), `nnn` (TUI file manager; `yazi` recorded as the heavier alternative and left
  out), `screen` (the other multiplexer, for people who do not want `tmux`), and
  `lua-language-server` (LSP for Lua in the editor, the same shape as the CSS/JSON servers
  Phase 106 ships).
- **The chunk is split into two dispatch groups — decided before the first dispatch, from the
  recipes, not from a red leg.** Reading each `build.sh` at the pin (§5.1) showed the cost is
  **not** where the owner's list implies:

  | Root | What the pin actually says | Verdict |
  |---|---|---|
  | `imagemagick` | **36 runtime dependencies**: `ghostscript`, `graphviz`, `djvulibre`, `libheif`, `libjxl`, `gdk-pixbuf`, `libcairo`, `fontconfig`, … | heavy |
  | `fastfetch` | `BUILD_DEPENDS` pulls `imagemagick`, `chafa`, `dbus`, `freetype`, `glib` and the **X11/GL header** packages (`libxcb`, `libxrandr`, `mesa-dev`, `vulkan-headers`, `vulkan-loader-generic`) | heavy |
  | `pandoc` | `pandoc-cli` from hackage, **cabal** build with `aosp-libs` — the `shellcheck` risk class | heavy |
  | `zig` | `zig-bootstrap` from source, large artifacts | heavy |
  | `libcurl`, `openssl`, `libsqlite` | already in the closure (promotions); one rebuild each | light |
  | `nnn`, `screen`, `lua-language-server` | small; `screen` adds a `termux-auth` edge (the same GPL-3 source-built package K3 needs for `openssh`); `lua-language-server` builds from a **git** source | light |

  So: **`k16_additions`** = `libcurl openssl libsqlite nnn screen lua-language-server` (proves the
  three promotions and the three small tools inside a normal leg) and **`k16_heavy`** =
  `imagemagick fastfetch pandoc zig` (kept together because `fastfetch` depends on
  `imagemagick`, so splitting them would build `imagemagick` twice). Two dispatches, two
  publishes in the same batch; the `llvm`/`rust` isolation precedent, applied before the
  ceiling had any say.

Smoke: `convert -version` + a real resize, `fastfetch --version`, `nnn -V`, `screen -v`,
`lua-language-server --version`, `curl --version`, `openssl version`, `sqlite3 :memory: '.databases'`,
`pandoc --version` + one markdown→html, `zig version`. Estimated 30–60 min/arch for
`k16_additions`; `k16_heavy` is decided by `imagemagick`'s 36-dependency closure and is
recorded with the measured number after its own dispatch.

### 3.1 K2 split in two (2026-12-30, after five red legs)

K2 was 14 roots and never went green: five dispatches (`52800534173`, `52804952209` was K9 —
for K2: `52809572225`, `52815993366`, `52822050026`, `52828776423` plus the first attempt for
K16's run family) died at the same place, while downloading GNU parallel, with the log's last
lines being curl's progress header and then nothing at all. The disk sampler ruled out space:
**free=84 GB, used 42%** at the moment of death.

The leg carried Perl built from source (for `parallel` and `moreutils`), the Go toolchain
(`yq`, `fzf`) and Rust (`zoxide`, `eza`) in one closure — wider than any chunk that has gone
green. So it is split, on the K16 precedent:

* `k2_files_compression` — `zip` `unzip` `7zip` `unrar` `liblzma` (no toolchain at all);
* `k2_text_search` — `jq` `yq` `fzf` `zoxide` `eza` `ncdu` `pv` `parallel` `moreutils`.

It stayed red — six rounds, both arches — so the diagnosis did narrow, and it landed where the
script's own header warned: every dependency is rebuilt, and `parallel`/`moreutils` are the only
roots in the program that force a **full perl 5.42.2 build from source**, which is what the leg
dies in. Those two now live in `k2_perl_deferred`, registered and counted but not dispatched, and
the other seven go out. The root count is unchanged at 136; the program is 19 dispatch groups.

### 3.2 Maintainer scripts: one stub per recipe, never a blanket sweep (2026-12-30)

Six roots in the unbuilt set define their own `termux_step_create_debscripts`: `gh`, `pandoc`,
`ffmpeg`, `openjdk-17`, `openjdk-21`, `openssh` (plus `mandoc`/`nodejs`, stubbed when they hit
the same gate in earlier phases). Each would ship a `postinst` that the repository policy forbids
outside the five reviewed update-alternatives packages, so each is stubbed at the end of its own
recipe and each stub records what is lost. A blanket sweep of every recipe was rejected on
purpose: it would have silently disabled openssh's `var/empty`/host-key creation instead of
putting that consequence on the record.

## 4. Rejected, with reasons (so the next phase does not re-litigate)

Absent from the pinned ref — checked, not assumed (a name being "obvious" is how the 2026-10-14
pass caught twelve of them): `valgrind`, `meson`, `httpie`, `yt-dlp`, `tcpdump`, `sshfs`,
`sysstat`, `mercurial`, `delta`, `lz4`, `ncurses-utils`, `micropython`, `qrencode`, `csvlens`,
`cloc`, `hashcat`, `john`, `hydra`, `openvpn`, `mtr`, `dog`, `staticcheck`, `astyle`,
`clang-tools`, `lldb`, `llvm`, `elfutils`, `chrpath`, `pax`, `squashfs-tools`, `webp`, `xxd`,
`gitleaks`, `git-filter-repo`, `pipx`, `watch`, `shared-mime-info`.

- **pip covers the pure-Python ones** (`httpie`, `yt-dlp`, `meson`, `pipx`): `python-pip` is
  published, and Phase 108 exists to add *packages*, not to repackage PyPI.
- **`btop`, `gptfdisk`, `hw-proto`, `iw`, `iptables` live in `root-packages/`**: they are
  built for a rooted Android, not the unprivileged CodeC prefix, so they are out of scope by
  construction — not by taste.
- **`squashfs-tools`, `pax`** do not exist at the pin; `cpio`/`libarchive`-backed tools are
  the recorded substitute.
- **`tigervnc` is in `x11-packages/`, not absent** — the 2026-10-14 search that "killed" it
  looked only at `packages/`. It is K13's root, and that correction is why this census lists
  the directory each name came from.
- **`android-tools` (adb/fastboot)** was considered and left out: it pulls `libprotobuf`,
  `abseil-cpp`, `fmt`, `brotli` and has no use inside a phone IDE talking to itself.
- **The 2026-12-30 addition pass checked and did not take:** `nginx`, `mariadb`,
  `postgresql`, `redis` (server workloads that a phone IDE never runs), `emacs` (the heavy
  alternative to K4's editors), `tor`, `wireguard-tools` and `cronie` (the CLI is inert
  without a service manager or root networking on Android), `neofetch` (deprecated upstream —
  `fastfetch` is in K16 instead) and `yazi` (recorded as K16's heavier file-manager
  alternative to `nnn`). `btop`, `openvpn` and `tcpdump` are **absent from the pinned tree**,
  checked again the same day.

## 5. Sources (fetched this session, 2026-12-30)

1. `https://github.com/termux/termux-packages` at
   `1bbe66903526df2e8af51e704316bc68ede72603` (`TERMUX_PACKAGES_REF` in
   `codec-packages/properties.codec.sh`) — recipe listings and every `build.sh` quoted above.
2. `codec-packages/properties.codec.sh` (this repo) — the 33 published roots, the group
   mechanism, the bootstrap laws.
3. Actions API, run `33669069048` (2026-09-02) — the measured leg durations in §1.
4. `docs/research/TERMINAL_PYTHON_GUI_PACKAGES_RESEARCH_20261014.md` (this repo, truncated
   §2), `docs/roadmaps/PHASE103_108_ROADMAP.md` (truncated K3 row) — the state this file
   repairs.
5. `docs/phases/07-platform-capabilities/chat-phase107/` — `GuiLaunchPolicy.XVNC_BINARY`
   and `GuiReadinessProbe`, the two K13 contract points.

## 6. Open risks, stated once

- **Chunk cost is an estimate until its dispatch.** Every part doc gets the measured number.
- **K13's X11 build** is the first of its kind in CodeC's CI.
- **K11 (rust) is the closest to the ceiling** (libllvm 2 h 15 m + rustc) and has a recorded
  fallback (move it into the `llvm` group).
- **Probe flags on the new cards** are read from upstream documentation; the device smoke
  round is what proves them. A ✓ that never appears is a card defect, not a package defect.
- **`unrar` and `nmap` carry non-standard licences** (recorded above); both are distributed
  unmodified, as Termux does.
- **K16 carries the program's two riskiest single builds next to eight cheap ones**
  (`pandoc`: Haskell; `zig`: size). Its part doc names the split trigger — a leg past ~4 h
  splits the chunk into `k16_additions` + `k16_heavy` — so the 6-hour ceiling is never the
  thing that decides it.

## 7. Pre-flight risk map — the classes that already cost K1 dispatches

Written 2026-12-30 while `k16_heavy` was building, by reading every planned root's `build.sh`
at the pin (137 roots scanned, 136 found; the one miss is the literal string `custom` that the
census text quotes, not a package). The point is to stop discovering these classes one burned
dispatch at a time: K1's six reds were exactly this list showing up unannounced.

### 7.1 `git+` sources — the fish/codeberg class (3 roots)

| Root | Chunk | Git host |
|---|---|---|
| `moreutils` | K2 | `git.joeyh.name` |
| `micro` | K4 | github.com |
| `lua-language-server` | K16 | github.com |

`k16_additions` proved the two github ones build inside the image as-is (run `52775270569`).
`moreutils` is the one to watch: a single-maintainer git host, and K2 is the first chunk that
touches it. **Rule:** if a `git+` fetch fails, move the host — never the commit — exactly as the
fish/codeberg fix did (the revision SHA-1 is what cargo/git verifies).

### 7.2 Single-maintainer download hosts — the zsh `pub/old` class

These roots download from one small host each (the list is from `TERMUX_PKG_SRCURL` at the pin,
minus github/GNU/kernel.org/npm/crates): `zsh` (www.zsh.org — *already hit*, 5.9.2 moved to
`/pub/old`), `mandoc` (mdocml.bsd.lv), `dialog` (invisible-island.net), `which`
(waterlander.net), `unrar` (www.rarlab.com), `ncdu` (dev.yorhel.nl), `pv` (www.ivarch.com),
`moreutils` (above), `rsync` (rsync.samba.org), `lftp` (lftp.yar.ru), `entr` (eradman.com),
`cabextract` (cabextract.org.uk), `git-crypt` (www.agwa.name), `dnsutils` (downloads.isc.org),
`dpkg` (salsa.debian.org), `nmap` (nmap.org), `cmake` (www.cmake.org), `pkg-config`
(pkgconfig.freedesktop.org), `xz`/`dialog` (fossies.org), two `gitlab.com` projects and one
`git.sr.ht` project, `pandoc` (hackage.haskell.org), `rust` (static.rust-lang.org), `zig`
(ziglang.org), `ffmpeg` (www.ffmpeg.org), `poppler` (poppler.freedesktop.org), `sqlite`
(www.sqlite.org).

### 7.3 Superseded releases (found the hard way, run 52800534173)

The live Apache mirror keeps only current releases: the pinned recipe builds
**apr-util 1.6.5**, but `downloads.apache.org/apr/` now serves 1.6.6 and answers
404 for 1.6.5 (upstream termux-packages moved to 1.6.6 as well). Both K9 legs
died there — the last line in each leg's log is the download that never
finished — because `subversion` → `serf` → `apr-util` drags it in.

The fix keeps the pin: `apply-recipe-overrides.sh` rewrites that one SRCURL to
`archive.apache.org/dist/apr/`, which keeps every release, so the same tarball
arrives and `TERMUX_PKG_SHA256` still verifies it. Transport moves, version and
hash do not.

The class generalises: any root whose closure reaches a project that prunes old
releases (Apache, LLVM-style versioned mirrors) will 404 the moment upstream
publishes. The mitigation is already in the tree — a narrow archive-host rewrite
per recipe, fail-loud when the rewrite does not take — and the map records that
`apr-util` is the first instance.

The machine-readable evidence for all of this — version, `SRCURL`, `DEPENDS`,
`BUILD_DEPENDS`, licence and recipe directory per root — is
[`PHASE108_PIN_RECIPE_SCAN_20261230.json`](PHASE108_PIN_RECIPE_SCAN_20261230.json), so a later
chunk can re-check a host without re-reading 136 recipes.

`which` and `dialog` are already in K1 and **did** download, which is why this is a watch-list
and not a rejection list. **Rule (TROUBLESHOOTING §78):** fix a 404 with a narrow, hash-proved
rewrite in `apply-recipe-overrides.sh`; never swap in a mirror whose hash we cannot match.

### 7.3 Exotic build toolchains (3 roots)

`shellcheck` (K10), `ghostscript` (K15) and `pandoc` (K16) build with **`aosp-libs`** — the
Haskell/NDK glue that made `shellcheck` the census' named uncertainty. `ghostscript` joining
that list is new information: K15 is heavier than its estimate implies.

### 7.4 Licences that need the "unmodified" sentence in their part doc (10 roots)

`unrar` (**non-free**), `nmap` (**custom**, NPSL), `lsof` (**custom**), `vim`/`neovim`
(**VIM licence**), `perl`/`exiftool` (**Artistic-2.0**), `ghostscript` (**AGPL-3.0-or-later**),
`imagemagick` (**ImageMagick licence**), `tcl`/`tk` (**custom**, BSD-like), `zsh` (**custom**,
MIT-like), `xkeyboard-config` (HPND/MIT). Every one is redistributed byte-unmodified, as Termux
does; none is linked into CodeC. Usual rule: the part doc names the licence before the chunk is
dispatched, not after.

### 7.5 Recipe location

Four planned roots live in `x11-packages/`, not `packages/`: `tigervnc`, `xorg-server`,
`xorg-xauth`, `xkeyboard-config` — all K13, all already recorded there as that chunk's build
risk. The other 132 come from `packages/`.

