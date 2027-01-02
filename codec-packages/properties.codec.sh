# CodeC overlay for termux-packages/scripts/properties.sh
# GPL-3.0 — keep this file next to the cloned tree.

# Pinned upstream (bump deliberately after reviewing recipe/patch changes).
TERMUX_PACKAGES_REPO="${TERMUX_PACKAGES_REPO:-https://github.com/termux/termux-packages.git}"
# Official master revision inspected for Phase 3 on 2026-08-20.
TERMUX_PACKAGES_REF="1bbe66903526df2e8af51e704316bc68ede72603"

TERMUX_APP_PACKAGE="com.codeci.ide"
TERMUX_BASE_DIR="/data/data/${TERMUX_APP_PACKAGE}/files"
TERMUX_CACHE_DIR="/data/data/${TERMUX_APP_PACKAGE}/cache"
TERMUX_ANDROID_HOME="${TERMUX_BASE_DIR}/home"
TERMUX_APPS_DIR="${TERMUX_BASE_DIR}/apps"
TERMUX_PREFIX="${TERMUX_BASE_DIR}/usr"

# Phase 2 bootstrap package list (Termux recipe names). Do not change the
# published userland-v1 asset without a new clean-device acceptance run.
CODEC_BOOTSTRAP_PACKAGES="
busybox
bash
"

# Phase 3 package-manager bootstrap roots. These are built from source for the
# CodeC prefix before a new bootstrap is published; they are not official
# prebuilt packages and are intentionally separate from userland-v1.
#
# termux-exec is intentionally NOT in this list: the official recipe declares
# TERMUX_PKG_BUILD_DEPENDS="termux-core-static", a prebuilt package that only
# exists on Termux's private build farm, so the recipe can never build in
# CodeC CI (and official com.termux .debs are forbidden). Instead
# build-termux-exec-preload.sh builds the LD_PRELOAD library from the pinned
# public sources (termux-core-package v0.4.0, termux-exec-package v2.5.0)
# with the same toolchain and merges it into the bootstrap archive
# best-effort. The library (lib/libtermux-exec-ld-preload.so, exported as
# LD_PRELOAD by the CodeC shell profile) is what lets dpkg execute shebang
# maintainer scripts under the CodeC prefix on real devices.
#
# libcurl is a build root because the `curl` CLI is its subpackage
# (packages/libcurl/curl.subpackage.sh at the pinned revision): building
# libcurl produces both the libcurl and the curl .debs. Nothing else in the
# manager closure pulls it (apt uses GnuTLS, not OpenSSL), so it must be
# built explicitly. Fresh-device Part B evidence (2026-08-23): the Phase 3
# closure ships none of curl/python3/wget, so `pkg update` died at
# "offline or unable to download CodeC Release metadata (HTTPS required)".
CODEC_PACKAGE_MANAGER_BOOTSTRAP_PACKAGES="
busybox
bash
apt
dpkg
libcurl
"

# Phase 3 bootstrap SEED set (Part B): only the transitive Depends closure
# of these packages is extracted into the bootstrap and recorded in the
# dpkg status DB. The first Phase 3 bootstrap extracted/seeded every built
# .deb — including build tools (doxygen, swig, tcl, tor, …) — bloating the
# archive (~174 MB) and polluting `dpkg -l`; see docs/getting-started/NEXT_STEPS.md Part B.
#
# coreutils and less join the four manager roots because the terminal UX
# expects their alternatives to exist on a fresh device: `pager` must be
# the real GNU less (not only busybox's pager provider), and coreutils
# arrives via apt's dependency chain regardless. nano is NOT seeded — its
# `editor` alternative is wired by the real `pkg install nano` postinst.
#
# curl seeds the HTTPS metadata fetcher the `pkg` frontend needs to fetch
# and SHA-256-verify the repository Release/Release.sha256 before apt runs
# (ShellEnvironment.pkgScript prefers $PREFIX/bin/curl). The curl CLI is
# source-built from the pinned libcurl recipe; its CA bundle
# ($PREFIX/etc/tls/cert.pem from ca-certificates) is already in the
# closure via apt -> libgnutls -> ca-certificates. Python is deliberately
# NOT seeded: it is a far larger closure, and pkg only ever used it as a
# downloader of last resort (fresh-device evidence 2026-08-23: the
# published closure ships no python3 either, and pkg no longer depends on
# it for maintainer-script checks).
CODEC_BOOTSTRAP_SEED_PACKAGES="
busybox
bash
apt
dpkg
coreutils
less
curl
"

