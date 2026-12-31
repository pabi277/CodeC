# CodeC Phase 108.16 — K16 additions (10 roots)

> **Status:** 🚧 `k16_additions` ✅ BUILD GREEN (run `52775270569`: aarch64 29m11s, x86_64
> 33m52s — six roots on both arches); `k16_heavy` in flight. The owner's addition pass, taken
> **before** any of it was built. **Cost:** `[package]` · **Effort:** M · **Gate:**
> K1..K15's motion (each chunk's own owner command) + the owner's word for this chunk
> **Roots (10):** `imagemagick` `fastfetch` `nnn` `screen` `lua-language-server` `libcurl`
> `openssl` `libsqlite` `pandoc` `zig`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K16
> **Groups (two dispatches):** `CODEC_REPOSITORY_GROUP_K16_ADDITIONS` (6) and
> `CODEC_REPOSITORY_GROUP_K16_HEAVY` (4) in `codec-packages/properties.codec.sh`

## Why this chunk exists

On 2026-12-30 the owner asked what was still missing from the 126-root plan and then named the
additions himself: *"add imagemagick, fastfetch, nnn, screen, lua-language-server + root
promotions libcurl, openssl, libsqlite, pandoc and zig"*. Adding names to a chunk that has
already been built costs a rebuild; adding them before costs nothing — so the group is
registered now, and the part doc, census and guardrail test carry the exact ten names so
nobody can quietly change them later.

## The three kinds of root in one chunk

1. **Root promotions (3): `libcurl`, `openssl`, `libsqlite`.**
   These are *already* in the published repository as **dependencies** — `git` depends on
   `libcurl`, `git`/`wget`/`python` on `openssl`, `python` on `libsqlite` — so
   `pkg install curl sqlite3 openssl` already worked on the owner's phone (`curl` and `sqlite`
   are subpackages of `libcurl`/`libsqlite`). Verified at the pin:
   `packages/libcurl/curl.subpackage.sh`, `packages/libsqlite/sqlite.subpackage.sh`
   (*"Command line shell for SQLite"*), `packages/openssl` (1:3.6.3).

   **Corrected by reading the catalog, not by assuming:** the app's cards key on the **deb
   name**, not the root (`generate-repository.py` copies the card whose `package` equals a deb
   in the pool). So `curl` and `sqlite` already had cards *and* snapshot rows before this
   chunk; `openssl` was the one missing. What the promotions actually buy is the coverage gate,
   the site-table row and the publish promise for the library roots — plus `openssl`'s card,
   written in this chunk. `libcurl` and `libsqlite` go into `noCard` with the reason that their
   CLI is carded under the subpackage name, the same shape as `libmagic`→`file`.
2. **Five small tools (5): `imagemagick`, `fastfetch`, `nnn`, `screen`, `lua-language-server`.**
   `imagemagick` is the biggest real capability gap left (`convert`/`mogrify` on the device);
   `fastfetch` replaces the deprecated `neofetch`; `nnn` is the TUI file manager the owner
   picked over the heavier `yazi`; `screen` is the multiplexer for people who do not want
   `tmux`; `lua-language-server` is the LSP the editor can use for Lua, the same shape as the
   CSS/JSON servers Phase 106 ships.
3. **Two heavy builds (2): `pandoc`, `zig` — and the split happened before the first dispatch,
   on evidence rather than on a red leg.** Reading every recipe at the pin showed the heavy
   half is bigger than the owner's list suggests and, importantly, that `fastfetch` depends on
   `imagemagick` (so they belong together) while `imagemagick` alone pulls **36 runtime
   dependencies** (ghostscript, graphviz, djvulibre, libheif, libjxl, gdk-pixbuf, …) and
   `fastfetch`'s build pulls the X11/GL header packages (`libxcb`, `libxrandr`, `mesa-dev`,
   `vulkan-headers`). So the chunk is **two dispatch groups**:

   - `k16_additions` — `libcurl openssl libsqlite nnn screen lua-language-server`
     (~30–60 min/arch; proves the three promotions and the three small tools)
   - `k16_heavy` — `imagemagick fastfetch pandoc zig`
     (`pandoc` is cabal/Haskell with `aosp-libs`, the `shellcheck` risk class; `zig` builds
     `zig-bootstrap`; the measured number lands here after its own dispatch)

   A heavy root that cannot build inside budget is deferred **with its reason in this doc**,
   never silently dropped.

   Two edges worth naming: `screen` depends on **`termux-auth`** (the GPL-3 source-built package
   K3 needs for `openssh`, so the two chunks share it), and `lua-language-server` builds from a
   **git** source on github.com — the same shape as the fish/codeberg fix, and a source that
   must be re-checked if the pin moves.

