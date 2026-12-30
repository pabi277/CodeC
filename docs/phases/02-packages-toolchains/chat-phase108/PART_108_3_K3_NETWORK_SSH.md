# CodeC Phase 108.3 — K3 network · ssh (14 roots)

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"start phase 108"*)
> **Roots (14):** `openssh` `rsync` `aria2` `lftp` `socat` `websocat` `mosh` `dnsutils`
> `netcat-openbsd` `whois` `nmap` `traceroute` `iperf3` `sshpass`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K3

## First move: evidence, not code

**The roadmap's K3 row is truncated in the repository** (`PHASE103_108_ROADMAP.md` line 140
stops inside the row at `whois` with a literal `…[truncated 3881 chars]` marker), so the
chunk's last four roots existed nowhere. They are now **`nmap` `traceroute` `iperf3`
`sshpass`**, each verified against the pinned tree this session, and the row is repaired in
the roadmap. Read from the recipes:

- `openssh` — `TERMUX_PKG_DEPENDS="krb5, ldns, libandroid-support, libedit,
  openssh-sftp-server, openssl, termux-auth, zlib"`, and its `auth-passwd.c.patch` genuinely
  routes password auth through `termux-auth`. That package is GPL-3.0, **built from source
  here** (no official `.deb` is ever installed), and its `login`/`passwd` shims are recorded
  as a reviewed edge rather than removed — unlike `termux-tools`, it owns no `pkg`.
- `openssh` also links `$PREFIX/var/service/sshd{,/log}/run` symlinks to
  `$PREFIX/share/termux-services/svlogger`; `termux-services` is only a *suggestion*, so the
  links dangle harmlessly. Recorded, not patched — no maintainer script is involved.
- `nmap` is `TERMUX_PKG_LICENSE="custom"` (Nmap NPSL: unmodified redistribution), `dnsutils`
  is MPL-2.0. Both recorded in the census.
- `websocat`, `socat`, `iperf3`, `traceroute`, `sshpass`, `whois` are small C builds;
  `aria2`, `lftp`, `mosh`, `rsync` are the chunk's middle weight.

## The motion

Roots + `CODEC_REPOSITORY_GROUP_K3_NETWORK_SSH` → 14 cards + 14 snapshot rows → host suite →
one dispatch (estimated 45–75 min/arch) → publish with every group in the pool → device smoke
round.

## Cards and probes (written 2026-12-30)

Thirteen of the fourteen roots get a card; the probe is the tool's own version flag, taken from
the five the card schema allows:

| Root | Binary | Probe | Note |
|---|---|---|---|
| `openssh` | `ssh` | `-V` | the deb is `openssh`, the client is `ssh` |
| `rsync` `lftp` `nmap` `whois` `iperf3` `traceroute` `websocat` | same | `--version` | |
| `aria2` | `aria2c` | `--version` | binary differs from the package name |
| `socat` `sshpass` | same | `-V` | they print version only with `-V` |
| `dnsutils` | `dig` | `-v` | `dig -v` prints the BIND version |
| `mosh` | `mosh` | `--version` | checked in `scripts/mosh.pl`: `--version   version and copyright information` |

**`netcat-openbsd` gets a `noCard` reason**: OpenBSD's `nc` has no version switch at all (`-h`
prints usage), and the schema allows only the five version flags.

## Exit condition## Exit condition

`pkg install` of the 14 roots succeeds on device; smoke below passes; every card's ✓ appears.
**A `ssh` login to a real host is not part of the exit** — it needs a server the owner owns;
the row is listed as owner-optional.

## Tests (plan)

- Device smoke: `ssh -V`, `rsync --version`, `aria2c --version`, `lftp -v`,
  `socat -V`, `websocat --version`, `mosh --version`, `dig -v`, `nc -h`,
  `nmap --version`, `traceroute --version`, `iperf3 --version`, `sshpass -V`.
- Host: `test_package_display.py`, `test_ci_guardrails.py`; the chunk adds no override, so
  no new override fixture is owed (the review above is the record).
- Re-measure the leg duration into this part's record.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically.
- `sshfs`, `tcpdump`, `openvpn`, `mtr`, `dog` and `hydra` do not exist at the pinned ref
  (checked, census §4); `tigervnc-viewer` is not a substitute for any of them.