# Curated repository roots. The generated repository also contains the exact
# source-built dependency closure; only the generated manifest is a promise
# to users.
#
# Round 1 (Phase 3): nano less coreutils grep sed gawk gzip tar make libmagic.
#
# Round 2 (Phase 4 Part 4.5, 2026-08-24): the most-requested dev-environment
# tools for a C IDE, chosen so the incremental closure stays within the CI
# build budget. Decisions (package list, repository-only scope, recipe
# overrides, deferred items) are recorded in
# docs/phases/02-packages-toolchains/chat-phase4/PART_4_5_CATALOG_EXPANSION.md. New packages are
# repository-only: CODEC_PACKAGE_MANAGER_BOOTSTRAP_PACKAGES and
# CODEC_BOOTSTRAP_SEED_PACKAGES are unchanged, so the bootstrap archive stays
# byte-identical to the published userland-v2-dev assets (verified in CI by
# digest comparison).
#
# Deferred deliberately (round 3 candidates, with reasons):
#   vim      — build dependencies luajit/python/ruby/tcl add 20+ min per arch
#   openssh  — krb5/ldns/termux-auth are heavy; termux-auth needs its own review
#
# Round 3 (Phase 12, 2026-08-30): python + python-pip — the ONE planned CI
# package build (~1–2 h). The python recipe closure (gdbm, openssl, readline,
# ncurses-ui-libs, libsqlite, zstd, …) is built from source for the CodeC
# prefix. python-ensurepip-wheels is a subpackage of python and ships with it;
# python-pip is its own recipe and is added explicitly so `pkg install -y
# python` gives a pip-capable interpreter. Repository-only: the bootstrap seed
# and package-manager roots are unchanged, so the published bootstrap archives
# stay byte-identical (python is installed on demand, like every round-2/3
# package). apply-recipe-overrides.sh excludes the python-tkinter subpackage
# and drops tk from python's build-depends (tk would pull the whole X11
# closure; CodeC has no X11 use for Tkinter — same rationale as the git
# round-2 override).
#
# Round 4 (Phase 20.1, 2026-09-01): language toolchains for the Phase 21
# LanguageRunProfile registry. Research was done against the pinned
# TERMUX_PACKAGES_REF before adding anything — full record in
# docs/phases/02-packages-toolchains/chat-phase20/PART_20_1_TOOLCHAINS.md §7:
#   libllvm  — root recipe for Clang 21 (there is no packages/gcc or
#              packages/clang at the pinned revision: upstream removed the
#              old gcc shim recipe, and clang is a subpackage of libllvm).
#              The clang subpackage ships bin/clang/clang++ AND the driver
#              symlinks bin/gcc, bin/g++, bin/c++, bin/cpp — so
#              `pkg install clang` gives users the `gcc foo.c -o foo` UX.
#              bin/cc is deliberately stripped from the subpackage by
#              apply-recipe-overrides.sh: $PREFIX/bin/cc is the app's own
#              TCC frontend until Phase 21.4 (invariant: never overwrite cc).
#   nodejs   — Node.js 26 runtime (deps: libc++, openssl, c-ares, libicu,
#              libsqlite, zlib, libffi — no X11).
#   npm      — split out of nodejs upstream at 25.3.0-1; added explicitly so
#              `pkg install nodejs npm` gives a package-manager-capable node.
#   php      — PHP 8.5 CLI, trimmed by apply-recipe-overrides.sh: no
#              apache/ldap/pgsql/gd closures (the upstream recipe would
#              otherwise build postgresql, openldap, apache2 and libgd just
#              for extensions a phone IDE never uses). php-fpm/php-sodium
#              subpackages are kept.
#   ruby     — Ruby 3.4 (clean closure: libffi, libgmp, libyaml, openssl…).
#   lua54    — Lua 5.4; the upstream lua54.alternatives postinst is NOT one
#              of the five reviewed allowlisted alternatives packages, so
#              apply-recipe-overrides.sh removes the .alternatives file and
#              ships plain relative bin/lua/bin/luac symlinks instead.
# Repository-only: CODEC_PACKAGE_MANAGER_BOOTSTRAP_PACKAGES and
# CODEC_BOOTSTRAP_SEED_PACKAGES are unchanged, so the published bootstrap
# archives stay byte-identical (CI verifies the digest).
#
# Round 5 (Phase 108.1, 2026-12-30): chunk K1 shell-core — the shell people
# actually live in. Owner row: "the most used and working pkg will be great"
# (2026-10-14), with the order law "the pkg build will be after everything
# ends in other phases". Census verified recipe-by-recipe at the pinned ref
# (docs/research/PHASE108_PACKAGE_CENSUS_20261230.md); the 14 roots are
# `zsh fish bash-completion starship util-linux findutils procps inetutils
# mandoc bc dialog dos2unix which time`.
#
# Review notes for this chunk (apply-recipe-overrides.sh carries the change):
#   zsh — the official recipe lists termux-tools at runtime. termux-tools is
#         the official Termux command set: it installs its own `pkg` wrapper,
#         termux-change-repo, the motd and pulls termux-am/termux-am-socket/
#         termux-core/termux-exec. CodeC writes its own `pkg` frontend into
#         $PREFIX/bin and must never let a package own or repoint it, so the
#         one dependency is dropped (the same, already-reviewed shape as
#         bash's termux-tools removal).
#   fish — depends on bc and mandoc, which are roots of this same chunk, so
#         the leg builds its closure once. bash-completion ships files only
#         and therefore has no card (catalog noCard, with the reason there).
#
# A chunk's roots live ONLY in its group until the chunk publishes; the commit
# that publishes a chunk moves them into this list. That keeps this list = the
# published promise (the public website's package table is checked for exact
# equality against it, web_docs/chat-web9/checks/check_site.py, so the site can
# never claim a package the repository does not have).
# The published promise, in website-table order: base, llvm and langs first,
# then each Phase 108 chunk appended in the order its build went green
# (K1 shell core — run 52743231194, 38m22s x86_64 / 54m36s aarch64).
# Comments cannot live inside the string: every consumer splits it into roots.
CODEC_REPOSITORY_PACKAGES="
nano
less
coreutils
grep
sed
gawk
gzip
tar
make
libmagic
git
wget
bat
ripgrep
fd
htop
tmux
tree
patch
diffutils
zstd
m4
autoconf
automake
libtool
python
python-pip
libllvm
nodejs
npm
php
ruby
lua54
zsh
fish
bash-completion
starship
util-linux
findutils
procps
inetutils
mandoc
bc
dialog
dos2unix
which
time
"

