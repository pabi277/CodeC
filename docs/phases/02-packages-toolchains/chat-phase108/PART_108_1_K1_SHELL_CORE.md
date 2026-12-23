# CodeC Phase 108.1 — K1 shell-core (14 roots)

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged + owner command
> **Roots:** `zsh` `fish` `bash-completion` `starship` `util-linux` `findutils` `procps`
> `inetutils` `mandoc` `bc` `dialog` `dos2unix` `which` `time`

## First move: evidence, not code

Roadmap `PHASE103_108_ROADMAP.md` §Phase 108, K1 row (names verified at pinned ref
`1bbe6690`, 2026-08-20). Phase 104.1 closed the login-shell story; K1 gives the shell
something to live in. Recipe-override/security review runs before any dispatch.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K1_SHELL_CORE` in `properties.codec.sh` → override
review → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish → device smoke round.

## Exit condition

`pkg install` of the K1 roots succeeds on device; smoke: `zsh -c exit`, `man ls` renders.

## Tests (plan)

Per-root smoke script (binary exists + `--version`-class probe) run on device; CI leg green
for both architectures. Re-measure the leg duration into this part's record.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically.
