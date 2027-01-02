#!/usr/bin/env bash
# Apply narrowly scoped CodeC build-environment overrides to official recipes.
# These are source transport fixes plus the repository-identity rewrite below:
# package versions, patches, and hashes remain those from the pinned official
# termux-packages revision.
set -euo pipefail

TREE="${1:?usage: apply-recipe-overrides.sh /path/to/termux-packages}"

# CodeC development channel (same values the Android `pkg` frontend uses).
CODEC_REPO_URL="${CODEC_PACKAGE_REPOSITORY_URL:-https://pabi277.github.io/CodeC/dev}"
CODEC_REPO_SUITE="${CODEC_PACKAGE_REPOSITORY_SUITE:-stable}"
CODEC_REPO_COMPONENT="${CODEC_PACKAGE_REPOSITORY_COMPONENT:-main}"
CODEC_REPO_KEYRING="${CODEC_PACKAGE_REPOSITORY_KEYRING:-/data/data/com.codeci.ide/files/usr/etc/apt/keyrings/codec-archive-keyring-v1.gpg}"

# Savannah's HTTP/primary HTTPS endpoint intermittently returns HTTP 502 from
# GitHub Actions. Its official download mirror serves the same source archives.
# Keep this list explicit: do not rewrite unrelated third-party source URLs.
for recipe in attr libacl; do
  path="$TREE/packages/$recipe/build.sh"
  if [[ ! -f "$path" ]]; then
    echo "recipe-overrides: $recipe recipe not found; skipping"
    continue
  fi
  sed -i \
    's#https\?://download\.savannah\.gnu\.org/releases/\(attr\|acl\)/#https://download-mirror.savannah.gnu.org/releases/\1/#' \
    "$path"
  if grep -qE 'https?://download\.savannah\.gnu\.org/releases/(attr|acl)/' "$path"; then
    echo "recipe-overrides: failed to update $recipe source URL" >&2
    exit 1
  fi
  echo "recipe-overrides: $recipe uses official HTTPS Savannah mirror"
done

# xorg.freedesktop.org and www.x.org/releases repeatedly timed out from GitHub Actions
# package builds. ftp.x.org serves all official, hash-verified X.Org source archives directly via HTTPS.
if [[ -d "$TREE/packages" ]]; then
  find "$TREE/packages" -name "build.sh" -exec sed -i \
    's#https\?://\(xorg\.freedesktop\.org\|www\.x\.org\)/\(releases\|archive\)/individual/#https://ftp.x.org/pub/individual/#' {} +
fi
UTIL_MACROS_RECIPE="$TREE/packages/xorg-util-macros/build.sh"
if [[ -f "$UTIL_MACROS_RECIPE" ]]; then
  if grep -qE 'https://(xorg\.freedesktop\.org|www\.x\.org)/releases/individual/util/' "$UTIL_MACROS_RECIPE"; then
    echo "recipe-overrides: failed to update util-macros source URL" >&2
    exit 1
  fi
  grep -qF 'https://ftp.x.org/pub/individual/util/' "$UTIL_MACROS_RECIPE"
  echo "recipe-overrides: util-macros uses official HTTPS ftp.x.org mirror"
else
  echo "recipe-overrides: util-macros recipe not found; skipping" >&2
fi

# GNU parallel comes from mirrors.kernel.org in the pinned recipe. Both K2 legs
# stopped dead at that download on 2026-12-30 (run 52809572225): the last line in
# each log is the "Downloading ...parallel-20260622.tar.bz2" banner and nothing
# follows it. The cause is not visible from the sandbox (kernel.org is not
# reachable there), so this moves the recipe to the canonical GNU host, which
# serves every release including the one we pin — the same tarball and the same
# TERMUX_PKG_SHA256. If the next leg fails here too, its raw-tail annotation will
# name the actual error instead of hiding behind a progress table.
PARALLEL_RECIPE="$TREE/packages/parallel/build.sh"
if [[ -f "$PARALLEL_RECIPE" ]]; then
  sed -i 's#https\?://mirrors\.kernel\.org/gnu/parallel/#https://ftp.gnu.org/gnu/parallel/#' "$PARALLEL_RECIPE"
  if grep -q 'mirrors\.kernel\.org/gnu/parallel/' "$PARALLEL_RECIPE"; then
    echo "recipe-overrides: failed to move parallel to ftp.gnu.org" >&2
    exit 1
  fi
  echo "recipe-overrides: parallel source comes from ftp.gnu.org"
else
  echo "recipe-overrides: parallel recipe not found; skipping" >&2
fi

# archive.hadrons.org has now blocked three legs in a row — K3 aarch64, K4 aarch64
# and K4 x86_64 (runs 52880434874, 52896364312) — with six curl (28) timeouts and
# then "Failed to download ... libmd-1.1.0.tar.xz", always while some other root's
# closure needed libbsd. Patience alone cannot fix a host that answers nothing for
# ten minutes, so the recipe gets mirrors and the downloader learns to fall through
# them:
#
#   * termux_download_src_archive.sh is patched so that a recipe that opts in with
#     CODEC_SRCURL_MIRRORS=true tries each URL in turn until one downloads AND
#     verifies against the same SHA-256. Recipes that do not opt in keep the
#     upstream behaviour (every URL in the array is fetched).
#   * libmd lists three sources. Every entry carries the pinned hash, so a mirror
#     serving a repacked tarball fails loudly and the next one is tried. Versions
#     and checksums are untouched.
#   * The winner REPLACES the recipe's array before extraction. That part is not
#     optional: termux_extract_src_archive walks every URL in TERMUX_PKG_SRCURL and
#     tars `$CACHEDIR/$(basename URL)` for each one, so a mirrors recipe that only
#     downloaded one of three would fail at 'tar: libmd-1.1.0.tar.xz: Cannot open'
#     (run 52934817365, x86_64/k4_editors — the leg built vim and then died in a
#     dependency's extract step). Collapsing to the winner also restores STRIP=1:
#     index 0 is the only entry, so the tarball is not extracted twice on top of
#     itself.
TERMUX_GET_SOURCE="$TREE/scripts/build/get_source/termux_download_src_archive.sh"
if [[ -f "$TERMUX_GET_SOURCE" ]]; then
  python3 - "$TERMUX_GET_SOURCE" <<'PY_PATCH'
import pathlib, sys
path = pathlib.Path(sys.argv[1])
text = path.read_text()
marker = "\tfor i in $(seq 0 $(( ${#PKG_SRCURL[@]}-1 ))); do"
if marker not in text:
    sys.exit("mirror-patch: pinned downloader no longer matches")
mirrors = (
    "\t# CodeC: mirrors mode — the first URL that downloads and verifies wins.\n"
    "\tif [[ \"${CODEC_SRCURL_MIRRORS:-false}\" == \"true\" ]]; then\n"
    "\t\tlocal i ok=0\n"
    "\t\tfor i in $(seq 0 $(( ${#PKG_SRCURL[@]}-1 ))); do\n"
    "\t\t\tlocal file=\"$TERMUX_PKG_CACHEDIR/$(basename \"${PKG_SRCURL[$i]}\")\"\n"
    "\t\t\tif termux_download \"${PKG_SRCURL[$i]}\" \"$file\" \"${PKG_SHA256[$i]}\"; then\n"
    "\t\t\t\tok=1; break\n"
    "\t\t\tfi\n"
    "\t\t\techo \"CodeC: mirror ${PKG_SRCURL[$i]} did not work, next one\" >&2\n"
    "\t\tdone\n"
    "\t\t[[ \"$ok\" == 1 ]] || termux_error_exit \"no configured mirror served a verifiable source\"\n"
    "\t\t# The extractor walks TERMUX_PKG_SRCURL and tars every entry's basename,\n"
    "\t\t# so the array has to become the one file that actually verified.\n"
    "\t\tTERMUX_PKG_SRCURL=(\"${PKG_SRCURL[$i]}\")\n"
    "\t\tTERMUX_PKG_SHA256=(\"${PKG_SHA256[$i]:-}\")\n"
    "\t\techo \"CodeC: source came from ${PKG_SRCURL[$i]}\" >&2\n"
    "\t\treturn 0\n"
    "\tfi\n"
)
if "CodeC: mirrors mode" not in text:  # idempotent: a retry re-runs this
    text = text.replace(marker, mirrors + marker, 1)
    path.write_text(text)
PY_PATCH
  if [[ $? != 0 ]]; then
    echo "recipe-overrides: failed to teach the downloader about mirrors" >&2
    exit 1
  fi
  echo "recipe-overrides: source mirrors are available to opted-in recipes"
else
  echo "recipe-overrides: termux_download_src_archive.sh not found; skipping" >&2
fi

LIBMD_RECIPE="$TREE/packages/libmd/build.sh"
if [[ -f "$LIBMD_RECIPE" ]]; then
  if ! grep -q '^TERMUX_PKG_SRCURL=https://archive\.hadrons\.org/software/libmd/libmd-${TERMUX_PKG_VERSION}\.tar\.xz$' "$LIBMD_RECIPE"; then
    echo "recipe-overrides: libmd SRCURL changed upstream; not guessing" >&2
    exit 1
  fi
  cat >> "$LIBMD_RECIPE" <<'LIBMD_MIRRORS'

# CodeC: the upstream host answered nothing for three legs in a row, so the same
# tarball is also looked for on two independent mirrors. CODEC_SRCURL_MIRRORS
# switches the downloader from "fetch every URL" to "fetch until one verifies".
TERMUX_PKG_SRCURL=(
	https://deb.debian.org/debian/pool/main/libm/libmd/libmd_${TERMUX_PKG_VERSION}.orig.tar.xz
	https://cdn.netbsd.org/pub/pkgsrc/distfiles/libmd-${TERMUX_PKG_VERSION}.tar.xz
	https://archive.hadrons.org/software/libmd/libmd-${TERMUX_PKG_VERSION}.tar.xz
)
TERMUX_PKG_SHA256=(
	1bd6aa42275313af3141c7cf2e5b964e8b1fd488025caf2f971f43b00776b332
	1bd6aa42275313af3141c7cf2e5b964e8b1fd488025caf2f971f43b00776b332
	1bd6aa42275313af3141c7cf2e5b964e8b1fd488025caf2f971f43b00776b332
)
CODEC_SRCURL_MIRRORS=true
LIBMD_MIRRORS
  echo "recipe-overrides: libmd has two mirrors behind its pinned hash"
else
  echo "recipe-overrides: libmd recipe not found; skipping" >&2
fi

# fossies.org deletes old releases: libpcap-1.10.5.tar.xz answers 410 Gone now, and
# a 410 is not a timeout, so the retry loop does not even fire — the leg just ends
# mid-closure (run 52943647472, both arches of k3_network_ssh, 'Problem (22) The
# requested URL returned error: 410' while whois was being built). The canonical
# release lives at tcpdump.org and fossies mirrors it byte for byte, so the pinned
# hash stays and mirror mode tries the origin first.
LIBPCAP_RECIPE="$TREE/packages/libpcap/build.sh"
if [[ -f "$LIBPCAP_RECIPE" ]]; then
  if ! grep -q '^TERMUX_PKG_SRCURL=https://fossies\.org/linux/misc/libpcap-${TERMUX_PKG_VERSION}\.tar\.xz$' "$LIBPCAP_RECIPE"; then
    echo "recipe-overrides: libpcap SRCURL changed upstream; not guessing" >&2
    exit 1
  fi
  if ! grep -q '^TERMUX_PKG_SHA256=84fa89ac6d303028c1c5b754abff77224f45eca0a94eb1a34ff0aa9ceece3925$' "$LIBPCAP_RECIPE"; then
    echo "recipe-overrides: libpcap hash changed upstream; not guessing" >&2
    exit 1
  fi
  cat >> "$LIBPCAP_RECIPE" <<'LIBPCAP_MIRRORS'

# CodeC: tcpdump.org first — it is the release's origin and it does not expire its
# old versions. fossies stays as the fallback it used to be the only copy of, and
# both URLs carry the pinned hash, so a repacked tarball fails loudly.
TERMUX_PKG_SRCURL=(
	https://www.tcpdump.org/release/libpcap-${TERMUX_PKG_VERSION}.tar.xz
	https://fossies.org/linux/misc/libpcap-${TERMUX_PKG_VERSION}.tar.xz
)
TERMUX_PKG_SHA256=(
	84fa89ac6d303028c1c5b754abff77224f45eca0a94eb1a34ff0aa9ceece3925
	84fa89ac6d303028c1c5b754abff77224f45eca0a94eb1a34ff0aa9ceece3925
)
CODEC_SRCURL_MIRRORS=true
LIBPCAP_MIRRORS
  echo "recipe-overrides: libpcap comes from tcpdump.org, fossies as fallback"
else
  echo "recipe-overrides: libpcap recipe not found; skipping" >&2
fi

# k14's two ends (runs 53106266542, 53130586338, 53155358148): ffmpeg is the FIRST
# root of the chunk and libwebp the LAST, and both stopped on a download rather
# than on a recipe — ffmpeg from www.ffmpeg.org, libwebp from a GitHub archive
# redirect that codeload serves. Neither URL is wrong, so neither version nor hash
# moves; both recipes list a second endpoint that serves the same bytes, and
# mirror mode makes the first one that verifies win.
LIBWEBP_RECIPE="$TREE/packages/libwebp/build.sh"
if [[ -f "$LIBWEBP_RECIPE" ]] && grep -q 'codeload\.github\.com/webmproject/libwebp' "$LIBWEBP_RECIPE"; then
  echo "recipe-overrides: libwebp already carries its mirrors"
elif [[ -f "$LIBWEBP_RECIPE" ]]; then
  if ! grep -q '^TERMUX_PKG_SRCURL=https://github\.com/webmproject/libwebp/archive/refs/tags/v\$TERMUX_PKG_VERSION\.tar\.gz$' "$LIBWEBP_RECIPE"; then
    echo "recipe-overrides: libwebp SRCURL changed upstream; not guessing" >&2
    exit 1
  fi
  if ! grep -q '^TERMUX_PKG_SHA256=93a852c2b3efafee3723efd4636de855b46f9fe1efddd607e1f42f60fc8f2136$' "$LIBWEBP_RECIPE"; then
    echo "recipe-overrides: libwebp hash changed upstream; not guessing" >&2
    exit 1
  fi
  cat >> "$LIBWEBP_RECIPE" <<'LIBWEBP_MIRRORS'