# Build-job split (Phase 20.1, after the 360-minute job ceiling killed
# dispatches 33506104710 and 33547475854): one 6h-capped GitHub job cannot
# compile all roots any more, so the workflow matrix fans out into one leg
# per GROUP (arch x group). These group variables are the single source of
# truth — build-package-repository.sh resolves the matrix group name through
# them, the workflow resolves the dispatchable group names from this file,
# and codec-packages/tests/test_ci_guardrails.py guards that their union is
# exactly CODEC_REPOSITORY_PACKAGES with empty pairwise overlap. Phase 108
# adds one group per chunk (K1…K15); a chunk is dispatched alone and merged
# with the published legs, so no leg ever approaches the ceiling.
#
#   base  — the round 1–3 catalog (fits easily: round 3 measured ~2h) and
#           the only leg that also builds/validates/uploads the Phase 3
#           bootstrap archive.
#   llvm  — libllvm alone: the long pole even after the D10 backend trim.
#   langs — the round-4 language runtimes sharing one closure (libicu is
#           built once for nodejs+php here; npm is arch-independent).
CODEC_REPOSITORY_GROUP_BASE="
nano
less
coreutils
grep
sed
gawk
gzip
tar
make
libmagic
git
wget
bat
ripgrep
fd
htop
tmux
tree
patch
diffutils
zstd
m4
autoconf
automake
libtool
python
python-pip
"

CODEC_REPOSITORY_GROUP_LLVM="
libllvm
"

CODEC_REPOSITORY_GROUP_LANGS="
nodejs
npm
php
ruby
lua54
"