## What was written in the repository for this chunk (2026-12-30)

- **8 cards** in `codec-packages/catalog/codec-package-display.json`: `openssl`, `nnn`,
  `screen`, `lua-language-server`, `imagemagick`, `fastfetch`, `pandoc`, `zig` — each with one
  binary and one probe flag from the fixed list (`openssl version`, `nnn -V`, `screen -v`,
  `lua-language-server --version`, `magick -version`, `fastfetch --version`,
  `pandoc --version`, `zig version`). No card carries a command; the schema forbids it.
- **8 snapshot rows** in `codec-package-snapshot.json` with the versions read at the pin
  (`openssl` 3.6.3 with the epoch stripped, `nnn` 5.3, `screen` 5.0.2,
  `lua-language-server` 3.19.1, `imagemagick` 7.1.2.29, `fastfetch` 2.67.1, `pandoc` 3.10.1,
  `zig` 0.16.0). `readOn` is left at 2026-12-23: those are the older rows' date, and bumping it
  would claim a re-read that did not happen.
- **`noCard` reasons** for `libcurl` and `libsqlite` (library roots; the CLI is carded as
  `curl`/`sqlite`) — required the moment those roots are added to the published list.
- **No recipe override was needed** for `k16_additions`: `screen`'s `termux-auth` edge and
  `lua-language-server`'s github git source both built inside the image as-is (run
  `52775270569`).

## The motion (same as every chunk)

Implement (cards for the ten, snapshot rows, any recipe override) → **two dispatches**
(`-f groups=k16_additions` then `-f groups=k16_heavy`, `publish=false` each) → both arch legs
green → publish in the batch that carries it → **device smoke round**:

```
pkg install imagemagick fastfetch nnn screen lua-language-server libcurl openssl libsqlite pandoc zig
convert -version && convert logo.png -resize 128x128 small.png
fastfetch --version ; nnn -V ; screen -v ; lua-language-server --version
curl --version ; openssl version ; sqlite3 :memory: '.databases'
pandoc --version ; printf '# hi\n' | pandoc -f markdown -t html ; zig version
```

Estimated 30–60 min/arch for `k16_additions`; `k16_heavy` gets its own measured number
(written here after that dispatch) — and both legs of K1 measured 38m22s / 54m36s for 14
roots *including* the ≈11-minute builder image, which is the calibration these estimates sit on.

## Dispatch log

| # | Run | Group | Outcome |
|---|-----|-------|---------|
| 1 | `52775270569` | `k16_additions` | ✅ **both legs green** — aarch64 29m11s, x86_64 33m52s. `libcurl`, `openssl`, `libsqlite` (the three promotions), `nnn`, `screen`, `lua-language-server`. No recipe override was needed: the `termux-auth` edge on `screen` and the github git source on `lua-language-server` both built inside the image as-is. |
| 2 | `52775290006` | `k16_heavy` | dispatching in parallel with #1; `imagemagick` + `fastfetch` + `pandoc` + `zig`. |

Cost note the split earned: 29–34 minutes for the six light roots is the same order as K1's
14, which says the heavy half really would have decided the chunk on its own.

## Exit condition

Both arch legs green; the publish batch that carries K16 signs a repository containing all ten
roots plus their subpackages; the ten cards show ✓ after the device round; the measured leg
duration replaces the estimate above.

## Deferred / rejected with reasons

- **`yazi`** — the heavier Rust file-manager alternative to `nnn`; recorded in the census
  instead of built twice.
- **`neofetch`** — deprecated upstream; `fastfetch` is this chunk's answer.
- **`btop`, `openvpn`, `tcpdump`** — absent from the pinned tree (checked 2026-12-30), so they
  cannot be roots at all.
- **`wireguard-tools`, `cronie`, `termux-services`** — the CLIs are inert without a service
  manager or root networking on Android; out of scope for a phone IDE, recorded in the census
  so the next phase does not re-litigate them.
- **`nginx`, `mariadb`, `postgresql`, `redis`, `emacs`, `tor`** — heavy and marginal for this
  product; recorded, not built.