# CodeC: github.com answers with a redirect to codeload, and the redirect is what
# timed out on both arches. codeload is asked directly as the second endpoint; the
# bytes and the pinned SHA-256 are the same, so a mismatch fails loudly. The file
# has no ".tar.gz" suffix when codeload serves it, which is fine: the extractor
# asks tar, not the file name.
TERMUX_PKG_SRCURL=(
	https://github.com/webmproject/libwebp/archive/refs/tags/v${TERMUX_PKG_VERSION}.tar.gz
	https://codeload.github.com/webmproject/libwebp/tar.gz/refs/tags/v${TERMUX_PKG_VERSION}
)
TERMUX_PKG_SHA256=(
	93a852c2b3efafee3723efd4636de855b46f9fe1efddd607e1f42f60fc8f2136
	93a852c2b3efafee3723efd4636de855b46f9fe1efddd607e1f42f60fc8f2136
)
CODEC_SRCURL_MIRRORS=true
LIBWEBP_MIRRORS
  echo "recipe-overrides: libwebp has codeload behind its pinned hash"
else
  echo "recipe-overrides: libwebp recipe not found; skipping" >&2
fi

FFMPEG_RECIPE="$TREE/packages/ffmpeg/build.sh"
if [[ -f "$FFMPEG_RECIPE" ]] && grep -q 'fossies\.org/linux/misc/ffmpeg-' "$FFMPEG_RECIPE"; then
  echo "recipe-overrides: ffmpeg already carries its mirrors"
elif [[ -f "$FFMPEG_RECIPE" ]]; then
  if ! grep -q '^TERMUX_PKG_SRCURL="https://www\.ffmpeg\.org/releases/ffmpeg-\${TERMUX_PKG_VERSION}\.tar\.xz"$' "$FFMPEG_RECIPE"; then
    echo "recipe-overrides: ffmpeg SRCURL changed upstream; not guessing" >&2
    exit 1
  fi
  if ! grep -q '^TERMUX_PKG_SHA256=464beb5e7bf0c311e68b45ae2f04e9cc2af88851abb4082231742a74d97b524c$' "$FFMPEG_RECIPE"; then
    echo "recipe-overrides: ffmpeg hash changed upstream; not guessing" >&2
    exit 1
  fi
  cat >> "$FFMPEG_RECIPE" <<'FFMPEG_MIRRORS'

# CodeC: www.ffmpeg.org stopped answering mid-closure twice (aarch64 and x86_64,
# runs 53130586338 and 53155358148). The release is served from the same tree
# without the www prefix and mirrored by fossies while it is current; both carry
# the pinned hash, so only the host changes.
TERMUX_PKG_SRCURL=(
	https://www.ffmpeg.org/releases/ffmpeg-${TERMUX_PKG_VERSION}.tar.xz
	https://ffmpeg.org/releases/ffmpeg-${TERMUX_PKG_VERSION}.tar.xz
	https://fossies.org/linux/misc/ffmpeg-${TERMUX_PKG_VERSION}.tar.xz
)
TERMUX_PKG_SHA256=(
	464beb5e7bf0c311e68b45ae2f04e9cc2af88851abb4082231742a74d97b524c
	464beb5e7bf0c311e68b45ae2f04e9cc2af88851abb4082231742a74d97b524c
	464beb5e7bf0c311e68b45ae2f04e9cc2af88851abb4082231742a74d97b524c
)
CODEC_SRCURL_MIRRORS=true
FFMPEG_MIRRORS
  echo "recipe-overrides: ffmpeg tries three hosts behind its pinned hash"
else
  echo "recipe-overrides: ffmpeg recipe not found; skipping" >&2
fi

# Lynx and poppler are the two roots k15 keeps dying on, and both die in the
# download with exit 1 after the full patience budget: invisible-mirror.net and
# poppler.freedesktop.org answer nothing from these runners in bursts (runs
# 53164419799, 53197911635). Mirror mode makes the first endpoint that verifies
# against the pinned SHA-256 win, so the same release is fetched from a host that
# is not currently silent — the version and the hash never move.
LYNX_RECIPE="$TREE/packages/lynx/build.sh"
if [[ -f "$LYNX_RECIPE" ]] && grep -q 'distfiles\.gentoo\.org' "$LYNX_RECIPE"; then
  echo "recipe-overrides: lynx already carries its mirrors"
elif [[ -f "$LYNX_RECIPE" ]]; then
  if ! grep -q '^TERMUX_PKG_SRCURL=https://invisible-mirror\.net/archives/lynx/tarballs/lynx\${TERMUX_PKG_VERSION}\.tar\.bz2$' "$LYNX_RECIPE"; then
    echo "recipe-overrides: lynx SRCURL changed upstream; not guessing" >&2
    exit 1
  fi
  if ! grep -q '^TERMUX_PKG_SHA256=7374b89936d991669e101f4e97f2c9592036e1e8cdaa7bafc259a77ab6fb07ce$' "$LYNX_RECIPE"; then
    echo "recipe-overrides: lynx hash changed upstream; not guessing" >&2
    exit 1
  fi
  cat >> "$LYNX_RECIPE" <<'LYNX_MIRRORS'

# CodeC: invisible-mirror.net went silent on both arches twice, after every other
# root in the leg had built (runs 53164419799, 53197911635). Gentoo's distfiles
# mirror keeps upstream release tarballs verbatim, so the pinned hash still
# decides whether a host served the right bytes.
TERMUX_PKG_SRCURL=(
	https://invisible-mirror.net/archives/lynx/tarballs/lynx${TERMUX_PKG_VERSION}.tar.bz2
	https://distfiles.gentoo.org/distfiles/lynx${TERMUX_PKG_VERSION}.tar.bz2
)
TERMUX_PKG_SHA256=(
	7374b89936d991669e101f4e97f2c9592036e1e8cdaa7bafc259a77ab6fb07ce
	7374b89936d991669e101f4e97f2c9592036e1e8cdaa7bafc259a77ab6fb07ce
)
CODEC_SRCURL_MIRRORS=true
LYNX_MIRRORS
  echo "recipe-overrides: lynx has the Gentoo mirror behind its pinned hash"
else
  echo "recipe-overrides: lynx recipe not found; skipping" >&2
fi

POPPLER_RECIPE="$TREE/packages/poppler/build.sh"
if [[ -f "$POPPLER_RECIPE" ]] && grep -q 'distfiles\.gentoo\.org' "$POPPLER_RECIPE"; then
  echo "recipe-overrides: poppler already carries its mirrors"
elif [[ -f "$POPPLER_RECIPE" ]]; then
  if ! grep -q '^TERMUX_PKG_SRCURL="https://poppler\.freedesktop\.org/poppler-\${TERMUX_PKG_VERSION}\.tar\.xz"$' "$POPPLER_RECIPE"; then
    echo "recipe-overrides: poppler SRCURL changed upstream; not guessing" >&2
    exit 1
  fi
  if ! grep -q '^TERMUX_PKG_SHA256=dded8621f7b2f695c91063aab1558691c8418374cd583501e89ed39487e7ab77$' "$POPPLER_RECIPE"; then
    echo "recipe-overrides: poppler hash changed upstream; not guessing" >&2
    exit 1
  fi
  cat >> "$POPPLER_RECIPE" <<'POPPLER_MIRRORS'

# CodeC: poppler.freedesktop.org timed out twice for the same release (runs
# 53100578658, 53112560869). Gentoo mirrors the release tarball verbatim while it
# is current, and the pinned hash still decides.
TERMUX_PKG_SRCURL=(
	https://poppler.freedesktop.org/poppler-${TERMUX_PKG_VERSION}.tar.xz
	https://distfiles.gentoo.org/distfiles/poppler-${TERMUX_PKG_VERSION}.tar.xz
)
TERMUX_PKG_SHA256=(
	dded8621f7b2f695c91063aab1558691c8418374cd583501e89ed39487e7ab77
	dded8621f7b2f695c91063aab1558691c8418374cd583501e89ed39487e7ab77
)
CODEC_SRCURL_MIRRORS=true
POPPLER_MIRRORS
  echo "recipe-overrides: poppler has the Gentoo mirror behind its pinned hash"
else
  echo "recipe-overrides: poppler recipe not found; skipping" >&2
fi

# Small upstream hosts time out on GitHub runners: archive.hadrons.org answered
# nothing for six consecutive attempts while K3's aarch64 leg and K4's aarch64 leg
# were building (runs 52880434874, 52896364312 — curl (28) after 30 s each time,
# then "Failed to download ... libmd-1.1.0.tar.xz"), and kerberos.org did the
# same. The tarballs are fine; the transport needed patience. termux's own
# downloader gives up after ~4 minutes of that, so this widens the settings it
# already uses — nothing about URLs, versions or checksums changes:
#   connect timeout 30 -> 45 s, curl retries 5 -> 8 (any error, not just a
#   transient one), retry window 120 -> 600 s, its own loop 2 x 60 s -> 5 x 180 s.
TERMUX_DOWNLOAD="$TREE/scripts/build/termux_download.sh"
if [[ -f "$TERMUX_DOWNLOAD" ]]; then
  python3 - "$TERMUX_DOWNLOAD" <<'PY_PATCH'
import pathlib, sys
path = pathlib.Path(sys.argv[1])
text = path.read_text()
subs = [
    ("--retry 5            # Retry up to 5 times on transient failures",
     "--retry 8            # Retry up to 8 times (CodeC: small hosts time out)"),
    ("--retry-delay 5      # Wait 5 seconds between retries",
     "--retry-delay 20     # Wait 20 seconds between retries (CodeC)"),
    ("--retry-max-time 120 # Stop retrying if it's still failing after 120 seconds",
     "--retry-max-time 600 # Stop retrying after 600 seconds (CodeC)"),
    ("--connect-timeout 30 # Wait at most 30 seconds for a connection to be established",
     "--connect-timeout 45 # Wait at most 45 seconds for a connection (CodeC)"),
    ("local retry=2", "local retry=5"),
    ("local delay=60", "local delay=180"),
]
# Idempotent on purpose. This script runs once per attempt, and a leg that is
# RETRIED re-runs it against the SAME tree — so a patch that is not idempotent is
# a patch that makes every retry fatal. Not a theory: k15's x86_64 leg died at
# startup with "download-patch: pinned dowloader no longer matches: --retry 5 ..."
# (run 52990869505), because its first attempt had already widened the downloader
# and the retry could not find the bytes it had replaced.
widen = "\t\t--retry-all-errors # 28/7/6 included (CodeC)\n\t\t--retry-delay 20"
if all(new in text for _, new in subs):
    if "--retry-all-errors" not in text:
        path.write_text(text.replace("\t\t--retry-delay 20", widen, 1))
    sys.exit(0)
missing = [old for old, _ in subs if old not in text]
if missing:
    sys.exit("download-patch: pinned dowloader no longer matches: " + missing[0])
for old, new in subs:
    text = text.replace(old, new)
if "--retry-all-errors" not in text:
    text = text.replace("\t\t--retry-delay 20", widen, 1)
path.write_text(text)
PY_PATCH
  if [[ $? != 0 ]]; then
    echo "recipe-overrides: failed to widen the downloader's patience" >&2
    exit 1
  fi
  echo "recipe-overrides: downloads retry 8x over 600s, then 5x180s"
else
  echo "recipe-overrides: termux_download.sh not found; skipping" >&2
fi

# krb5 (openssh's dependency) downloads from kerberos.org, a small alias of the
# MIT distribution site. K3's x86_64 leg died there on 2026-12-31 (run
# 52890321976): curl (28) connection timeout after 30 s, twice, then "Failed to
# download ... krb5-1.22.2.tar.gz" — the leg's own retry made no difference,
# because the host was unreachable for the whole attempt. web.mit.edu serves the
# same tree (kerberos.org/dist is the alias of web.mit.edu/kerberos/dist), so the
# transport moves and the version, the path and the SHA-256 stay.
KRB5_RECIPE="$TREE/packages/krb5/build.sh"
if [[ -f "$KRB5_RECIPE" ]]; then
  if ! grep -q 'kerberos\.org/dist/krb5/' "$KRB5_RECIPE"; then
    echo "recipe-overrides: krb5 recipe no longer downloads from kerberos.org; skipping" >&2
  else
    sed -i 's#https\?://kerberos\.org/dist/#https://web.mit.edu/kerberos/dist/#' "$KRB5_RECIPE"
    if grep -q 'kerberos\.org/dist/' "$KRB5_RECIPE"; then
      echo "recipe-overrides: failed to move krb5 to web.mit.edu" >&2
      exit 1
    fi
    echo "recipe-overrides: krb5 source comes from web.mit.edu"
  fi
else
  echo "recipe-overrides: krb5 recipe not found; skipping" >&2
fi

# subversion relocates its SWIG perl bindings with a plain `mv` into
# $PREFIX/lib/perl5/site_perl/<recipe perl version>/<arch>-android. `mv` refuses
# to overwrite a NON-EMPTY directory, so the step is only correct on a pristine
# prefix: both K9 legs died there on 2026-12-30 (runs 52800534173 and
# 52804952209) with
#   mv: cannot overwrite 'perl5/site_perl/5.42.2/<arch>-android/auto': Directory not empty
#   mv: cannot overwrite 'perl5/site_perl/5.42.2/<arch>-android/SVN': Directory not empty
# after the bindings had installed cleanly. The relocation's intent — get the
# host-perl-built modules into the target perl's tree — is preserved exactly:
# cp -a carries modes and symlinks like mv, and rm -rf removes what mv would
# have moved. Nothing about versions, patches or hashes changes; the deb's file
# list is the same. Fail loud if the pinned recipe stops looking like this.
SUBVERSION_RECIPE="$TREE/packages/subversion/build.sh"
if [[ -f "$SUBVERSION_RECIPE" ]]; then
  if ! grep -q 'install-swig-pl' "$SUBVERSION_RECIPE" || ! grep -q 'termux_step_post_make_install' "$SUBVERSION_RECIPE"; then
    echo "recipe-overrides: subversion recipe no longer relocates perl bindings (pinned-revision drift) — re-review the relocation override" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: idempotent perl-binding relocation' "$SUBVERSION_RECIPE"; then
    cat >>"$SUBVERSION_RECIPE" <<'SUBVERSION_RELOCATION'