# Phase 108.1 — chunk K1 shell-core (14 roots). One chunk per leg: a dispatch
# of groups=k1_shell_core builds exactly these and nothing else; publishing
# merges them with the base/llvm/langs legs so the repository stays complete.
CODEC_REPOSITORY_GROUP_K1_SHELL_CORE="
zsh
fish
bash-completion
starship
util-linux
findutils
procps
inetutils
mandoc
bc
dialog
dos2unix
which
time
"


# K2 · archives and compression — 5 roots. The census' K2 (14) was split after
# five identical red legs in one run family (52815993366, 52828776423): the leg
# carried Perl-from-source, Go and Rust in a single closure and died while
# downloading GNU parallel, with 84 GB still free, so the chunk was too wide to
# read, not out of disk. Archives first: they need no toolchain.
CODEC_REPOSITORY_GROUP_K2_FILES_COMPRESSION="
zip
unzip
7zip
unrar
liblzma"

# K2 · text and search — 7 roots (the second half of the split).
# parallel and moreutils moved to k2_perl_deferred: they are the only
# roots in the program that force a from-source perl rebuild, and that
# rebuild is what kills the leg (six rounds, both arches).
CODEC_REPOSITORY_GROUP_K2_TEXT_SEARCH="
jq
yq
fzf
zoxide
eza
ncdu
pv"

# K2 · deferred: the roots whose closure rebuilds perl from source.
# Registered so nothing is lost and the census stays countable, but not
# dispatched: the leg dies inside perl's install on both arches with the
# log ending at a curl progress bar (52815993366, 52828776423,
# 52834838476, 52840389396, 52844791345). Diagnose perl on its own
# recording before this group is ever published.
CODEC_REPOSITORY_GROUP_K2_PERL_DEFERRED="
parallel
moreutils
exiftool
perl"
# K3 · network · ssh — 14 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K3_NETWORK_SSH="
openssh
rsync
aria2
lftp
socat
websocat
mosh
dnsutils
netcat-openbsd
whois
nmap
traceroute
iperf3
sshpass"
# K4 · editors and pagers — 8 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K4_EDITORS="
vim
neovim
micro
most
ne
joe
mg
mc"
# K5 · build tools — 8 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K5_BUILD_TOOLS="
cmake
ninja
pkg-config
bison
flex
ccache
gettext
binutils"
# K6 · source intelligence and generators — 8 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K6_SOURCE_INTELLIGENCE="
ctags
cscope
global
doxygen
swig
re2c
patchelf
indent"
# K7 · debug and watch — 7 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K7_DEBUG_WATCH="
gdb
strace
ltrace
lsof
psmisc
inotify-tools
entr"
# K8 · archives and disks — 6 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K8_ARCHIVES_DISKS="
cpio
cabextract
unar
e2fsprogs
parted
mtools"
# K9 · git extras — 6 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K9_GIT_EXTRAS="
tig
hub
git-crypt
subversion
gitui
lazygit"
# K10 · languages and the JVM — 9 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K10_LANGUAGES_JVM="
lua51
guile
golang"

# K10 · the two JVMs — split out on 2026-12-30 so a failed leg names one
# cause: openjdk builds are the aosp-libs class (long, and they carried
# their own postinst in the recipe until it was stubbed).
CODEC_REPOSITORY_GROUP_K10_JVM_HEAVY="
libsndfile
openjdk-17
openjdk-21
kotlin
plantuml"

# K10 · shellcheck, with the stub library it links against. It fails to LINK in
# our fresh prefix — "ld.lld: error: unable to find library
# -landroid-posix-semaphore" (run 52853390474) — because the termux bootstrap
# normally carries that library and this pipeline rebuilds everything into an
# empty prefix. Editing the recipe to add a build dependency was tried and broke
# the whole tree's buildorder (run 52865693790), so the library is a root of this
# group instead: built first in the same leg, present in the prefix when cabal
# links, no recipe touched. aosp-libs is there for the same reason: the GHC rts
# links a whole family of android stubs (-landroid-utimes was the next one to go
# missing, run 52874266450) and aosp-libs is what provides them in a normal
# termux build. Neither library has a command line, hence their noCard reasons.
CODEC_REPOSITORY_GROUP_K10_SHELLCHECK="
aosp-libs
libandroid-posix-semaphore
libandroid-utimes
shellcheck"

