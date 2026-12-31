# CodeC Phase 108.12 — K12 — Go and Rust command-line tools

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** M · **Gate:** 103–107 merged (✅ 2026-12-30) + owner command (✅ *"Read all the documents and start phase 108"*)
> **Roots (10):** `gh` `git-lfs` `shfmt` `glow` `lf` `age` `rclone` `restic` `dust` `tokei`
> **Census:** [`PHASE108_PACKAGE_CENSUS_20261230.md`](../../../research/PHASE108_PACKAGE_CENSUS_20261230.md) §3 K12 (written 2026-12-30; every name verified against the pinned ref `1bbe6690`)

## First move: evidence, not code

The modern CLI set: GitHub CLI work outside the panel, LFS, shell formatting, Markdown rendering, a file manager, encryption (`age`), cloud sync (`rclone`), backups (`restic`) and two measurement tools. Read at the pin: all ten are `go build` or a single `cargo` build with no runtime closure worth naming.

Every root name was matched against the pinned upstream tree this session (`git ls-tree` over `packages/`, `x11-packages/`, `root-packages/` at `1bbe66903526df2e8af51e704316bc68ede72603`), and each recipe's `TERMUX_PKG_NAME` was read to prove the deb is named after the recipe. Dependencies, licences and the heavy edges below are `git show` reads of those `build.sh` files.

## The review this chunk owes

**`age` and `restic` are the security-relevant pair**: they encrypt/back up user data, so the review asserts no maintainer script, no network listener and no writing outside `$HOME`. `gh` is the GitHub CLI; it authenticates with the user's own token through its own config file, never through CodeC's KeyStore.

## The motion

Add the roots + `CODEC_REPOSITORY_GROUP_K12` in `properties.codec.sh` → recipe-override/security review → one card per root in `codec-packages/catalog/codec-package-display.json` **and** the matching `codec-package-snapshot.json` row (Phase 106 makes the display file the only author of cards, and `test_package_display.py` refuses a published root without text) → `python3 -m unittest discover -s codec-packages/tests` green locally → one CI dispatch (2 arch legs, target ≪ 6 h/arch) → publish (the coverage gate needs every group in the pool) → device smoke round.

## Dispatch log

| Run | Result |
|---|---|
| `52853390474` | 🔴 every root built (`termux - build of 'tokei' done`), then **our own gate** refused gh's deb: `maintainer scripts are not allowed: postinst` |
| **`52858003882`** | 🟢 **both arches** — aarch64 18m53s, x86_64 20m43s |

The first red is the most instructive one this phase has produced: ten roots compiled and the
failure was in `generate-repository`, not in a recipe. `gh`'s recipe defines its own
`termux_step_create_debscripts`, which beats the shared stub because the recipe is sourced last,
and `repository_lib.validate_control_scripts` permits maintainer scripts only for the five
reviewed update-alternatives packages. The stub now lives at the end of each offending recipe,
with its consequence written beside it (gh and pandoc lose install-time completions; ffmpeg loses
an advisory self-test; openjdk-17/21 skip legacy alternatives cleanup; openssh loses `var/empty`,
`~/.ssh` and host-key generation, so `sshd` needs `ssh-keygen -A` once while the client — the
card's `ssh -V` probe — is untouched).

## Exit condition

`pkg install` of the K12 roots succeeds on the owner's phone; the smoke round below passes; every new card shows a ✓ backed by its probe. A red chunk is fixed for-cause, never papered over. The measured leg duration replaces the estimate in this doc.

## Tests (plan)

- Per-root smoke script on device: the binary exists and answers its probe flag (`$PREFIX/bin/<binary> <flag>`), plus the smoke commands above.
- Host suite: `test_package_display.py` (a card for every root, or a `noCard` reason), `test_ci_guardrails.py` (group union = full list, no overlap, dry-run resolution), and the recipe-override tests for anything this chunk changes.
- CI: both arch legs green; the dispatch's own run id goes in this doc.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically once the manifest carries their text.
- Names that look obvious but do not exist at the pinned ref are listed, with reasons, in the census §4 — this chunk does not re-litigate them.
