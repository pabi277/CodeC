# Putting the channel on an object store (Cloudflare R2, step by step)

Everything in this file is done once, by hand, in the Cloudflare and GitHub
dashboards. Nothing here is code: the repository already knows how to publish to
any S3-compatible store and how to publish the old way when none is configured.

**Until the six settings at the bottom exist, nothing changes.** The publish job
takes the old path — one signed tree, deployed to GitHub Pages — and the app keeps
using the old tree. That is deliberate: this migration cannot break a publish that
was working.

## Why

GitHub Pages is a website host with a 1 GB soft limit. The channel passed it: the
Pages artifact was **1,092,662,725 bytes** at run `53155301182`, and
`preserve_packages.py` has refused to compose a site from it ever since — the
website stopped deploying because of package bytes, not because of the site.

## 1. A bucket

1. Cloudflare dashboard → **R2** → **Create bucket**.
2. Name it `codec-apt`. Region: automatic.
3. Note the **S3 endpoint** on the bucket page:
   `https://<account-id>.r2.cloudflarestorage.com`.

The free tier is 10 GB of storage with free egress from R2 to the internet. The
whole closure is about 1.1 GB per architecture pair, so this fits with room to
grow; 50 GB is about $0.60/month if it ever comes to that.

## 2. A public hostname

An apt repository has to be readable by `apt` over HTTPS with no credentials.

1. Bucket → **Settings** → **Public access** → **Custom domain** → **Connect
   domain**, and enter `packages.codec.dev` (the domain must be on the same
   Cloudflare account; the DNS record is created for you).
2. Do **not** use the `r2.dev` development URL for a real channel: it is rate
   limited and meant for testing.

The package tree then lives at `https://packages.codec.dev/apt/…`, one directory
per family: `/apt/core`, `/apt/tools`, `/apt/net`, `/apt/langs`, `/apt/text`,
`/apt/gui`, `/apt/media`, `/apt/docs`.

## 3. A token that can write to that bucket

1. R2 → **Manage R2 API Tokens** → **Create API token**.
2. Permission: **Object Read & Write**, limited to the `codec-apt` bucket.
3. Copy the **Access Key ID** and the **Secret Access Key** — the secret is shown
   once.

## 4. The six settings in GitHub

Repository → **Settings** → **Secrets and variables** → **Actions**.

Secrets:

| Name | Value |
|---|---|
| `CODEC_APT_S3_ENDPOINT` | `https://<account-id>.r2.cloudflarestorage.com` |
| `CODEC_APT_S3_BUCKET` | `codec-apt` |
| `CODEC_APT_S3_ACCESS_KEY` | the token's Access Key ID |
| `CODEC_APT_S3_SECRET_KEY` | the token's Secret Access Key |

Variables:

| Name | Value |
|---|---|
| `CODEC_APT_PUBLIC_URL` | `https://packages.codec.dev` |
| `CODEC_APT_S3_PREFIX` | `apt` (optional; this is the default) |

A different provider is these same four secrets and nothing else — Backblaze B2,
Wasabi, MinIO and a plain VPS all speak the S3 API. Deleting the secrets is also
the rollback: the next publish goes back to a single Pages tree.

## 5. What happens on the next publish

The publish job checks the six settings and then:

1. splits the pool into the eight family trees (`split-channel.py`), every root in
   its group's family and every dependency in `core`;
2. generates, signs and validates each tree exactly like the single one was;
3. uploads each tree to `<public url>/<prefix>/<family>` with `rclone sync`;
4. fetches `<public url>/<prefix>/<family>/dists/stable/InRelease` back and fails
   unless it answers HTTP 200 — the upload is proven, not assumed;
5. composes the Pages artifact as the **website alone**, because the packages are
   no longer Pages' problem.

The next dispatch's carry-forward reads each family's own signed index, so a
family that has never been published is simply not carried instead of failing the
run.

## 6. The app

`ShellEnvironment.PACKAGE_REPOSITORY_BASE_URL` is `https://packages.codec.dev/apt`
and only `core` is enabled by default; the other seven are added with `pkg family
add <name>`. A device that has not migrated flips automatically: the pkg frontend
remembers which layout answered in `var/lib/codec-pkg/layout` and tries the other
one when the first `InRelease` fetch fails.

## First run

```
gh workflow run package-repository.yml --ref main \
  -f groups=<group> -f publish=true \
  -f source_run_id=<branch run> -f carry_forward=true
```

The first publish after the settings exist uploads every family, so `core` will be
large (it carries the closure) and the other seven small. Watch the upload step's
log: it prints one line per family with its byte count and deb count.