# K11 · rust — 1 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K11_RUST="
rust"
# K12 · Go and Rust command-line tools — 10 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K12_GO_RUST_CLIS="
gh
git-lfs
shfmt
glow
lf
age
rclone
restic
dust
tokei"
# K13 · Python GUI (X11) — 6 roots (Phase 108 census), dispatched as two groups.
# The whole chunk ran past the job ceiling on aarch64: tcl and tk build, then the
# two X servers and the VNC server take the leg over six hours and it is
# cancelled with no failure to read (run 53106266542, 13:22Z). The toolkit half
# and the server half are separate dispatches now, exactly like K2's split.
CODEC_REPOSITORY_GROUP_K13_PYTHON_GUI="
tcl
tk
xkeyboard-config"
CODEC_REPOSITORY_GROUP_K13_DESKTOP_SERVERS="
tigervnc
xorg-xauth"
# xorg-server takes a leg of its own: with it, the desktop half was cancelled at
# the six-hour ceiling on x86_64 after aarch64 had only just fit (5h34m) — runs
# 53106266542 and 53145682810.
CODEC_REPOSITORY_GROUP_K13_XORG_SERVER="
xorg-server"
# K14 · media — 6 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K14_MEDIA="
ffmpeg
sox
mediainfo
atomicparsley
libwebp"
# K15 · documents and the web — 9 roots (Phase 108 census).
CODEC_REPOSITORY_GROUP_K15_DOCS_WEB="
qpdf
poppler
ghostscript
lynx
w3m
tidy
libxml2
xmlstarlet
html2text"
# K16 · additions (Phase 108, 2026-12-30, owner-requested): eight tools the
# census left out, three of them "root promotions" of packages the repository
# ALREADY ships as dependencies (git pulls libcurl, wget/git/python pull
# openssl, python pulls libsqlite) — so `pkg install curl sqlite3 openssl`
# already worked, but they had no card and no coverage guarantee. Promoting
# them makes that visible instead of accidental. Like every chunk group these
# roots are NOT published until their publish commit moves them.
#
# Split into two dispatch groups on 2026-12-30, BEFORE the first dispatch, from
# reading the recipes at the pin rather than from a red leg:
#   * imagemagick lists 36 runtime dependencies (ghostscript, graphviz, djvulibre,
#     libheif, libjxl, gdk-pixbuf, …);
#   * fastfetch's BUILD_DEPENDS pulls imagemagick, chafa, freetype, glib, dbus and
#     the X11/GL header packages (libxcb, libxrandr, mesa-dev, vulkan-headers);
#   * pandoc is a cabal/Haskell build (aosp-libs), the shellcheck risk class;
#   * zig builds zig-bootstrap from source.
# Those four stay together because fastfetch depends on imagemagick, so building
# them apart would build imagemagick twice.
CODEC_REPOSITORY_GROUP_K16_ADDITIONS="
libcurl
openssl
libsqlite
nnn
screen
lua-language-server"
CODEC_REPOSITORY_GROUP_K16_HEAVY="
imagemagick
fastfetch
pandoc
zig"


# Development channel URL. CI/release automation may override this; the app
# never falls back to an official Termux repository.
#
# Phase 109: the channel outgrew GitHub Pages (1 GB soft limit, the artifact
# reached 1,092,662,725 bytes) and moved to an object store split into family
# repositories. A build downloads dependencies, and every dependency of every
# root lives in `core`, so `CODEC_APT_PUBLIC_URL` — the same variable the publish
# and website workflows read — turns this into the core family. Unset means the
# old single tree, i.e. nothing changes until the store exists.
if [ -n "${CODEC_APT_PUBLIC_URL:-}" ]; then
  _codec_prefix="${CODEC_APT_S3_PREFIX:-apt}"
  _codec_prefix="${_codec_prefix#/}"
  _codec_prefix="${_codec_prefix%/}"
  CODEC_PACKAGE_REPOSITORY_URL="${CODEC_PACKAGE_REPOSITORY_URL:-${CODEC_APT_PUBLIC_URL%/}/${_codec_prefix}/core}"
  unset _codec_prefix
fi
CODEC_PACKAGE_REPOSITORY_URL="${CODEC_PACKAGE_REPOSITORY_URL:-https://pabi277.github.io/CodeC/dev}"
CODEC_PACKAGE_REPOSITORY_SUITE="stable"
CODEC_PACKAGE_REPOSITORY_COMPONENT="main"
