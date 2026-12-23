# CodeC Phase 108.15 — K15 (census pending)

> **Status:** 📋 PLANNED · **Cost:** `[package]` · **Effort:** TBD · **Gate:** 103–107 merged + owner command
> **Roots:** census pending — the roadmap table ends at K3; names are written here at dispatch,
> verified against pinned ref `1bbe6690`.

## The motion

Census → add roots + one `CODEC_REPOSITORY_GROUP_<NAME>` in `properties.codec.sh` →
recipe-override/security review → one CI dispatch (2 arch legs, target ≪ 6 h/arch) →
publish → device smoke round (every root's binary runs).

## Exit condition

`pkg install <roots>` succeeds on device; smoke tests pass; a red chunk is fixed for-cause,
never papered over. Per-chunk re-measure of the leg duration is recorded here. This is the
last chunk: Phase 108 closes when its smoke record is written, and the series hands over to
the UI reskin phase.

## Deferred / rejected with reasons

- **No app-side work in this part.** Cards appear via Phase 106 automatically.
