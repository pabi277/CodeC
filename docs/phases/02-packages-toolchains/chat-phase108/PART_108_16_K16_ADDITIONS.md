# CodeC Phase 108.16 — K16 additions (10 roots)

> **Status:** 📋 CENSUS WRITTEN + GROUP REGISTERED (2026-12-30) — the owner's addition pass,
> taken **before** any of it was built. **Cost:** `[package]` · **Effort:** M · **Gate:**
> K1..K15's motion (each chunk's own owner command) + the owner's word for this chunk
> **Roots (10):** `imagemagick` `fastfetch` `nnn` `screen` `lua-language-server` `libcurl`
> `openssl` `libsqlite` `pandoc` `zig`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K16
> **Group:** `CODEC_REPOSITORY_GROUP_K16_ADDITIONS` in `codec-packages/properties.codec.sh`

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
   are subpackages of `libcurl`/`libsqlite`). Promoting them changes nothing about the
   artifacts and everything about the promise: a card, a probe, the coverage gate, and a row in
   the site's package table. Verified at the pin: `packages/libcurl/curl.subpackage.sh`,
   `packages/libsqlite/sqlite.subpackage.sh` (*"Command line shell for SQLite"*),
   `packages/openssl` (1:3.6.3).
2. **Five small tools (5): `imagemagick`, `fastfetch`, `nnn`, `screen`, `lua-language-server`.**
   `imagemagick` is the biggest real capability gap left (`convert`/`mogrify` on the device);
   `fastfetch` replaces the deprecated `neofetch`; `nnn` is the TUI file manager the owner
   picked over the heavier `yazi`; `screen` is the multiplexer for people who do not want
   `tmux`; `lua-language-server` is the LSP the editor can use for Lua, the same shape as the
   CSS/JSON servers Phase 106 ships.
3. **Two heavy builds (2): `pandoc`, `zig` — flagged, not smuggled.** `pandoc` is a **Haskell**
   build, the same risk class as `shellcheck` in K10; `zig` is a large toolchain with large
   artifacts. **Split trigger, recorded now:** if the leg passes ~4 h/arch, the chunk splits
   into `k16_additions` (the eight small roots) and `k16_heavy` (`pandoc`, `zig`) — the
   `llvm`/`rust` isolation precedent — rather than approaching the 6-hour job ceiling. A heavy
   root that cannot build inside budget is deferred **with its reason in this doc**, never
   silently dropped.

## The motion (same as every chunk)

Implement (cards for the ten, snapshot rows, any recipe override) → one dispatch
(`gh workflow run … -f groups=k16_additions -f publish=false`) → both arch legs green → publish
in the batch that carries it → **device smoke round**:

```
pkg install imagemagick fastfetch nnn screen lua-language-server libcurl openssl libsqlite pandoc zig
convert -version && convert logo.png -resize 128x128 small.png
fastfetch --version ; nnn -V ; screen -v ; lua-language-server --version
curl --version ; openssl version ; sqlite3 :memory: '.databases'
pandoc --version ; printf '# hi\n' | pandoc -f markdown -t html ; zig version
```

Estimated 40–70 min/arch for the eight small roots, +30–60 min for `pandoc`, +20–40 min for
`zig` — i.e. ~1.5–3 h/arch, comfortably inside the ceiling on the measured K1 numbers
(38m22s / 54m36s for 14 roots including the ≈11-minute builder image).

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