# CodeC: idempotent perl-binding relocation (redefined last, so bash uses this
# one). Upstream moves the host-perl build tree with `mv`, which fails when the
# destination already holds files; merging is the same result and survives a
# prefix that is not pristine.
termux_step_post_make_install() {
	local perl_version=$(
		. $TERMUX_SCRIPTDIR/packages/perl/build.sh
		echo $TERMUX_PKG_VERSION
	)
	make -j $TERMUX_PKG_MAKE_PROCESSES install-swig-pl-lib

	pushd subversion/bindings/swig/perl/native
	PERL_MM_USE_DEFAULT=1 INSTALLDIRS=site CC="$CC" LD="$CC" \
		OPTIMIZE="$CFLAGS" CFLAGS="$CFLAGS" CCFLAGS="$CFLAGS" \
		LDFLAGS="$LDFLAGS -lperl" LDDLFLAGS="-shared $CFLAGS $LDFLAGS -lperl" \
		INSTALLSITEMAN3DIR="$TERMUX_PREFIX/share/man/man3" \
		perl Makefile.PL PREFIX="$TERMUX_PREFIX"
	popd

	make -j $TERMUX_PKG_MAKE_PROCESSES PREFIX="$TERMUX_PREFIX" \
		PERL_MM_USE_DEFAULT=1 INSTALLDIRS=site CC="$CC" LD="$CC" \
		OPTIMIZE="$CFLAGS" CFLAGS="$CFLAGS" CCFLAGS="$CFLAGS" \
		LDFLAGS="$LDFLAGS -lperl" LDDLFLAGS="-shared $CFLAGS $LDFLAGS -lperl" \
		INSTALLSITEMAN3DIR="$TERMUX_PREFIX/share/man/man3" \
		install-swig-pl

	local host_perl_version=$(perl -e 'printf "%vd\n", $^V;')
	cd "$TERMUX_PREFIX/lib"
	rm -f "x86_64-linux-gnu/perl/$host_perl_version/perllocal.pod"
	# The destination can already exist AND be read-only: perl's own install
	# leaves its module tree unwritable, so the copy below failed with
	# "Permission denied" on the aarch64 K9 leg (run 52812346371) after the
	# move-instead-of-merge fix got this far. Re-open only the tree we write to.
	local site_dir="perl5/site_perl/$perl_version/${TERMUX_ARCH}-android"
	if [[ -d "$site_dir" ]]; then
		chmod -R u+w "$site_dir" 2>/dev/null || true
	fi
	install -d -m 0755 "$site_dir"
	cp -a "x86_64-linux-gnu/perl/$host_perl_version/." \
		"$site_dir/"
	rm -rf "x86_64-linux-gnu/perl/$host_perl_version"
	rmdir "x86_64-linux-gnu/perl" "x86_64-linux-gnu" 2>/dev/null || true
}
SUBVERSION_RELOCATION
  fi
  echo "recipe-overrides: subversion perl bindings relocate idempotently"
else
  echo "recipe-overrides: subversion recipe not found; skipping" >&2
fi

# Apache keeps only the current releases on downloads.apache.org: the pinned
# recipe builds apr-util 1.6.5, but the live mirror now serves 1.6.6 and answers
# 404 for 1.6.5 (upstream master moved to 1.6.6 as well). archive.apache.org
# keeps every release, so the same tarball — and the same TERMUX_PKG_SHA256 —
# comes from there. Same rule as the Savannah and X.Org rewrites above: the
# transport moves, the version and the hash do not.
# Both K9 legs died on that download on 2026-12-30 (run 52800534173, x86_64 and
# aarch64 alike, last log line 'Downloading .../apr-util-1.6.5.tar.gz').
APR_UTIL_RECIPE="$TREE/packages/apr-util/build.sh"
if [[ -f "$APR_UTIL_RECIPE" ]]; then
  sed -i \
    's#https\?://downloads\.apache\.org/apr/#https://archive.apache.org/dist/apr/#' \
    "$APR_UTIL_RECIPE"
  if grep -qE 'https?://downloads\.apache\.org/apr/' "$APR_UTIL_RECIPE"; then
    echo "recipe-overrides: failed to move apr-util to the Apache archive" >&2
    exit 1
  fi
  echo "recipe-overrides: apr-util source comes from the official Apache archive"
else
  echo "recipe-overrides: apr-util recipe not found; skipping" >&2
fi

# rxvt-unicode SRCURL override REMOVED 2026-08-25 (post-Part 4.5/4.6 review):
# the recipe does not exist at the pinned termux-packages revision — it is
# absent from both packages/ and x11-packages/ at 1bbe66903526df2e8af51e704316bc68ede72603
# (verified by full-tree search), so the override could never fire and was
# dead code (its host test used a synthetic fixture and could not notice).
# Precedent kept as documentation: if a future pin reintroduces a recipe on a
# flaky host (dist.schmorp.de timed out in run 32781913358), the fix pattern
# is a narrow, fail-loud SRCURL override to an official hash-verified mirror,
# like attr/libacl and the xorg sweep above — plus a real-tree absence check.

# The official dpkg-perl subpackage lists clang (a build-time compiler) as a
# *runtime* dependency: TERMUX_SUBPKG_DEPENDS="perl, clang, make". CodeC
# userland never installs clang, and a runtime dependency on a compiler is
# wrong in any case: once dpkg-perl is installed the userland is recorded as
# broken for apt ("Depends: clang but it is not installable") and every
# `pkg install` is refused. Drop the bogus dependency; perl and make remain.
DPG_PERL_RECIPE="$TREE/packages/dpkg/dpkg-perl.subpackage.sh"
if [[ -f "$DPG_PERL_RECIPE" ]]; then
  sed -i 's/^TERMUX_SUBPKG_DEPENDS="perl, clang, make"$/TERMUX_SUBPKG_DEPENDS="perl, make"/' \
    "$DPG_PERL_RECIPE"
  if grep -q '^TERMUX_SUBPKG_DEPENDS=.*clang' "$DPG_PERL_RECIPE"; then
    echo "recipe-overrides: failed to remove clang from dpkg-perl dependencies" >&2
    exit 1
  fi
  echo "recipe-overrides: dpkg-perl runtime dependencies: $(grep '^TERMUX_SUBPKG_DEPENDS=' "$DPG_PERL_RECIPE")"
fi

# The official apt recipe writes the official Termux repository URLs into
# $PREFIX/etc/apt/sources.list (the apt conffile). CodeC must never point at
# the official Termux repository: a bare `apt-get update` on the device would
# otherwise resolve com.termux packages for a foreign prefix. Rewrite the
# generated sources.list to the CodeC-only development channel. The CodeC
# `pkg` frontend supplies its own sources list regardless; this keeps the
# ambient apt configuration CodeC-only as well.
APT_RECIPE="$TREE/packages/apt/build.sh"
if [[ -f "$APT_RECIPE" ]]; then
  python3 - "$APT_RECIPE" "$CODEC_REPO_URL" "$CODEC_REPO_SUITE" "$CODEC_REPO_COMPONENT" "$CODEC_REPO_KEYRING" <<'PY'
import pathlib
import re
import sys

path = pathlib.Path(sys.argv[1])
url, suite, component, keyring = sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5]
text = path.read_text()
pattern = re.compile(
    r'\t\techo "# The main termux repository, with cloudflare cache"\n'
    r'\t\techo "deb https://packages-cf\.termux\.dev/apt/termux-main/ stable main"\n'
    r'\t\techo "# The main termux repository, without cloudflare cache"\n'
    r'\t\techo "# deb https://packages\.termux\.dev/apt/termux-main/ stable main"\n'
)
replacement = (
    '\t\techo "# CodeC development package repository (CodeC packages only)."\n'
    '\t\techo "# CodeC never uses the official Termux repository."\n'
    f'\t\techo "deb [signed-by={keyring}] {url} {suite} {component}"\n'
)
new_text, count = pattern.subn(replacement, text)
if count != 1:
    print(
        f"recipe-overrides: failed to rewrite apt sources.list block (matches={count})",
        file=sys.stderr,
    )
    sys.exit(1)
path.write_text(new_text)
print(f"recipe-overrides: apt sources.list now points at {url}")
PY
  if grep -qE 'packages(-cf)?\.termux\.dev' "$APT_RECIPE"; then
    echo "recipe-overrides: official Termux repository URL remains in apt recipe" >&2
    exit 1
  fi
  grep -qF "deb [signed-by=$CODEC_REPO_KEYRING] $CODEC_REPO_URL $CODEC_REPO_SUITE $CODEC_REPO_COMPONENT" "$APT_RECIPE"
  if grep -qF '[trusted=yes]' "$APT_RECIPE"; then
    echo "recipe-overrides: apt sources.list still bypasses signature verification" >&2
    exit 1
  fi

  # The official apt recipe also lists termux-keyring — the GPG keyring of
  # the OFFICIAL Termux repositories, which installs those keys into
  # $PREFIX/etc/apt/trusted.gpg.d/ — as a runtime dependency. CodeC never
  # uses official Termux repositories, so seeding their signing keys is
  # contamination (fresh-device evidence 2026-08-23: the published Phase 3
  # bootstrap recorded `ii termux-keyring 3.13` in dpkg status). Remove
  # exactly that one dependency from the TERMUX_PKG_DEPENDS line; every
  # other runtime dependency stays byte-identical (termux-licenses must
  # stay: it provides $PREFIX/share/LICENSES/*, the target of packaged
  # license symlinks like nano's share/licenses/nano).
  if ! grep -q '^TERMUX_PKG_DEPENDS=' "$APT_RECIPE"; then
    echo "recipe-overrides: apt recipe has no TERMUX_PKG_DEPENDS line to audit" >&2
    exit 1
  fi
  if ! grep -qE '^TERMUX_PKG_DEPENDS=.*[, ]termux-keyring([, "]|$)' "$APT_RECIPE"; then
    echo "recipe-overrides: apt TERMUX_PKG_DEPENDS no longer lists termux-keyring in the expected position — re-review the pinned recipe" >&2
    exit 1
  fi
  sed -i '/^TERMUX_PKG_DEPENDS=/s/, termux-keyring//' "$APT_RECIPE"
  if grep -q 'termux-keyring' "$APT_RECIPE"; then
    echo "recipe-overrides: failed to remove termux-keyring from apt dependencies" >&2
    exit 1
  fi
  echo "recipe-overrides: apt runtime dependencies no longer include termux-keyring: $(grep '^TERMUX_PKG_DEPENDS=' "$APT_RECIPE")"
else
  echo "recipe-overrides: apt recipe not found; skipping sources.list rewrite" >&2
  exit 1
fi

# The official bash recipe lists termux-tools — which pulls in the
# termux-am/termux-core chain of Android activity-manager wrappers that
# CodeC intentionally never ships — as a runtime dependency. CodeC needs
# bash with its remaining dependencies (libandroid-support, libiconv,
# readline) only. The Phase 3 bootstrap build applied this removal in
# build-bootstrap.sh; the repository build (which builds bash as a
# dependency of the round 2 libtool package) must share it, so the
# override now lives here. Idempotent: build-bootstrap.sh's original
# block remains as a double-safety assertion and becomes a no-op.
BASH_RECIPE="$TREE/packages/bash/build.sh"
if [[ -f "$BASH_RECIPE" ]]; then
  if ! grep -q '^TERMUX_PKG_DEPENDS=' "$BASH_RECIPE"; then
    echo "recipe-overrides: bash recipe has no TERMUX_PKG_DEPENDS line to audit (pinned-revision drift)" >&2
    exit 1
  fi
  if grep '^TERMUX_PKG_DEPENDS=' "$BASH_RECIPE" | grep -q 'termux-tools'; then
    sed -i '/^TERMUX_PKG_DEPENDS=/s/, termux-tools//' "$BASH_RECIPE"
  fi
  if grep -q 'termux-tools' "$BASH_RECIPE"; then
    echo "recipe-overrides: failed to remove termux-tools from bash dependencies" >&2
    exit 1
  fi
  echo "recipe-overrides: bash runtime dependencies (termux-tools removed): $(grep '^TERMUX_PKG_DEPENDS=' "$BASH_RECIPE")"
else
  echo "recipe-overrides: bash recipe not found; skipping termux-tools removal" >&2
fi

# Phase 108.1 (chunk K1): the official zsh recipe lists termux-tools at
# runtime — the official Termux command set, which installs its own `pkg`
# wrapper, termux-change-repo, the motd, and drags termux-am /
# termux-am-socket / termux-core / termux-exec. CodeC writes its own `pkg`
# frontend into $PREFIX/bin (ShellEnvironment.pkgScript) and every source it
# hands apt points at the CodeC channel, so a package owning `pkg` would
# either overwrite the frontend or repoint it. Drop exactly that one runtime
# dependency and keep every other one; fail loudly if the pinned recipe stops
# matching the shape this rewrite was reviewed against. Idempotent, like the
# bash removal above.
# Phase 108.1 (chunk K1): fish 4.8.1's Cargo.lock pulls `fluent-ftl-tools` and
# `gettext-po-file-parser` from codeberg.org, and the build container could not
# load them — run 52719197286 failed on both arches with
#   failed to load source for dependency `fluent-ftl-tools`
#   failed to fetch into: /home/builder/.cargo/git/db/fluent-ftl-tools-...
# The commit the lockfile pins, 5917664c8f2e4928ef1e480ff5c13bbe1e226066, is
# published unchanged on github.com/danielrainer/fluent-ftl-tools (same SHA-1,
# so cargo's own revision check still validates the code). The hook only swaps
# the host, and aborts the build if any codeberg reference survives. It has to
# run after the source is unpacked — the recipe tree is patched before that, the
# source only exists inside the container — hence a recipe hook, not a sed here.
FISH_RECIPE="$TREE/packages/fish/build.sh"
FISH_HOOK_MARKER="CodeC Phase 108.1: fish 4.8.1"
if [[ -f "$FISH_RECIPE" ]]; then
  if ! grep -q "$FISH_HOOK_MARKER" "$FISH_RECIPE"; then
    cat >> "$FISH_RECIPE" <<'FISH_HOOK'

