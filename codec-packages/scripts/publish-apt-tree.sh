#!/usr/bin/env bash
# Publish a signed apt tree to any S3-compatible object store.
#
# GitHub Pages is a website host with a 1 GB soft limit; the first fifty chunks
# of this package programme already reached 1.09 GB (run 53155301182: "Uploaded
# artifact size of 1092662725 bytes exceeds the allowed size of 1 GB"). Termux
# solves the same problem the way every distribution does — an origin that is
# sized for packages, with a cache in front — so the apt tree moves off Pages and
# Pages keeps the website, which is what it is good at.
#
# The provider is deliberately not in this file: R2, B2, Wasabi, MinIO and a bare
# VPS all speak the same S3 API, and switching between them must never require a
# code change. Anything unset means "not configured": the script says so and
# returns 3, and the caller keeps publishing to Pages as before.
#
# Configuration (environment, all from repository secrets/vars):
#   CODEC_APT_S3_ENDPOINT      https://<account>.r2.cloudflarestorage.com
#   CODEC_APT_S3_BUCKET        bucket name
#   CODEC_APT_S3_ACCESS_KEY    access key id
#   CODEC_APT_S3_SECRET_KEY    secret access key
#   CODEC_APT_S3_PREFIX        optional, default "apt" (a directory inside the bucket)
#   CODEC_APT_PUBLIC_URL       optional, the URL the prefix is served from; when set,
#                              the published Release file is fetched back as proof
#
# Usage: publish-apt-tree.sh <tree-directory>
set -euo pipefail

TREE="${1:?usage: publish-apt-tree.sh <tree-directory>}"
PREFIX="${CODEC_APT_S3_PREFIX:-apt}"
PREFIX="${PREFIX#/}"
PREFIX="${PREFIX%/}"

missing=()
for name in CODEC_APT_S3_ENDPOINT CODEC_APT_S3_BUCKET CODEC_APT_S3_ACCESS_KEY CODEC_APT_S3_SECRET_KEY; do
  [[ -n "${!name:-}" ]] || missing+=("$name")
done
if (( ${#missing[@]} )); then
  echo "::warning::apt object store is not configured (missing ${missing[*]}); the tree stays on GitHub Pages"
  echo "publish-apt-tree: not configured"
  exit 3
fi

if [[ ! -d "$TREE" ]]; then
  echo "publish-apt-tree: no tree at $TREE" >&2
  exit 1
fi
for required in dists/stable/InRelease dists/stable/Release.gpg dists/stable/main/binary-aarch64/Packages; do
  if [[ ! -s "$TREE/$required" ]]; then
    echo "publish-apt-tree: $TREE/$required is missing — refusing to publish an unsigned or incomplete tree" >&2
    exit 1
  fi
done

bytes="$(du -sb "$TREE" | cut -f1)"
debs="$(find "$TREE" -name '*.deb' | wc -l)"
echo "publish-apt-tree: tree ${bytes} bytes, ${debs} debs, -> ${CODEC_APT_S3_BUCKET}/${PREFIX}"

if ! command -v rclone >/dev/null 2>&1; then
  echo "publish-apt-tree: rclone is not installed" >&2
  exit 1
fi

REMOTE=":s3,provider=Other,endpoint=${CODEC_APT_S3_ENDPOINT},access_key_id=${CODEC_APT_S3_ACCESS_KEY},secret_access_key=${CODEC_APT_S3_SECRET_KEY},region=${CODEC_APT_S3_REGION:-auto}:${CODEC_APT_S3_BUCKET}/${PREFIX}"

# sync, not copy: a package the recipe no longer builds must disappear from the
# store, exactly as it disappeared from the indexes. --checksum so an unchanged
# deb is not re-uploaded (the pool is 1 GB and mostly unchanged between chunks).
# The content type matters: apt refuses a Packages file served as octet-stream by
# some proxies, and .deb must stay binary.
rclone sync "$TREE" "$REMOTE" \
  --checksum \
  --s3-no-check-bucket \
  --header-upload "Content-Type: application/octet-stream" \
  --stats-one-line --stats 30s

# Cloudflare R2 serves everything as application/octet-stream by default and does
# not let rclone set a type per object on all paths; the indexes are fetched by
# apt as bytes, so this is exactly right — but the *InRelease* proof below is what
# makes the claim testable rather than hopeful.
if [[ -n "${CODEC_APT_PUBLIC_URL:-}" ]]; then
  url="${CODEC_APT_PUBLIC_URL%/}/${PREFIX}/dists/stable/InRelease"
  echo "publish-apt-tree: verifying $url"
  code="$(curl -sS -o /dev/null -w '%{http_code}' --location --retry 3 --retry-delay 5 "$url")"
  if [[ "$code" != "200" ]]; then
    echo "publish-apt-tree: $url answered HTTP $code after the upload — the store is not serving the tree" >&2
    exit 1
  fi
  echo "publish-apt-tree: $url is live"
fi

echo "publish-apt-tree: published ${debs} debs (${bytes} bytes) to ${CODEC_APT_S3_BUCKET}/${PREFIX}"
