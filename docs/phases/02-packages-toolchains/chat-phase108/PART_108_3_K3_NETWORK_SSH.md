# CodeC Phase 108.3 — K3 network·ssh (14 roots)

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged + owner command
> **Roots:** `openssh` `rsync` `aria2` `lftp` `socat` `websocat` `mosh` `dnsutils`
> `netcat-openbsd` `whois` *(remaining names: roadmap row truncated at K3 — complete at dispatch)*

## First move: evidence, not code

Roadmap `PHASE103_108_ROADMAP.md` §Phase 108, K3 row. **Honest gap:** the roadmap file ends
mid-K3 row — the last four root names are not recorded anywhere in the repo. First move at
dispatch: complete the K3 census against pinned ref `1bbe6690` before any group entry.

## The motion

Complete the census → add roots + `CODEC_REPOSITORY_GROUP_K3_NETWORK_SSH` in
`properties.codec.sh` → override review → one CI dispatch (2 arch legs, target ≪ 6 h/arch)
→ publish → device smoke round.

## Exit condition

`pkg install` of the K3 roots succeeds on device; smoke: `ssh -V`, `rsync --version`,
`mosh --version`, `dig` against a local resolver.

## Tests (plan)

Per-root smoke script (binary exists + `--version`-class probe) run on device; CI leg green
for both architectures. Re-measure the leg duration into this part's record.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically.