termux_step_post_get_source() {
	# CodeC Phase 108.1: fish 4.8.1's Cargo.lock pulls fluent-ftl-tools and
	# gettext-po-file-parser from codeberg.org, which the build container could
	# not load (run 52719197286: "failed to load source for dependency
	# `fluent-ftl-tools`" on both arches). The pinned commit
	# 5917664c8f2e4928ef1e480ff5c13bbe1e226066 is published unchanged on
	# github.com/danielrainer/fluent-ftl-tools — same SHA-1, so cargo's revision
	# check still validates the code. Host swapped, code untouched.
	sed -i 's#codeberg\.org/danielrainer/fluent-ftl-tools#github.com/danielrainer/fluent-ftl-tools#g' Cargo.toml Cargo.lock
	if grep -q 'codeberg\.org/danielrainer/fluent-ftl-tools' Cargo.toml Cargo.lock; then
		termux_error_exit "fish: fluent-ftl-tools still points at codeberg.org — re-review the dependency"
	fi
}
FISH_HOOK
  fi
  echo "recipe-overrides: fish source hook: $(grep -c 'github.com/danielrainer/fluent-ftl-tools' "$FISH_RECIPE") github reference(s), marker present"
else
  echo "recipe-overrides: fish recipe not found; skipping the fluent-ftl-tools host swap" >&2
fi

ZSH_RECIPE="$TREE/packages/zsh/build.sh"
if [[ -f "$ZSH_RECIPE" ]]; then
  if ! grep -q '^TERMUX_PKG_DEPENDS=' "$ZSH_RECIPE"; then
    echo "recipe-overrides: zsh recipe has no TERMUX_PKG_DEPENDS line to audit (pinned-revision drift)" >&2
    exit 1
  fi
  if grep '^TERMUX_PKG_DEPENDS=' "$ZSH_RECIPE" | grep -q 'termux-tools'; then
    sed -i '/^TERMUX_PKG_DEPENDS=/s/, termux-tools//' "$ZSH_RECIPE"
  fi
  if grep -q 'termux-tools' "$ZSH_RECIPE"; then
    echo "recipe-overrides: failed to remove termux-tools from zsh dependencies" >&2
    exit 1
  fi
  echo "recipe-overrides: zsh runtime dependencies (termux-tools removed): $(grep '^TERMUX_PKG_DEPENDS=' "$ZSH_RECIPE")"

  # zsh.org keeps only the newest release in /pub and moves the rest to
  # /pub/old. The pinned recipe (5.9.2) now 404s there: run 52715292778 died on
  # both arches with "Failed to download https://www.zsh.org/pub/zsh-5.9.2.tar.xz".
  # The identical tarball is served from /pub/old — zsh.org's own
  # /pub/old/SHA256SUM lists 36fa734374b44783582cec09bcd67822e2f992c779ec1624ab5596df078d2f81
  # for zsh-5.9.2.tar.xz, which is exactly the TERMUX_PKG_SHA256 the recipe
  # pins — so the rewrite changes the path, never the artifact, and the hash
  # check stays meaningful (read 2026-12-30).
  if grep -q '^TERMUX_PKG_SRCURL=.*www\.zsh\.org/pub/zsh-' "$ZSH_RECIPE"; then
    sed -i 's#https://www\.zsh\.org/pub/zsh-#https://www.zsh.org/pub/old/zsh-#' "$ZSH_RECIPE"
  fi
  if grep -q '^TERMUX_PKG_SRCURL=.*www\.zsh\.org/pub/zsh-' "$ZSH_RECIPE"; then
    echo "recipe-overrides: failed to point zsh at the pub/old archive" >&2
    exit 1
  fi
  if grep -q 'zsh.org/pub/old/zsh-' "$ZSH_RECIPE" && ! grep -q '^TERMUX_PKG_SHA256=' "$ZSH_RECIPE"; then
    echo "recipe-overrides: zsh rewrite landed on a recipe without a SHA-256 pin (pinned-revision drift) — re-review the source rewrite" >&2
    exit 1
  fi
  if grep -q '^TERMUX_PKG_SRCURL=' "$ZSH_RECIPE"; then
    echo "recipe-overrides: zsh source: $(grep '^TERMUX_PKG_SRCURL=' "$ZSH_RECIPE")"
  fi
else
  echo "recipe-overrides: zsh recipe not found; skipping termux-tools removal and source rewrite" >&2
fi

# The official git recipe builds three GUI/subversion subpackages whose
# dependencies do not belong in the CodeC userland: gitk and git-gui pull
# in tcl/tk and the whole X11 stack, git-svn pulls in subversion-perl.
# Excluding them uses the upstream-native per-arch skip mechanism and keeps
# the main git package byte-identical to the pinned recipe. Fail loudly on
# pinned-revision drift (a file disappearing is not something to paper
# over) so a future bump is reviewed.
GIT_DIR="$TREE/packages/git"
if [[ -d "$GIT_DIR" ]]; then
  for sub in git-gitk git-gui git-svn; do
    subfile="$GIT_DIR/$sub.subpackage.sh"
    if [[ ! -f "$subfile" ]]; then
      echo "recipe-overrides: git subpackage file missing (pinned-revision drift): $subfile" >&2
      exit 1
    fi
    if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES=' "$subfile"; then
      sed -i '1i TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64" # CodeC: no tcl/tk/X11 or subversion in the userland' "$subfile"
    fi
    if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64"' "$subfile"; then
      echo "recipe-overrides: failed to exclude git subpackage: $sub" >&2
      exit 1
    fi
    echo "recipe-overrides: git subpackage $sub excluded for CodeC arches"
  done
  # tcl/tk is not built for the CodeC userland, so wish does not exist at
  # configure time: build git without Tcl/Tk support instead of pointing at
  # a missing binary.
  if grep -qF -- '--with-tcltk=$TERMUX_PREFIX/bin/wish' "$GIT_DIR/build.sh"; then
    sed -i 's#^--with-tcltk=\$TERMUX_PREFIX/bin/wish$#--with-tcltk=no#' "$GIT_DIR/build.sh"
  fi
  if grep -qF -- '--with-tcltk=$TERMUX_PREFIX/bin/wish' "$GIT_DIR/build.sh"; then
    echo "recipe-overrides: failed to disable git tcl/tk support" >&2
    exit 1
  fi
  if ! grep -qF -- '--with-tcltk=no' "$GIT_DIR/build.sh"; then
    echo "recipe-overrides: git recipe no longer carries the expected --with-tcltk line (pinned-revision drift)" >&2
    exit 1
  fi
  echo "recipe-overrides: git builds without tcl/tk (--with-tcltk=no)"
else
  echo "recipe-overrides: git recipe not found; skipping tcl/tk overrides" >&2
fi

# Exclude python-xcbgen subpackage in xcb-proto: CodeC userland does not ship Python
# or X11 Python bindings. (The unapproved xcb-proto postinst scripts seen during
# Part 4.5 came from termux_step_create_python_debscripts, which is disabled
# globally below — no per-recipe debscripts stub is needed here.)
XCB_PROTO_DIR="$TREE/packages/xcb-proto"
if [[ -d "$XCB_PROTO_DIR" ]]; then
  for subfile in "$XCB_PROTO_DIR"/python*.subpackage.sh; do
    if [[ -f "$subfile" ]]; then
      subname="$(basename "$subfile" .subpackage.sh)"
      if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES=' "$subfile"; then
        sed -i '1i TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64" # CodeC: no python/X11 bindings in userland' "$subfile"
      fi
      if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64"' "$subfile"; then
        echo "recipe-overrides: failed to exclude $subname subpackage" >&2
        exit 1
      fi
      echo "recipe-overrides: $subname subpackage excluded for CodeC arches"
    fi
  done
else
  echo "recipe-overrides: xcb-proto recipe not found; skipping python-xcbgen exclusion" >&2
fi

# CodeC policy: maintainer scripts are forbidden for EVERY package. The only
# approved postinst/prerm are the update-alternatives pairs generated by
# termux_step_create_alternatives.sh (a separate, unpatched step) for the five
# reviewed packages with .alternatives files (coreutils, less, nano, bat,
# util-linux). At the pinned revision termux_step_create_debscripts is already
# an upstream no-op; stub it unconditionally anyway so a pinned-revision bump
# can never silently start generating maintainer scripts. The stub is appended
# at the END of the file: it wins by bash's last-definition rule while the
# rest of the file (e.g. termux_step_create_debscripts__copy_from_dir) stays
# sourced, so no helper ever goes missing and the result never depends on
# TERMUX_PKG_NAME being set at source time (it never is: build-package.sh
# sources step files before parsing any recipe).
DEBSCRIPTS_SCRIPT="$TREE/scripts/build/termux_step_create_debscripts.sh"
if [[ -f "$DEBSCRIPTS_SCRIPT" ]]; then
  if ! grep -q '^termux_step_create_debscripts()' "$DEBSCRIPTS_SCRIPT"; then
    echo "recipe-overrides: termux_step_create_debscripts.sh restructured (pinned-revision drift) — re-review the stub" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: maintainer scripts forbidden for every package' "$DEBSCRIPTS_SCRIPT"; then
    cat <<'SH' >> "$DEBSCRIPTS_SCRIPT"

# CodeC: maintainer scripts forbidden for every package (the approved
# update-alternatives scripts are generated by termux_step_create_alternatives
# for reviewed packages only). Appended last so this definition wins.
termux_step_create_debscripts() { :; }
SH
  fi
  grep -q 'CodeC: maintainer scripts forbidden for every package' "$DEBSCRIPTS_SCRIPT"
  tail -n 1 "$DEBSCRIPTS_SCRIPT" | grep -qF 'termux_step_create_debscripts() { :; }'
  echo "recipe-overrides: termux_step_create_debscripts stubbed unconditionally (CodeC policy)"

else
  echo "recipe-overrides: termux_step_create_debscripts.sh not found; skipping debscripts stub" >&2
fi

# The global stub above loses to a RECIPE that defines its own function (the
# recipe is sourced last), and mandoc at this pin does exactly that: a
# `postinst` running `makewhatis -Q` plus a dpkg trigger. Run 52734892816
# proved all 14 K1 packages build and then died in our own gate —
#   generate-repository: ERROR: mandoc_1.14.6-6_aarch64.deb:
#   maintainer scripts are not allowed: postinst
# So stub mandoc's function in the recipe itself. Consequence, on the record:
# `apropos`/`man -k` stay empty until someone runs `makewhatis -Q` once; `man`
# itself needs no database and is the card's probe.
MANDOC_RECIPE="$TREE/packages/mandoc/build.sh"
if [[ -f "$MANDOC_RECIPE" ]]; then
  if ! grep -q '^termux_step_create_debscripts()' "$MANDOC_RECIPE"; then
    echo "recipe-overrides: mandoc recipe no longer defines termux_step_create_debscripts (pinned-revision drift) — re-review the stub" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: mandoc maintainer scripts forbidden' "$MANDOC_RECIPE"; then
    cat >> "$MANDOC_RECIPE" <<'SH'

# CodeC: mandoc maintainer scripts forbidden (repository policy — no postinst,
# no dpkg triggers). Appended last so this definition wins over the recipe's
# own. `apropos` stays empty until `makewhatis -Q` is run once.
termux_step_create_debscripts() { :; }
SH
  fi
  tail -n 1 "$MANDOC_RECIPE" | grep -qF 'termux_step_create_debscripts() { :; }'
  echo "recipe-overrides: mandoc debscripts stubbed (no postinst, no triggers)"
else
  echo "recipe-overrides: mandoc recipe not found; skipping debscripts stub" >&2
fi

# lua51 needs no debscripts stub: it needs its `.alternatives` file gone. Termux
# turns that file into a generated postinst/prerm pair, and repository policy
# allows generated alternatives for the five reviewed packages only, so the gate
# refused lua51_5.1.5-10 (run 52878348720) after golang had already built. Rather
# than widen the allowlist to a second alternatives group shape at speed, the
# declaration is removed: the package still ships `lua5.1` and `luac5.1` under
# their own names (which is what the card probes), and no unversioned `lua`
# symlink is created.
LUA51_ALTERNATIVES="$TREE/packages/lua51/lua51.alternatives"
if [[ -f "$LUA51_ALTERNATIVES" ]]; then
  rm -f "$LUA51_ALTERNATIVES"
  echo "recipe-overrides: lua51 alternatives declaration removed (no maintainer scripts)"
fi

# ... and w3m is the same shape, which the debscripts sweep above cannot see: its
# postinst/prerm do not come from the recipe at all, they are generated from
# `w3m.alternatives` by termux_step_create_alternatives.sh. K15 proved the cost —
# both arches built all nine roots and the gate refused the pool on
#   generate-repository: ERROR: w3m_0.5.6-2_aarch64.deb:
#   maintainer scripts are not allowed: postinst, prerm
# (run 52990869505, aarch64 leg 4h16m). So the rule is the policy, applied to the
# file that actually generates the scripts: any `.alternatives` declaration outside
# the five reviewed packages (coreutils, less, nano, bat, util-linux — whose
# generated pairs the gate accepts) is removed, and every removal is named.
# Removing it costs the alternatives symlink, never the binary: w3m still ships
# `w3m` and `w3mimgdisplay` under their own names, which is what the card probes.
codec_reviewed_alternatives=" coreutils less nano bat util-linux "
codec_alternatives_removed=()
for codec_alternatives in "$TREE"/packages/*/*.alternatives "$TREE"/x11-packages/*/*.alternatives; do
  [[ -f "$codec_alternatives" ]] || continue
  codec_alternatives_pkg="$(basename "$codec_alternatives" .alternatives)"
  case "$codec_reviewed_alternatives" in
    *" $codec_alternatives_pkg "*) continue ;;
  esac
  # lua51 and lua54 have their own patches, above and below this sweep: each
  # removes its .alternatives file AND ships plain relative symlinks, and each
  # fails loudly if the file it removes is already gone (pinned-revision drift).
  # Removing them here first made that guard fire on our own work — the sweep
  # deleted lua54.alternatives and the lua54 block twenty screens later refused to
  # continue on the first run of a pristine tree.
  case " lua51 lua54 " in
    *" $codec_alternatives_pkg "*) continue ;;
  esac
  rm -f "$codec_alternatives"
  codec_alternatives_removed+=("$codec_alternatives_pkg")
