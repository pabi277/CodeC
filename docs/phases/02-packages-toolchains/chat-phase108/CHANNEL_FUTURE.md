# Where the package channel goes from here

This is the plan the owner can read at any time: what the channel is today, what
happens next, what will change when a payment method exists, and what to watch.
It is a living file — the state line at the top is the only part that should need
updating often.

**State, 2026-12-30:** 107 of 140 roots published, 15 publish rows. The channel
cannot publish anything further until the tree has a host that is not GitHub
Pages (see below). The split into family repositories, the signing, the
validation and the client are built and tested; the host is the open item.

## Why the channel has to move at all

GitHub Pages is a website host with a **1 GB soft limit**. The generated apt tree
passed it: the Pages artifact was **1,092,662,725 bytes** at run `53155301182`.
`preserve_packages.py` has refused to compose a site from that artifact ever
since, and it is right to — the failure is the limit, not the packages.

So the channel needs a host sized for packages. Two candidates, and both are
built or being built, because the choice depends on something that is not a
technical question: whether a payment method exists.

## Plan A — today: flat trees in GitHub Releases (no payment method, no new account)

A GitHub release holds files up to 2 GB each and has no 1 GB site limit. Its one
constraint is that release assets live in a **single flat name space** — no
subdirectories — so the repository is published in apt's *flat* shape:

```
Packages  Packages.gz  Release  Release.gpg  InRelease
repository.json  repository.json.sha256  CODEC-REPOSITORY
hello_1.0_aarch64.deb  hello_1.0_x86_64.deb  docs_1.0_all.deb
```

and the device reads it as `deb [signed-by=…] <url> ./`. Nothing about trust
changes: the same key signs the same `Release`, and the device verifies it with
`gpgv` before apt reads a byte.

One release per family: tags `apt-core`, `apt-tools`, `apt-net`, `apt-langs`,
`apt-text`, `apt-gui`, `apt-media`, `apt-docs`.

### What already works (this repository, tested)

| Piece | Where | Proves |
|---|---|---|
| Flat tree generator | `generate-repository.py --layout flat` | one `Packages` for aarch64, x86_64 and `all`; no subdirectories |
| Signing | `sign-repository.sh` | signs a root `Release` as well as a `dists/<suite>` one |
| Validation | `validate-repository.py` | flat mode: `Release` hashes, index hashes, every deb present, manifest and index agree |
| Publisher | `publish-apt-release.sh` | refuses unsigned trees, trees with subdirectories, more than 1000 files; uploads debs first and indexes last; deletes stale assets; fetches `InRelease` back and requires 200 |
| Tests | `codec-packages/tests/test_flat_channel.py` | including a real `apt-get` run that installs from the generated tree |

### What is still to do

1. **Workflow switch** in `package-repository.yml`: variable
   `CODEC_APT_GITHUB_RELEASES=true` selects release mode; unset keeps today's
   single Pages tree. No new secret — Actions' own token publishes the releases.
2. **Client, two addresses per family**: the app tries the object store first and
   the release second (or the reverse), remembers whichever answered, and flips if
   it ever stops answering. That is what makes Plan B a settings change instead
   of an app release.
3. **One smoke publish** of a small family (`docs` or `langs`), then a real
   `pkg update` on a device, then all eight.

## Plan B — when a card exists: the object store (R2)

Nothing in the code has to change. Four secrets, two variables, one publish:

| Kind | Name | Example |
|---|---|---|
| secret | `CODEC_APT_S3_ENDPOINT` | `https://<account-id>.r2.cloudflarestorage.com` |
| secret | `CODEC_APT_S3_BUCKET` | `codec-apt` |
| secret | `CODEC_APT_S3_ACCESS_KEY` | R2 API token |
| secret | `CODEC_APT_S3_SECRET_KEY` | R2 API token secret |
| var | `CODEC_APT_PUBLIC_URL` | `https://packages.codec.dev` |
| var | `CODEC_APT_S3_PREFIX` | `apt` |

Then `publish-apt-tree.sh` uploads the nicer `dists/stable/...` tree, the website
job stops preserving packages, and — with the two-address client from Plan A —
devices move over on their next `pkg update` without an app release.

The full walkthrough (bucket, custom domain, token) is in
[STORE_SETUP.md](STORE_SETUP.md).

**Cost if it ever comes to that:** R2 free tier is 10 GB with free downloads; the
whole channel is about 1.1 GB, so it stays at $0. 50 GB would be about $0.60/month.

## Watch list

| Risk | What we do about it |
|---|---|
| **1000 assets per release.** `core` is the big family (~250–300 debs estimated) | The publisher refuses above 1000 rather than dropping files, and the count is printed at every publish. If it gets close, split that family over two tags. |
| GitHub is a code host, not a package host | Acceptable at this scale and for a project's own binaries, but it is tolerated, not invited. R2 removes the question entirely. |
| No uptime promise; every download is a 302 to a file host | apt retries; a bad day costs one failed `pkg update`, never a broken install. |
| Publishing is not atomic | debs are uploaded before the indexes, so a client in the middle sees a consistent pair |
| Release clutter | eight permanent tags, overwritten each publish; delete them if the channel ever moves to R2 |
| 100 MB git file limit (if anyone suggests Pages-per-repo instead) | avoid: llvm-sized debs would be rejected by git, while a release takes 2 GB files |

## The chunks still to publish

33 roots remain, in the order they should be attempted (details and per-chunk
reasons in [PUBLISH_PLAN.md](PUBLISH_PLAN.md)):

K13 desktop servers (3) · K14 media (5) · K15 docs/web (9) · K2 perl deferred (4) ·
K11 rust (1) · K10 JVM heavy (5) · K16 heavy (4) · K5 build tools (8).

Publishing is per chunk: `groups=<group> -f publish=true -f carry_forward=true
-f source_run_id=<branch run>`, from `main`. Each publish carries the earlier
families forward, so a red chunk costs a run, never a package.

## Decisions the owner has to make

1. **Go ahead with Plan A** — publish the flat trees to GitHub Releases now, with
   Plan B kept ready for when a card exists. (This is the plan as written.)
2. **Or park the channel** until a payment method exists. Nothing is lost, but no
   further chunk can be published, because the Pages artifact is already over its
   limit.
