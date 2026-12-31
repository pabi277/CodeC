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

## Chunks that are green and have a run to point at

| Chunk | Group | `source_run_id` | Leg durations |
|---|---|---|---|
| K1 | `k1_shell_core` | `52743231194` | 38m / 55m |
| K2 archives | `k2_files_compression` | see PART_108_2 | 12m / 15m |
| K2 text | `k2_text_search` | see PART_108_2 | 19m / 20m |
| K5 | `k5_build_tools` | `52878348720` | 49m / 72m |
| K6 | `k6_source_intelligence` | `52880434874` | 57m / 48m |
| K7 | `k7_debug_watch` | `52853390474` | 105m / 106m |
| K9 | `k9_git_extras` | `52819680152` | 37m / 51m |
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
| K3 network/ssh | two source hosts timed out (`archive.hadrons.org`, `kerberos.org`); krb5 now comes from `web.mit.edu`, retries resume |
| K4, K8, K11, K13, K14, K15 | dispatched 2026-12-31 03:11–03:12, no leg finished yet |
| K10 languages | aarch64 green; x86_64 leg was still building |
| K10 JVM heavy | pulseaudio cannot find `sndfile`; the `built:` annotation will say whether `libsndfile` was ever built |
| K10 shellcheck | dependency now declared (posix-semaphore + utimes); re-dispatched |
| K16 heavy | never finished a leg — the `imagemagick` closure is 36 deep |
| K2 perl deferred | `perl`'s own build is the fault; `parallel`, `moreutils`, `exiftool` wait with it |