done
if (( ${#codec_alternatives_removed[@]} )); then
  echo "recipe-overrides: alternatives declarations removed (no maintainer scripts): ${codec_alternatives_removed[*]}"
else
  echo "recipe-overrides: no additional alternatives declarations needed removing"
fi

# Every recipe that defines its OWN termux_step_create_debscripts needs the same
# per-recipe stub, for the same reason as mandoc: the recipe is sourced last, so
# it beats the shared stub, and `repository_lib.validate_control_scripts` allows
# maintainer scripts for the five reviewed update-alternatives packages only.
# K12 proved the point the expensive way (run 52853390474): ten roots built,
# tokei finished, and then
#   generate-repository: ERROR: gh_2.97.0_aarch64.deb:
#   maintainer scripts are not allowed: postinst
# Each stub below carries its consequence instead of hiding it:
#   gh        completions for bash/zsh/fish are not generated at install time
#             (`gh completion -s bash > ...` is the only thing the script did);
#   pandoc    same, one bash completion file;
#   ffmpeg    the postinst only RUNS the new binaries to print advice on a link
#             failure — dropping it removes a diagnostic, not a fix;
#   openjdk-* the script removes alternatives left by pre-25 releases; a fresh
#             install has none to remove;
#   glib      glib-compile-schemas and update-desktop-database triggers do not
#             run. It is a dependency here (K5 pulls it through meson/cmake) and
#             this repository ships no GSettings schemas for them to compile;
#   openssh   `$PREFIX/var/empty`, `~/.ssh` and the host keys are no longer
#             created at install. The ssh CLIENT is unaffected (the card probes
#             `ssh -V`); anyone running `sshd` must run `ssh-keygen -A` once.
# Fail loudly on pinned-revision drift: a recipe that stops defining the function
# means upstream moved the script somewhere else, and guessing is not allowed.
stub_recipe_debscripts() {
  local recipe="$1" label="$2"
  if [[ ! -f "$recipe" ]]; then
    echo "recipe-overrides: $label recipe not found; skipping debscripts stub" >&2
    return 0
  fi
  if ! grep -q '^termux_step_create_debscripts()' "$recipe"; then
    echo "recipe-overrides: $label recipe no longer defines termux_step_create_debscripts (pinned-revision drift) — re-review the stub" >&2
    exit 1
  fi
  if ! grep -q "CodeC: $label maintainer scripts forbidden" "$recipe"; then
    cat >> "$recipe" <<SH

# CodeC: $label maintainer scripts forbidden (repository policy — no postinst,
# no triggers; see apply-recipe-overrides.sh for the consequence on the record).
termux_step_create_debscripts() { :; }
SH
  fi
  if ! tail -n 1 "$recipe" | grep -qF 'termux_step_create_debscripts() { :; }'; then
    echo "recipe-overrides: $label debscripts stub did not land last — refusing to continue" >&2
    exit 1
  fi
  echo "recipe-overrides: $label debscripts stubbed (no maintainer scripts)"
}

# A SUBPACKAGE carries its own hook, and it has a different name:
# `termux_step_create_subpkg_debscripts`, defined in `<pkg>/<sub>.subpackage.sh`.
# texinfo's update-info-dir subpackage uses it for a dpkg trigger plus postinst and
# prerm, and our own gate refused the pool for it after all five k14 roots had
# built and installed cleanly:
#   generate-repository: ERROR: update-info-dir_7.3_all.deb:
#   maintainer scripts are not allowed: postinst, prerm
# (run 53174571226, x86_64 leg 3h05m — and the leg was filed as a silent death,
# because the last line of the log was the post-mortem pkg-config listing, not the
# refusal). Nineteen recipes in the pinned tree define this hook, so the policy is a
# sweep, not a list: the consequence is that no subpackage runs anything at
# install time — the info index is not rebuilt (the subpackage still ships
# update-info-dir, so a user can run it), and no trigger is registered.
codec_subpkg_stubbed=()
for codec_subpkg in "$TREE"/packages/*/*.subpackage.sh "$TREE"/x11-packages/*/*.subpackage.sh; do
  [[ -f "$codec_subpkg" ]] || continue
  grep -q '^termux_step_create_subpkg_debscripts()' "$codec_subpkg" || continue
  if ! grep -q 'CodeC: subpackage maintainer scripts forbidden' "$codec_subpkg"; then
    cat >> "$codec_subpkg" <<'SH'

# CodeC: subpackage maintainer scripts forbidden (repository policy — no postinst,
# no prerm, no triggers; the subpackage ships its files and nothing else).
termux_step_create_subpkg_debscripts() { :; }
SH
  fi
  if ! tail -n 1 "$codec_subpkg" | grep -qF 'termux_step_create_subpkg_debscripts() { :; }'; then
    echo "recipe-overrides: $(basename "$codec_subpkg") stub did not land last — refusing to continue" >&2
    exit 1
  fi
  codec_subpkg_stubbed+=("$(basename "$codec_subpkg" .subpackage.sh)")
done
if (( ${#codec_subpkg_stubbed[@]} )); then
  echo "recipe-overrides: subpackage debscripts stubbed (no maintainer scripts): ${codec_subpkg_stubbed[*]}"
else
  echo "recipe-overrides: no subpackage debscripts to stub"
fi
for codec_stub_recipe in gh pandoc ffmpeg openjdk-17 openjdk-21 openssh glib gdk-pixbuf gdk-pixbuf-x11; do
  stub_recipe_debscripts "$TREE/packages/$codec_stub_recipe/build.sh" "$codec_stub_recipe"
done

# Sweep for the ones nobody predicted. The policy is absolute — a published deb may
# not carry maintainer scripts outside the five reviewed alternatives packages — so a
# recipe that generates one can never be published as-is, and discovering them one
# failed leg at a time is expensive: gh cost ten built roots (run 52853390474), glib
# cost a K5 leg, and gdk-pixbuf cost all nine K15 roots on aarch64 (run 52908251752,
# 'maintainer scripts are not allowed: postinst, prerm' after every root had built).
# Each swept recipe is named in the log, and its install-time scripts simply do not
# run — the same consequence the explicit stubs above carry individually.
codec_swept=()
for codec_recipe in "$TREE"/packages/*/build.sh "$TREE"/x11-packages/*/build.sh; do
  [[ -f "$codec_recipe" ]] || continue
  grep -q '^termux_step_create_debscripts()' "$codec_recipe" || continue
  codec_label="$(basename "$(dirname "$codec_recipe")")"
  case " gh pandoc ffmpeg openjdk-17 openjdk-21 openssh glib gdk-pixbuf gdk-pixbuf-x11 " in
    *" $codec_label "*) continue ;;
  esac
  if ! grep -q 'CodeC: maintainer scripts forbidden (sweep)' "$codec_recipe"; then
    cat >> "$codec_recipe" <<SWEEP

# CodeC: maintainer scripts forbidden (sweep) — repository policy allows none
# outside the five reviewed alternatives packages, so the install-time script this
# recipe would generate does not run. Recorded by the sweep rather than by an
# individual entry because it was found by policy, not by a failed leg.
termux_step_create_debscripts() { :; }
SWEEP
    codec_swept+=("$codec_label")
  fi
done
if (( ${#codec_swept[@]} )); then
  echo "recipe-overrides: swept maintainer scripts from: ${codec_swept[*]}"
else
  echo "recipe-overrides: no additional recipes needed the maintainer-script sweep"
fi

# shellcheck is a cabal build whose linker asks for -landroid-posix-semaphore, the
# stub library the termux bootstrap normally carries. Editing its recipe to add
# that dependency was tried and REVERTED: termux validates the whole tree's
# buildorder on every build, and the added edge made every leg in that dispatch
# fail with "Obtaining buildorder failed" before it compiled anything (run
# 52865693790, four legs, two groups). The library is therefore published as a
# root of shellcheck's own group instead — built first in the same leg, so the
# prefix carries it when cabal links, with no recipe edit at all.

# CodeC userland ships no Python interpreter at all (fresh-device evidence
# 2026-08-23: the Phase 3 closure contains no python3), so the auto-generated
# py3compile/py3clean postinst/prerm scripts could never succeed on device.
# Disable termux_step_create_python_debscripts for EVERY package — including
# the reviewed alternatives packages, none of which ships Python files at the
# pinned revision (this is also the exact behavior the published Part 4.5
# build had: its source-time guard always took the stub branch). Appended at
# the END of the file so the stub wins by bash's last-definition rule while
# the original implementation stays sourced; sourcing is therefore safe under
# set -u with TERMUX_PKG_NAME unset (build-package.sh sources step files
# before parsing any recipe).
PYTHON_DEBSCRIPTS_SCRIPT="$TREE/scripts/build/termux_step_create_python_debscripts.sh"
if [[ -f "$PYTHON_DEBSCRIPTS_SCRIPT" ]]; then
  if ! grep -q '^termux_step_create_python_debscripts()' "$PYTHON_DEBSCRIPTS_SCRIPT"; then
    echo "recipe-overrides: termux_step_create_python_debscripts.sh restructured (pinned-revision drift) — re-review the stub" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: no Python interpreter in the userland' "$PYTHON_DEBSCRIPTS_SCRIPT"; then
    cat <<'SH' >> "$PYTHON_DEBSCRIPTS_SCRIPT"

# CodeC: no Python interpreter in the userland, so py3compile/py3clean
# maintainer scripts can never run on device; disabled for every package.
# Appended last so this definition wins.
termux_step_create_python_debscripts() { :; }
SH
  fi
  grep -q 'CodeC: no Python interpreter in the userland' "$PYTHON_DEBSCRIPTS_SCRIPT"
  tail -n 1 "$PYTHON_DEBSCRIPTS_SCRIPT" | grep -qF 'termux_step_create_python_debscripts() { :; }'
  echo "recipe-overrides: termux_step_create_python_debscripts stubbed unconditionally (no Python in userland)"
else
  echo "recipe-overrides: termux_step_create_python_debscripts.sh not found; skipping python debscripts stub" >&2
fi

# Direct override for libbz2: bzip2's upstream Makefile creates absolute symlinks
# in $TERMUX_PREFIX/bin during `make install` (e.g. bzcmp -> $TERMUX_PREFIX/bin/bzdiff).
# Clean them up in termux_step_post_make_install.
LIBBZ2_RECIPE="$TREE/packages/libbz2/build.sh"
if [[ -f "$LIBBZ2_RECIPE" ]]; then
  if ! grep -q "CodeC: fix absolute symlinks in libbz2" "$LIBBZ2_RECIPE"; then
    cat <<'SH' >> "$LIBBZ2_RECIPE"

# CodeC: fix absolute symlinks in libbz2
termux_step_post_make_install() {
	for f in "$TERMUX_PREFIX"/bin/*; do
		if [ -L "$f" ]; then
			local target
			target=$(readlink "$f")
			if [[ "$target" == "$TERMUX_PREFIX"* ]]; then
				local rel_target
				rel_target=$(realpath -m --relative-to="$TERMUX_PREFIX/bin" "$target")
				ln -sf "$rel_target" "$f"
			fi
		fi
	done
}
SH
    echo "recipe-overrides: patched libbz2 to fix absolute symlinks"
  fi
fi

# Convert absolute symlinks in $TERMUX_PREFIX to relative symlinks in
# termux_step_massage.sh BEFORE subpackages are created
# (termux_create_debian_subpackages), so subpackage file sets inherit the
# already-relative links (libbz2's bzcmp/bzless precedent). NOTE: an earlier
# revision of this override also injected a "purge maintainer scripts" block
# here; it was removed 2026-08-25 because it could never run — DEBIAN/ is only
# created later by termux_step_create_debian_package, and its guards used
# variable names (TERMUX_PKG_MASSAGEDDIR/SUBPKG_MASSAGEDDIR) that do not exist
# at the pinned revision. Maintainer-script control is enforced instead by the
# unconditional debscripts/python-debscripts stubs above, by the fact that
# termux_step_create_alternatives only fires for declared .alternatives files,
# and by the build-side and client-side validators.
MASSAGE_SCRIPT="$TREE/scripts/build/termux_step_massage.sh"
if [[ -f "$MASSAGE_SCRIPT" ]]; then
  python3 - "$MASSAGE_SCRIPT" <<'PY'
import pathlib
import sys

path = pathlib.Path(sys.argv[1])
text = path.read_text()

target_marker = 'if [ "$TERMUX_PACKAGE_FORMAT" = "debian" ]; then'
symlink_fix_block = """
	# CodeC override: convert absolute symlinks in $TERMUX_PREFIX to relative symlinks before subpackages
	while IFS= read -r -d '' file; do
		local _link_target
		_link_target=$(readlink "$file")
		if [[ "$_link_target" == "$TERMUX_PREFIX"* ]]; then
			local _rel_file="${file#./}"
			local _rel_dir
			_rel_dir=$(dirname "$_rel_file")
			local _abs_dir="$TERMUX_PREFIX/$_rel_dir"
			local _rel_target
			_rel_target=$(realpath -m --relative-to="$_abs_dir" "$_link_target")
			rm -f "$file"
			ln -s "$_rel_target" "$file"
			echo "INFO: Converted absolute symlink $file -> $_link_target to relative $_rel_target"
		fi
	done < <(find . -type l -print0)
"""

if "CodeC override: convert absolute symlinks" not in text:
    idx = text.find(target_marker)
    if idx == -1:
        print("recipe-overrides: cannot locate debian target marker in termux_step_massage.sh", file=sys.stderr)
        sys.exit(1)
    new_text = text[:idx] + symlink_fix_block + "\n\t" + text[idx:]
    path.write_text(new_text)
    print("recipe-overrides: patched termux_step_massage.sh to convert absolute symlinks to relative symlinks before subpackage creation")
else:
    print("recipe-overrides: termux_step_massage.sh already patched")
PY
  grep -q "CodeC override: convert absolute symlinks" "$MASSAGE_SCRIPT"
else
  echo "recipe-overrides: termux_step_massage.sh not found; skipping absolute symlink fix" >&2
fi

# The official python recipe (packages/python at the pinned revision, 3.14.6)
# declares tk as a build dependency and ships a python-tkinter subpackage.
# tk pulls the whole X11 stack (fontconfig, libx11, libxft, libxss, tcl)
# solely to build Tkinter, which the CodeC userland does not use (no X11).
# Phase 12: drop it the same way the git round-2 override drops gitk/git-gui —
# exclude the subpackage for CodeC arches with the upstream-native per-arch
# skip mechanism, and remove the build dependency so the closure stays lean.
# Fail loudly on pinned-revision drift (a shape change is worth a re-review).
PYTHON_DIR="$TREE/packages/python"
if [[ -d "$PYTHON_DIR" ]]; then
  TKINTER_SUBPKG="$PYTHON_DIR/python-tkinter.subpackage.sh"
  if [[ ! -f "$TKINTER_SUBPKG" ]]; then
    echo "recipe-overrides: python-tkinter subpackage file missing (pinned-revision drift): $TKINTER_SUBPKG" >&2
    exit 1
  fi
  if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES=' "$TKINTER_SUBPKG"; then
    sed -i '1i TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64" # CodeC: no tcl/tk/X11 in the userland' "$TKINTER_SUBPKG"
  fi
  if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64"' "$TKINTER_SUBPKG"; then
    echo "recipe-overrides: failed to exclude python-tkinter subpackage" >&2
    exit 1
  fi
  # Verbatim from the pinned upstream revision (termux-packages @
  # 1bbe66903526df2e8af51e704316bc68ede72603, packages/python/build.sh).
  if ! grep -q '^TERMUX_PKG_BUILD_DEPENDS="tk"$' "$PYTHON_DIR/build.sh"; then
    echo "recipe-overrides: python recipe build-depends no longer has the expected tk line (pinned-revision drift)" >&2
    exit 1
  fi
  sed -i '/^TERMUX_PKG_BUILD_DEPENDS="tk"$/d' "$PYTHON_DIR/build.sh"
  if grep -q '^TERMUX_PKG_BUILD_DEPENDS=' "$PYTHON_DIR/build.sh"; then
    echo "recipe-overrides: failed to remove tk build dependency from python recipe" >&2
    exit 1
  fi

  # The pinned recipe's termux_step_post_massage() hard-verifies that
  # _tkinter was built (among other modules):
  #
  #   for module in _bz2 _curses _lzma _multiprocessing _sqlite3 _ssl _tkinter
  #                 zlib _zstd; do
  #       if [ ! -f ".../lib-dynload/${module}".*.so ]; then
  #           termux_error_exit "Python module library $module not built"
  #       fi
  #   done
  #
  # Once tk is removed from build-depends (above) _tkinter can never exist,
  # so that check aborts every python build. Tkinter is intentionally not
  # part of the CodeC userland (no X11; python-tkinter excluded above), so
  # append an overriding termux_step_post_massage (bash last-definition-wins:
  # the recipe is sourced as one file, and this definition follows the
  # upstream one) that validates the same module list minus _tkinter. Fail
  # loudly if the upstream function's shape drifts.
  PYTHON_BUILD="$PYTHON_DIR/build.sh"
  if grep -q '^termux_step_post_massage()' "$PYTHON_BUILD"; then
    if ! grep -q 'CodeC: python builds without tk' "$PYTHON_BUILD"; then
      if ! grep -q 'for module in .*_tkinter' "$PYTHON_BUILD"; then
        echo "recipe-overrides: python recipe module-verification list no longer contains _tkinter (pinned-revision drift) — re-review the post_massage override" >&2
        exit 1
      fi
      cat <<'SH' >> "$PYTHON_BUILD"

# CodeC: python builds without tk (tk removed from build-depends above;
# python-tkinter subpackage excluded for CodeC arches), so _tkinter is
# intentionally not built. Override the upstream post-massage module
# verification to validate the same module list minus _tkinter. Appended
# last so this definition wins (bash last-definition-wins).
termux_step_post_massage() {
	# Verify that desired modules have been included (no _tkinter — CodeC):
	for module in _bz2 _curses _lzma _multiprocessing _sqlite3 _ssl zlib _zstd; do
		if [ ! -f "${TERMUX_PREFIX}/lib/python${_MAJOR_VERSION}/lib-dynload/${module}".*.so ]; then
			termux_error_exit "Python module library $module not built"
		fi
	done
}
SH
    fi
    if ! grep -q 'CodeC: python builds without tk' "$PYTHON_BUILD"; then
      echo "recipe-overrides: failed to append python post_massage override" >&2
      exit 1
    fi
    if grep -q 'for module in .*_tkinter' <(tail -n 12 "$PYTHON_BUILD"); then
      echo "recipe-overrides: appended python post_massage still requires _tkinter" >&2
      exit 1
    fi
  else
    echo "recipe-overrides: python recipe has no termux_step_post_massage (pinned-revision drift) — re-review" >&2
    exit 1
  fi

  # The python recipe defines its own termux_step_create_debscripts()
  # (a pip-separation notice postinst). CodeC policy forbids maintainer
  # scripts for EVERY package (the five approved update-alternatives
  # packages are the only exception), and the shared debscripts stub
  # cannot help here: the recipe is sourced AFTER the step scripts, so a
  # per-recipe definition overrides the stub and the deb ships with
  # DEBIAN/postinst — which generate-repository rejects ("maintainer
  # scripts are not allowed", CI repo-build 33308884424). Append a
  # last-defined no-op so python's deb has no maintainer scripts. Fail
  # loudly if the per-recipe definition disappears (shape change worth a
  # re-review: dropping the no-op would silently reintroduce postinst).
  if ! grep -q '^termux_step_create_debscripts()' "$PYTHON_BUILD"; then
    echo "recipe-overrides: python recipe no longer defines its own termux_step_create_debscripts (pinned-revision drift) — re-review" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: no maintainer scripts for python' "$PYTHON_BUILD"; then
    cat <<'SH' >> "$PYTHON_BUILD"

# CodeC: no maintainer scripts for python — maintainer scripts are
# forbidden for every package. The shared termux_step_create_debscripts
# stub is overridden by this recipe's own definition (recipes are sourced
# after the step scripts), so neutralize it here — appended last so this
# definition wins (bash last-definition-wins).
termux_step_create_debscripts() { :; }
SH
  fi
  if ! grep -q 'CodeC: no maintainer scripts for python' "$PYTHON_BUILD"; then
    echo "recipe-overrides: failed to append python debscripts override" >&2
    exit 1
  fi
  if tail -n 8 "$PYTHON_BUILD" | grep -q 'POSTINST_EOF\|cat <<-'; then
    echo "recipe-overrides: python recipe still emits a postinst after the override" >&2
    exit 1
  fi
  echo "recipe-overrides: python ships without maintainer scripts"

  echo "recipe-overrides: python builds without tk (tkinter excluded for CodeC arches)"
else
  echo "recipe-overrides: python recipe not found; skipping tk removal" >&2
fi

# The python-pip recipe defines its own termux_step_create_debscripts()
# (postinst: pip disable-version-check config; prerm: pip.conf cleanup).
# Same CodeC policy and the same reason the shared stub cannot help (the
# recipe is sourced after the step scripts, so its definition overrides
# the stub) — the deb ships with DEBIAN/postinst + DEBIAN/prerm and
# generate-repository aborts (CI repo-build 33308884424). Append a
# last-defined no-op. Fail loudly on pinned-revision drift.
PIP_DIR="$TREE/packages/python-pip"
if [[ -d "$PIP_DIR" ]]; then
  PIP_BUILD="$PIP_DIR/build.sh"
  if [[ ! -f "$PIP_BUILD" ]]; then
    echo "recipe-overrides: python-pip recipe build.sh missing (pinned-revision drift)" >&2
    exit 1
  fi
  if ! grep -q '^termux_step_create_debscripts()' "$PIP_BUILD"; then
    echo "recipe-overrides: python-pip recipe no longer defines its own termux_step_create_debscripts (pinned-revision drift) — re-review" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: no maintainer scripts for python-pip' "$PIP_BUILD"; then
    cat <<'SH' >> "$PIP_BUILD"

# CodeC: no maintainer scripts for python-pip — maintainer scripts are
# forbidden for every package. This recipe's own
# termux_step_create_debscripts (postinst/prerm) overrides the shared
# stub because recipes are sourced after the step scripts; neutralize it —
# appended last so this definition wins (bash last-definition-wins).
termux_step_create_debscripts() { :; }
SH
  fi
  if ! grep -q 'CodeC: no maintainer scripts for python-pip' "$PIP_BUILD"; then
    echo "recipe-overrides: failed to append python-pip debscripts override" >&2
    exit 1
  fi
  if tail -n 8 "$PIP_BUILD" | grep -q 'POSTINST_EOF\|PRERM_EOF\|cat <<-'; then
    echo "recipe-overrides: python-pip recipe still emits maintainer scripts after the override" >&2
    exit 1
  fi
  echo "recipe-overrides: python-pip ships without maintainer scripts"
else
  echo "recipe-overrides: python-pip recipe not found; skipping debscripts neutralization" >&2
fi

# ============================ Phase 20.1 overrides ============================

# CodeC invariant: never overwrite cc. $PREFIX/bin/cc is the app's own TCC
# frontend written by ShellEnvironment; a package must never shadow it
# (docs/roadmaps/TERMINAL_PLAN.md §B/§J). At the pinned revision there is no standalone
# packages/gcc recipe — upstream removed it — and clang is a subpackage of
# packages/libllvm. The clang subpackage's include list ships compatibility
# symlinks bin/cc, bin/gcc, bin/g++, bin/c++, bin/cpp -> clang-<major>
# (created in libllvm's termux_step_post_make_install). Keep gcc/g++/c++/cpp
# (nothing in the CodeC userland owns them) but strip exactly the standalone
# `bin/cc` line so `pkg install clang` can never clobber the app frontend.
# Phase 21.4 revisits cc wiring when TCC is retired. Fail loudly if the line
# disappears — a reworded include glob would need a fresh invariant review.
CLANG_SUBPKG="$TREE/packages/libllvm/clang.subpackage.sh"
if [[ -f "$CLANG_SUBPKG" ]]; then
  if ! grep -qx 'bin/cc' "$CLANG_SUBPKG"; then
    echo "recipe-overrides: clang subpackage include list no longer has a standalone bin/cc line (pinned-revision drift) — re-review the cc invariant" >&2
    exit 1
  fi
  sed -i '/^bin\/cc$/d' "$CLANG_SUBPKG"
  if grep -qx 'bin/cc' "$CLANG_SUBPKG"; then
    echo "recipe-overrides: failed to strip bin/cc from the clang subpackage" >&2
    exit 1
  fi
  # Stripping the include line only declared the clang deb cc-free: the
  # symlink was still created in staging and, unclaimed by any subpackage,
  # got swept into the MAIN libllvm deb — on-device head -c 60 cc showed ELF
  # bytes = clang-21 through the link (round-4 device verification after
  # run 33639310638). So the loop must stop CREATING bin/cc too.
  LIBLLVM_BUILD="$TREE/packages/libllvm/build.sh"
  if [[ ! -f "$LIBLLVM_BUILD" ]]; then
    echo "recipe-overrides: libllvm build.sh missing (pinned-revision drift) — re-review the cc invariant" >&2
    exit 1
  fi
  if ! grep -qF 'for tool in clang clang++ cc c++ cpp gcc g++; do' "$LIBLLVM_BUILD"; then
    echo "recipe-overrides: libllvm post_make_install symlink loop lost the cc entry (pinned-revision drift) — re-review the cc invariant" >&2
    exit 1
  fi
  sed -i 's#for tool in clang clang++ cc c++ cpp gcc g++; do#for tool in clang clang++ c++ cpp gcc g++; do#' "$LIBLLVM_BUILD"
  if grep -qF 'for tool in clang clang++ cc c++ cpp gcc g++; do' "$LIBLLVM_BUILD"; then
    echo "recipe-overrides: failed to remove cc from the libllvm symlink loop" >&2
    exit 1
  fi
  if ! grep -qF 'for tool in clang clang++ c++ cpp gcc g++; do' "$LIBLLVM_BUILD"; then
    echo "recipe-overrides: libllvm symlink loop came out wrong (expected no-cc variant)" >&2
    exit 1
  fi
  echo "recipe-overrides: clang never ships bin/cc AND libllvm never creates it (cc stays the app frontend; gcc/g++ kept)"
else
  echo "recipe-overrides: libllvm clang subpackage not found; skipping bin/cc strip" >&2
fi

# libcompiler-rt maintainer scripts neutralized (codeciide/package-repository
# validator forbids maintainer scripts outside the reviewed alternatives
# allowlist). The subpackage defines its own
# termux_step_create_subpkg_debscripts() writing a dpkg trigger + postinst +
# prerm whose ONLY purpose is interop with Termux's ndk-multilib package
# (symlinking cross-compiler runtimes from $PREFIX/opt/ndk-multilib into
# lib/clang/<major>/lib/linux). CodeC never ships ndk-multilib (on-device
# native arch only), so the scripts are pure dead code here — but the deb
# still carries them and the validator rejects it (run 33585242675 llvm
# legs). The shared debscripts stub does not help: a recipe-level definition
# shadows it, so same as python/python-pip append a last-defined-wins no-op
# to the SUBPACKAGE file itself. Fail loudly on pinned-revision drift.
CRT_SUBPKG="$TREE/packages/libllvm/libcompiler-rt.subpackage.sh"
if [[ -f "$CRT_SUBPKG" ]]; then
  if ! grep -q '^termux_step_create_subpkg_debscripts()' "$CRT_SUBPKG"; then
    echo "recipe-overrides: libcompiler-rt subpackage no longer defines its own termux_step_create_subpkg_debscripts (pinned-revision drift) — re-review" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: no maintainer scripts for libcompiler-rt' "$CRT_SUBPKG"; then
    cat >> "$CRT_SUBPKG" <<'EOF'

# CodeC: no maintainer scripts for libcompiler-rt — the upstream
# postinst/prerm/triggers only serve Termux's ndk-multilib cross-compiler
# symlinks, which CodeC never ships. Last definition wins.
termux_step_create_subpkg_debscripts() { :; }
EOF
  fi
  if ! grep -q 'CodeC: no maintainer scripts for libcompiler-rt' "$CRT_SUBPKG"; then
    echo "recipe-overrides: failed to append libcompiler-rt debscripts override" >&2
    exit 1
  fi
  echo "recipe-overrides: libcompiler-rt ships without maintainer scripts (ndk-multilib interop is dead code in CodeC)"
else
  echo "recipe-overrides: libllvm libcompiler-rt subpackage not found; skipping debscripts neutralization" >&2
fi

# ---- libllvm build-time trim (D10, PERMANENT) ----
# Round-4 build 33506104710 (2026-09-01) was killed at the 360-minute
# per-job ceiling after 6h01m inside the monolithic build step: upstream
# compiles every LLVM backend (-DLLVM_TARGETS_TO_BUILD=all plus experimental
# ARC;CSKY;M68k;VE) and the full project set including lldb/mlir/polly, and
# GitHub-hosted runners cannot raise that ceiling. CodeC devices are
# aarch64/x86_64 only and the Phase 21 language profiles need clang
# (+clang-format/tools-extra), lld, llvm, compiler-rt and openmp — never
# lldb, mlir, or polly — so the recipe ALWAYS builds just the two device
# backends, drops lldb/mlir/polly (their subpackages are excluded for CodeC
# arches), drops the now-dangling target-coupled include lines that would
# otherwise fail subpackage creation (wasm-ld needs the WebAssembly target;
# amdgpu-arch/nvptx-arch their GPU backends; offload-arch follows
# libomptarget, configured OFF upstream), and shrinks the host tblgen build
# to the tools the target tree still uses. Removal direction is always safe:
# a present-but-unclaimed file just lands in the main libllvm deb.
if [[ -f "$TREE/packages/libllvm/build.sh" ]]; then
  LIBLLVM_BUILD="$TREE/packages/libllvm/build.sh"
  # 1. two device backends only
  if ! grep -qF -- '-DLLVM_TARGETS_TO_BUILD=all' "$LIBLLVM_BUILD"; then
    echo "recipe-overrides: libllvm targets line drifted (expected -DLLVM_TARGETS_TO_BUILD=all) — re-review the trim" >&2
    exit 1
  fi
  sed -i 's#-DLLVM_TARGETS_TO_BUILD=all#-DLLVM_TARGETS_TO_BUILD=AArch64;X86#' "$LIBLLVM_BUILD"
  if grep -qF -- '-DLLVM_TARGETS_TO_BUILD=all' "$LIBLLVM_BUILD"; then
    echo "recipe-overrides: failed to trim LLVM targets" >&2
    exit 1
  fi
  # 2. no experimental backends
  if ! grep -qF -- '-DLLVM_EXPERIMENTAL_TARGETS_TO_BUILD=ARC;CSKY;M68k;VE' "$LIBLLVM_BUILD"; then
    echo "recipe-overrides: libllvm experimental-targets line drifted — re-review the trim" >&2
    exit 1
  fi
  grep -vF -- '-DLLVM_EXPERIMENTAL_TARGETS_TO_BUILD=ARC;CSKY;M68k;VE' "$LIBLLVM_BUILD" > "$LIBLLVM_BUILD.codec-tmp"
  mv "$LIBLLVM_BUILD.codec-tmp" "$LIBLLVM_BUILD"
  # 3-4. drop lldb/mlir/polly from the target project set, and trim the
  #      HOST build in kind (its own -DLLVM_ENABLE_PROJECTS='clang;lldb;mlir'
  #      line and the multi-line ninja tblgen list). The upstream ninja
  #      region is TWO physical lines (backslash continuation + tab-tab
  #      indent) and the cmake string differs from the target one — two
  #      fixture-hidden mismatches proven by dispatch 33544558167 aborting
  #      at ~3.5 min; one python block now edits all three byte-exactly.
  python3 - "$LIBLLVM_BUILD" <<'PY'
import pathlib
import sys

path = pathlib.Path(sys.argv[1])
text = path.read_text()

# All old-byte strings verbatim from the pinned upstream revision
# (termux-packages @ 1bbe66903526df2e8af51e704316bc68ede72603,
# packages/libllvm/build.sh): termux_step_pre_configure's project list, and
# termux_step_host_build's cmake + ninja lines (tab indentation as upstream).
edits = [
    (
        "target project set",
        'local llvm_projects="clang;clang-tools-extra;compiler-rt;lld;lldb;mlir;openmp;polly"',
        'local llvm_projects="clang;clang-tools-extra;compiler-rt;lld;openmp"',
    ),
    (
        "host cmake project set",
        "-DLLVM_ENABLE_PROJECTS='clang;clang-tools-extra;lldb;mlir'",
        "-DLLVM_ENABLE_PROJECTS='clang;clang-tools-extra'",
    ),
    (
        "host ninja tblgen list",
        '\tninja -j "$TERMUX_PKG_MAKE_PROCESSES" clang-tblgen clang-tidy-confusable-chars-gen \\\n'
        '\t\tlldb-tblgen llvm-tblgen mlir-tblgen mlir-linalg-ods-yaml-gen\n',
        '\tninja -j "$TERMUX_PKG_MAKE_PROCESSES" clang-tblgen clang-tidy-confusable-chars-gen llvm-tblgen\n',
    ),
]
for label, old, new in edits:
    if old not in text:
        print(
            f"recipe-overrides: libllvm {label} drifted — re-review the trim",
            file=sys.stderr,
        )
        sys.exit(1)
    text = text.replace(old, new, 1)
path.write_text(text)
print("recipe-overrides: libllvm project sets and host tblgen list trimmed")
PY
  if grep -qF 'lld;lldb;mlir;openmp;polly' "$LIBLLVM_BUILD" || grep -qF "clang;clang-tools-extra;lldb;mlir" "$LIBLLVM_BUILD"; then
    echo "recipe-overrides: failed to trim the libllvm project sets" >&2
    exit 1
  fi
  if grep -q 'mlir-linalg-ods-yaml-gen' "$LIBLLVM_BUILD"; then
    echo "recipe-overrides: failed to trim the libllvm host tblgen list" >&2
    exit 1
  fi
  # 5. exclude the lldb/mlir/libpolly subpackages for CodeC arches
  for sub in lldb mlir libpolly; do
    subfile="$TREE/packages/libllvm/$sub.subpackage.sh"
    if [[ ! -f "$subfile" ]]; then
      echo "recipe-overrides: libllvm subpackage file missing (pinned-revision drift): $subfile" >&2
      exit 1
    fi
    if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES=' "$subfile"; then
      sed -i '1i TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64" # CodeC: lldb/mlir/polly are not built (build-time trim)' "$subfile"
    fi
    if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64"' "$subfile"; then
      echo "recipe-overrides: failed to exclude libllvm subpackage: $sub" >&2
      exit 1
    fi
  done
  # 6. remove target-coupled include lines that no longer exist after the
  #    backend trim (kept lines for missing files fail subpackage creation)
  for pair in "clang.subpackage.sh bin/amdgpu-arch" "clang.subpackage.sh bin/nvptx-arch" "clang.subpackage.sh bin/offload-arch" "lld.subpackage.sh bin/wasm-ld"; do
    subfile="$TREE/packages/libllvm/${pair%% *}"
    line="${pair#* }"
    if [[ ! -f "$subfile" ]]; then
      echo "recipe-overrides: libllvm subpackage file missing (pinned-revision drift): $subfile" >&2
      exit 1
    fi
    if ! grep -qxF "$line" "$subfile"; then
      echo "recipe-overrides: $subfile no longer lists '$line' (pinned-revision drift) — re-review the trim" >&2
      exit 1
    fi
    grep -vxF "$line" "$subfile" > "$subfile.codec-tmp"
    mv "$subfile.codec-tmp" "$subfile"
  done
  echo "recipe-overrides: libllvm trimmed to AArch64/X86 backends without lldb/mlir/polly (D10: 360-min ceiling recovery)"
else
  echo "recipe-overrides: libllvm recipe not found; skipping the build-time trim" >&2
fi

# The nodejs recipe (26.4.0-1 at the pinned revision) defines its own
# termux_step_create_debscripts() that emits a preinst notice (npm split out
# of nodejs at 25.3.0-1). CodeC policy forbids maintainer scripts for EVERY
# package (the five approved update-alternatives packages are the only
# exception), and the shared debscripts stub cannot help here: the recipe is
# sourced AFTER the step scripts, so a per-recipe definition overrides the
# stub and the deb ships with DEBIAN/preinst — which generate-repository
# rejects ("maintainer scripts are not allowed"). Same pattern as the
# python/python-pip neutralization: append a last-defined no-op. Fail loudly
# on pinned-revision drift.
NODEJS_BUILD="$TREE/packages/nodejs/build.sh"
if [[ -f "$NODEJS_BUILD" ]]; then
  if ! grep -q '^termux_step_create_debscripts()' "$NODEJS_BUILD"; then
    echo "recipe-overrides: nodejs recipe no longer defines its own termux_step_create_debscripts (pinned-revision drift) — re-review" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: no maintainer scripts for nodejs' "$NODEJS_BUILD"; then
    cat <<'SH' >> "$NODEJS_BUILD"

# CodeC: no maintainer scripts for nodejs — maintainer scripts are forbidden
# for every package. This recipe's own termux_step_create_debscripts (preinst
# npm-split notice) overrides the shared stub because recipes are sourced
# after the step scripts; neutralize it — appended last so this definition
# wins (bash last-definition-wins).
termux_step_create_debscripts() { :; }
SH
  fi
  if ! grep -q 'CodeC: no maintainer scripts for nodejs' "$NODEJS_BUILD"; then
    echo "recipe-overrides: failed to append nodejs debscripts override" >&2
    exit 1
  fi
  if tail -n 8 "$NODEJS_BUILD" | grep -q 'PREINST_EOF\|cat <<-'; then
    echo "recipe-overrides: nodejs recipe still emits a preinst after the override" >&2
    exit 1
  fi
  echo "recipe-overrides: nodejs ships without maintainer scripts"
else
  echo "recipe-overrides: nodejs recipe not found; skipping debscripts neutralization" >&2
fi

# The npm recipe (standalone since nodejs 25.3.0-1; 11.19.0 at the pinned
# revision) defines its own termux_step_create_debscripts() that emits a
# postinst notice (foreground-scripts config hint). Same CodeC policy and the
# same last-definition-wins no-op as nodejs/python-pip above. Fail loudly on
# pinned-revision drift.
NPM_BUILD="$TREE/packages/npm/build.sh"
if [[ -f "$NPM_BUILD" ]]; then
  if ! grep -q '^termux_step_create_debscripts()' "$NPM_BUILD"; then
    echo "recipe-overrides: npm recipe no longer defines its own termux_step_create_debscripts (pinned-revision drift) — re-review" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: no maintainer scripts for npm' "$NPM_BUILD"; then
    cat <<'SH' >> "$NPM_BUILD"

# CodeC: no maintainer scripts for npm — maintainer scripts are forbidden for
# every package. This recipe's own termux_step_create_debscripts (postinst
# foreground-scripts notice) overrides the shared stub because recipes are
# sourced after the step scripts; neutralize it — appended last so this
# definition wins (bash last-definition-wins).
termux_step_create_debscripts() { :; }
SH
  fi
  if ! grep -q 'CodeC: no maintainer scripts for npm' "$NPM_BUILD"; then
    echo "recipe-overrides: failed to append npm debscripts override" >&2
    exit 1
  fi
  if tail -n 8 "$NPM_BUILD" | grep -q 'POSTINST_EOF\|cat <<-'; then
    echo "recipe-overrides: npm recipe still emits a postinst after the override" >&2
    exit 1
  fi
  echo "recipe-overrides: npm ships without maintainer scripts"
else
  echo "recipe-overrides: npm recipe not found; skipping debscripts neutralization" >&2
fi

# The php recipe (8.5.1 at the pinned revision) builds every extension a
# desktop distro wants — and prices them into the source-build closure:
#   --with-ldap{,-sasl}   -> openldap
#   --with-pgsql/--with-pdo-pgsql (+ TERMUX_PKG_BUILD_DEPENDS="postgresql")
#                         -> postgresql
#   --with-apxs2          -> apache2 (apxs is referenced in the MAIN configure;
#                         post_make_install also patchelf's extension .so's
#                         against libexec/apache2)
#   --enable-gd --with-external-gd -> libgd (+ libpng/freetype/jpeg/webp/avif)
# A phone IDE runs `php` and `php -S` — none of those extensions. Trim the
# flags (the "shared" extensions then never build), drop the postgresql build
# dependency, DELETE the apache/ldap/pgsql/gd subpackage files (see below:
# exclusion can't keep their TERMUX_SUBPKG_DEPENDS out of the arch-neutral
# buildorder closure — the libgd file alone dragged libheif/gdk-pixbuf/
# libx264 into the langs legs of run 33598824226), and replace
# termux_step_post_make_install with a trimmed twin that skips the php-apache
# assembly and writes conf.d entries only for the extensions that still ship
# (sodium). php-fpm/php-sodium stay.
# Every removal verifies an exact upstream line first and fails loudly on
# pinned-revision drift.
PHP_DIR="$TREE/packages/php"
if [[ -d "$PHP_DIR" ]]; then
  PHP_BUILD="$PHP_DIR/build.sh"
  if [[ ! -f "$PHP_BUILD" ]]; then
    echo "recipe-overrides: php recipe build.sh missing (pinned-revision drift)" >&2
    exit 1
  fi
  # Exact lines from the pinned revision (termux-packages @
  # 1bbe66903526df2e8af51e704316bc68ede72603, packages/php/build.sh
  # TERMUX_PKG_EXTRA_CONFIGURE_ARGS). The gd php_cv_* cache lines stay: with
  # --enable-gd removed they are inert, and keeping them shrinks the diff.
  # Removal is a whole-line fixed-string filter (grep -vxF): no regex
  # escaping games — the flags contain '/', '$' and '.'.
  for flag in \
    '--with-ldap=shared,$TERMUX_PREFIX' \
    '--with-ldap-sasl' \
    '--with-pgsql=shared,$TERMUX_PREFIX' \
    '--with-pdo-pgsql=shared,$TERMUX_PREFIX' \
    '--with-apxs2=$TERMUX_PKG_TMPDIR/apxs-wrapper.sh' \
    '--enable-gd=shared,$TERMUX_PREFIX' \
    '--with-external-gd' \
  ; do
    if ! grep -qxF -- "$flag" "$PHP_BUILD"; then
      echo "recipe-overrides: php recipe no longer has the expected configure flag '$flag' (pinned-revision drift) — re-review the php trim" >&2
      exit 1
    fi
    grep -vxF -- "$flag" "$PHP_BUILD" > "$PHP_BUILD.codec-tmp"
    mv "$PHP_BUILD.codec-tmp" "$PHP_BUILD"
    if grep -qxF -- "$flag" "$PHP_BUILD"; then
      echo "recipe-overrides: failed to remove php configure flag '$flag'" >&2
      exit 1
    fi
  done
  echo "recipe-overrides: php trimmed apache/ldap/pgsql/gd configure flags"
  if ! grep -q '^TERMUX_PKG_BUILD_DEPENDS="postgresql"$' "$PHP_BUILD"; then
    echo "recipe-overrides: php recipe build-depends no longer has the expected postgresql line (pinned-revision drift) — re-review" >&2
    exit 1
  fi
  sed -i '/^TERMUX_PKG_BUILD_DEPENDS="postgresql"$/d' "$PHP_BUILD"
  if grep -q '^TERMUX_PKG_BUILD_DEPENDS=' "$PHP_BUILD"; then
    echo "recipe-overrides: failed to remove the postgresql build dependency from php" >&2
    exit 1
  fi
  echo "recipe-overrides: php builds without the postgresql build dependency"
  if ! grep -q '^termux_step_post_make_install()' "$PHP_BUILD"; then
    echo "recipe-overrides: php recipe no longer defines termux_step_post_make_install (pinned-revision drift) — re-review" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: php trimmed post_make_install' "$PHP_BUILD"; then
    cat <<'SH' >> "$PHP_BUILD"

# CodeC: php trimmed post_make_install — the trimmed build has no shared
# ldap/pgsql/gd extensions and no apache, so the upstream function (which
# assembles apache-specific extension copies and relinks them) can never
# pass. This twin keeps the remaining behavior: php-fpm config, the
# php.ini templates, conf.d entries only for extensions that still ship
# (sodium), and the phpize SED fix. Appended last so this definition wins
# (bash last-definition-wins).
termux_step_post_make_install() {
	mkdir -p $TERMUX_PREFIX/etc/php-fpm.d
	cp sapi/fpm/php-fpm.conf $TERMUX_PREFIX/etc/
	cp sapi/fpm/www.conf $TERMUX_PREFIX/etc/php-fpm.d/

	docdir=$TERMUX_PREFIX/share/doc/php
	mkdir -p $docdir
	for suffix in development production; do
		cp $TERMUX_PKG_SRCDIR/php.ini-$suffix $docdir/
	done

	# CodeC: conf.d entries only for extensions still built (sodium).
	local extdir="$TERMUX_PREFIX/etc/$TERMUX_PKG_NAME/conf.d"
	mkdir -p "$extdir"
	for ext in sodium; do
		echo "extension=$ext" > "$extdir/$ext.ini"
	done

	sed -i 's/SED=.*/SED=sed/' $TERMUX_PREFIX/bin/phpize
}
SH
  fi
  if ! grep -q 'CodeC: php trimmed post_make_install' "$PHP_BUILD"; then
    echo "recipe-overrides: failed to append php trimmed post_make_install" >&2
    exit 1
  fi
  # Only the winning (appended) definition may be scanned — the upstream
  # function above it legitimately still carries the apache assembly — and
  # comment lines are stripped so descriptive text can never false-trigger.
  if sed -n '/CodeC: php trimmed post_make_install/,$p' "$PHP_BUILD" | grep -v '^\s*#' | grep -qE 'patchelf --set-rpath|lib/php-apache'; then
    echo "recipe-overrides: php trimmed post_make_install still contains the apache assembly block" >&2
    exit 1
  fi
  if ! sed -n '/CodeC: php trimmed post_make_install/,$p' "$PHP_BUILD" | grep -v '^\s*#' | grep -q 'for ext in sodium; do'; then
    echo "recipe-overrides: php trimmed post_make_install lost the sodium-only conf.d loop" >&2
    exit 1
  fi
  # The excluded subpackages must be NEUTERED IN PLACE — neither plain
  # exclusion nor file deletion is sufficient:
  #  * TERMUX_SUBPKG_EXCLUDED_ARCHES alone only suppresses deb *creation*:
  #    the arch-neutral buildorder resolver still collects excluded
  #    subpackages' TERMUX_SUBPKG_DEPENDS into the build closure (run
  #    33598824226: php-gd's "libgd" edge dragged libheif → gdk-pixbuf +
  #    libde265 + libx264 into the langs legs — gdk-pixbuf's postinst
  #    tripped the repo validator, libx264's videolan URL is 404-rotten),
  #    and php-apache's "apache2, apr-util" edge bloats the same way.
  #  * DELETING the files orphans graph edges: phpmyadmin depends on the
  #    php-apache package and buildorder validates the whole tree on every
  #    invocation (run 33625141182: all six legs died at "Package
  #    phpmyadmin depends on non-existing package php-apache").
  # So per file: strip the TERMUX_SUBPKG_DEPENDS line (no closure edges),
  # keep the arch-exclusion marker (no deb is produced), keep the file
  # itself. Fail loudly on drift — either a missing file or a missing
  # depends line means the pinned revision restructured php packaging.
  for sub in php-apache php-apache-ldap php-apache-pgsql php-apache-sodium php-ldap php-pgsql php-gd; do
    subfile="$PHP_DIR/$sub.subpackage.sh"
    if [[ ! -f "$subfile" ]]; then
      echo "recipe-overrides: php subpackage file missing (pinned-revision drift): $subfile" >&2
      exit 1
    fi
    if grep -q '^TERMUX_SUBPKG_DEPENDS=' "$subfile"; then
      grep -v '^TERMUX_SUBPKG_DEPENDS=' "$subfile" > "$subfile.codec-tmp"
      mv "$subfile.codec-tmp" "$subfile"
      if grep -q '^TERMUX_SUBPKG_DEPENDS=' "$subfile"; then
        echo "recipe-overrides: failed to strip TERMUX_SUBPKG_DEPENDS from php subpackage: $sub" >&2
        exit 1
      fi
    elif ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64"' "$subfile"; then
      echo "recipe-overrides: php subpackage $sub lost its TERMUX_SUBPKG_DEPENDS line without a prior pass (pinned-revision drift) — re-review" >&2
      exit 1
    fi
    if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES=' "$subfile"; then
      sed -i '1i TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64" # CodeC: no apache/openldap/postgresql/libgd closures in the userland (dep edges stripped below in this file)' "$subfile"
    fi
    if ! grep -q '^TERMUX_SUBPKG_EXCLUDED_ARCHES="aarch64 x86_64"' "$subfile"; then
      echo "recipe-overrides: failed to exclude php subpackage: $sub" >&2
      exit 1
    fi
    echo "recipe-overrides: php subpackage $sub excluded AND dependency edge stripped (buildorder drags nothing from it)"
  done
  # php-apache additionally defines its own termux_step_create_subpkg_debscripts
  # (a notice postinst). Excluded arches already prevent its deb, but
  # neutralize anyway — the debscripts path must never survive a future
  # re-enable. Same last-defined-wins no-op convention as python-pip.
  PHP_APACHE_SUBPKG="$PHP_DIR/php-apache.subpackage.sh"
  if ! grep -q '^termux_step_create_subpkg_debscripts()' "$PHP_APACHE_SUBPKG"; then
    echo "recipe-overrides: php-apache subpackage no longer defines its own termux_step_create_subpkg_debscripts (pinned-revision drift) — re-review" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: no maintainer scripts for php-apache' "$PHP_APACHE_SUBPKG"; then
    cat >> "$PHP_APACHE_SUBPKG" <<'EOF'

# CodeC: no maintainer scripts for php-apache — the subpackage never ships
# (excluded arches + stripped depends); belt and braces for any future
# re-enable. Last definition wins.
termux_step_create_subpkg_debscripts() { :; }
EOF
  fi
  if ! grep -q 'CodeC: no maintainer scripts for php-apache' "$PHP_APACHE_SUBPKG"; then
    echo "recipe-overrides: failed to append php-apache debscripts override" >&2
    exit 1
  fi
  echo "recipe-overrides: php-apache ships without maintainer scripts"
else
  echo "recipe-overrides: php recipe not found; skipping the php trim" >&2
fi

# The lua54 recipe (5.4.8-10 at the pinned revision) registers bin/lua and
# bin/luac through the update-alternatives postinst generated from
# lua54.alternatives. CodeC's repository validator approves maintainer
# scripts only for the five reviewed alternatives packages (coreutils, less,
# nano, bat, util-linux); lua54 is not among them, so the generated deb would
# be rejected. A phone IDE never needs a second Lua version, so instead of
# reviewing/extending the allowlist: remove the .alternatives file (the
# alternatives step then emits nothing) and ship plain RELATIVE symlinks in
# termux_step_post_massage — bin/lua -> lua5.4, bin/luac -> luac5.4, and the
# matching renamed man pages (the recipe renames them pre-massage; massage
# compresses them, so the .gz targets exist when post_massage runs). Relative
# targets keep the massage symlink-relativizer a no-op. Fail loudly if the
# alternatives file vanishes or changes shape (a re-review is then due).
LUA54_DIR="$TREE/packages/lua54"
if [[ -d "$LUA54_DIR" ]]; then
  LUA54_ALT="$LUA54_DIR/lua54.alternatives"
  LUA54_BUILD="$LUA54_DIR/build.sh"
  if [[ ! -f "$LUA54_ALT" ]]; then
    echo "recipe-overrides: lua54.alternatives missing (pinned-revision drift) — re-review: bin/lua may now be provided differently" >&2
    exit 1
  fi
  if ! grep -q '^Alternative: bin/lua5.4$' "$LUA54_ALT" || ! grep -q '^Alternative: bin/luac5.4$' "$LUA54_ALT"; then
    echo "recipe-overrides: lua54.alternatives no longer registers lua5.4/luac5.4 (pinned-revision drift) — re-review the symlink override" >&2
    exit 1
  fi
  if [[ ! -f "$LUA54_BUILD" ]]; then
    echo "recipe-overrides: lua54 recipe build.sh missing (pinned-revision drift)" >&2
    exit 1
  fi
  rm -f "$LUA54_ALT"
  if [[ -e "$LUA54_ALT" ]]; then
    echo "recipe-overrides: failed to remove lua54.alternatives" >&2
    exit 1
  fi
  if ! grep -q 'CodeC: lua/luac plain symlinks' "$LUA54_BUILD"; then
    cat <<'SH' >> "$LUA54_BUILD"

# CodeC: lua/luac plain symlinks — the upstream .alternatives postinst is
# removed (maintainer scripts are approved only for the five reviewed
# packages), so provide the same links as plain relative symlinks in the
# package payload instead. At post_massage time the deb payload lives under
# $TERMUX_PKG_MASSAGEDIR — writing to plain $TERMUX_PREFIX (as the first
# version did) creates the links in the build staging only and the deb
# ships without them (device verified: `lua: command not found`).
termux_step_post_massage() {
	ln -sf lua5.4 "$TERMUX_PKG_MASSAGEDIR/$TERMUX_PREFIX/bin/lua"
	ln -sf luac5.4 "$TERMUX_PKG_MASSAGEDIR/$TERMUX_PREFIX/bin/luac"
	if [ -f "$TERMUX_PKG_MASSAGEDIR/$TERMUX_PREFIX/share/man/man1/lua5.4.1.gz" ]; then
		ln -sf lua5.4.1.gz "$TERMUX_PKG_MASSAGEDIR/$TERMUX_PREFIX/share/man/man1/lua.1.gz"
	fi
	if [ -f "$TERMUX_PKG_MASSAGEDIR/$TERMUX_PREFIX/share/man/man1/luac5.4.1.gz" ]; then
		ln -sf luac5.4.1.gz "$TERMUX_PKG_MASSAGEDIR/$TERMUX_PREFIX/share/man/man1/luac.1.gz"
	fi
}
SH
  fi
  if ! grep -q 'CodeC: lua/luac plain symlinks' "$LUA54_BUILD"; then
    echo "recipe-overrides: failed to append lua54 symlink override" >&2
    exit 1
  fi
  echo "recipe-overrides: lua54 ships bin/lua and bin/luac as plain symlinks (no .alternatives postinst)"
else
  echo "recipe-overrides: lua54 recipe not found; skipping alternatives removal" >&2
fi
