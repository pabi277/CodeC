#!/usr/bin/env bash
# Build a curated CodeC package closure from official Termux recipes.
# This deliberately never uses the dependency-download shortcut: all
# dependencies are rebuilt for com.codeci.ide and the CodeC prefix.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck disable=SC1091
source "$ROOT/properties.codec.sh"

ARCH="${1:-aarch64}"
# Optional second argument (Phase 20.1 CI split): a package GROUP name from
# properties.codec.sh (base / llvm / langs — CODEC_REPOSITORY_GROUP_* vars).
# Without it the full CODEC_REPOSITORY_PACKAGES union is built, byte-identical
# behavior to pre-split rounds (local runs, future single-leg debugging).
GROUP="${2:-}"

case "$ARCH" in
  aarch64|x86_64) ;;
  *) echo "build-package-repository: unsupported architecture: $ARCH" >&2; exit 2 ;;
esac

# Resolve the root list FIRST — with no filesystem side effects — so
# CODEC_REPO_DRY_RUN=1 can exercise group resolution in the host suite
# without touching the network, docker, git, or the worktree.
if [[ -n "$GROUP" ]]; then
  group_var="CODEC_REPOSITORY_GROUP_$(printf '%s' "$GROUP" | tr '[:lower:]' '[:upper:]')"
  group_list="${!group_var:-}"
  if [[ -z "$group_list" ]]; then
    echo "build-package-repository: unknown package group: $GROUP" >&2
    echo "known groups: $(compgen -v CODEC_REPOSITORY_GROUP_ | sed 's/^CODEC_REPOSITORY_GROUP_//' | tr 'A-Z' 'a-z' | tr '\n' ' ')" >&2
    exit 2
  fi
  PACKAGES=$(printf '%s\n' "$group_list" | awk 'NF { print $1 }')
else
  PACKAGES=$(printf '%s\n' "$CODEC_REPOSITORY_PACKAGES" | awk 'NF { print $1 }')
fi
if [[ -z "$PACKAGES" ]]; then
  echo "build-package-repository: no repository packages configured" >&2
  exit 2
fi

echo "CodeC repository roots ($ARCH${GROUP:+, group=$GROUP}):"
printf '  %s\n' $PACKAGES

# Testability hook: with CODEC_REPO_DRY_RUN=1 the script stops here, before
# any clone/build — the host suite exercises group resolution this way
# (rehearsals proved why: a flattened fixture once hid the real recipe
# shape from CI until the fail-loud guards tripped mid-dispatch).
if [[ "${CODEC_REPO_DRY_RUN:-0}" == "1" ]]; then
  echo "build-package-repository: dry run, stopping before clone/build"
  exit 0
fi

WORK="${CODEC_REPO_WORK:-$ROOT/.work/repository-$ARCH}"
SRC="$WORK/termux-packages"
DIST="$ROOT/dist/repository-$ARCH"
mkdir -p "$WORK" "$ROOT/dist"

if [[ ! -d "$SRC/.git" ]]; then
  git clone --filter=blob:none --no-checkout "$TERMUX_PACKAGES_REPO" "$SRC"
  git -C "$SRC" fetch --depth 1 origin "$TERMUX_PACKAGES_REF"
  git -C "$SRC" checkout --detach "$TERMUX_PACKAGES_REF"
fi

# Phase 108.1 fix (run 52711072348): the published builder image
# (ghcr.io/termux/package-builder) is a ROLLING tag, and it has stopped
# shipping the NDK this pin was verified against — both arch legs died with
# "NDK (/home/builder/lib/android-ndk-r29) not pointing at a directory!"
# before compiling a single package.
#
# So build the builder image from the PINNED tree's own Dockerfile instead:
# scripts/Dockerfile installs the SDK and NDK r29 with the SHA-256 pinned in
# scripts/setup-android-sdk.sh at this exact revision, which makes the
# toolchain part of the pin exactly like the recipes are. The rolling image
# would otherwise turn every chunk's build into a different compiler.
# CODEC_BUILD_BUILDER_IMAGE=0 restores the published image (quick local runs).
if [[ "${CODEC_USE_DOCKER:-1}" == "1" && "${CODEC_BUILD_BUILDER_IMAGE:-1}" == "1" ]]; then
  builder_image="${CODEC_BUILDER_IMAGE:-codec-package-builder:${TERMUX_PACKAGES_REF:0:12}}"
  if ! docker image inspect "$builder_image" >/dev/null 2>&1; then
    echo "build-package-repository: building $builder_image from the pinned Dockerfile"
    docker build --tag "$builder_image" "$SRC/scripts"
  fi
  export TERMUX_BUILDER_IMAGE_NAME="$builder_image"
  echo "build-package-repository: builder image: $TERMUX_BUILDER_IMAGE_NAME"
fi

# A retried leg re-runs this script in the SAME workspace, against a tree the
# earlier attempt already patched — and every patch here is written to apply
# exactly once, several of them failing loudly when their input has already been
# rewritten. Run 53095693391 proved the cost: attempt 1 stopped for an unrelated
# reason, attempt 2 then died in the override stage with
#   recipe-overrides: failed to rewrite apt sources.list block (matches=0)
# and the leg failed with neither a recipe error nor a build. So the tree is put
# back on its pin before patching again: `git checkout -- .` restores tracked
# files, which includes the `.alternatives` declarations the policy sweep removes
# and every sed/python edit. Untracked files (this workspace's own output) are
# left alone on purpose.
CODEC_PATCH_MARKER="$WORK/.tree-patched-once"
if [[ -f "$CODEC_PATCH_MARKER" ]]; then
  echo "build-package-repository: this tree was patched by an earlier attempt — restoring the pin first"
  if ! git -C "$SRC" checkout -- .; then
    echo "build-package-repository: could not restore the pinned tree; refusing to patch twice" >&2
    exit 1
  fi
fi

"$ROOT/scripts/apply-prefix.sh" "$SRC"
"$ROOT/scripts/apply-recipe-overrides.sh" "$SRC"
touch "$CODEC_PATCH_MARKER"

# Keep the build output limited to this architecture. The package builder will
# still place the complete source-built dependency closure in output/.
rm -rf "$SRC/output" "$SRC/debs"

# A leg that dies on a flaky source host is retried by the workflow (see
# package-repository.yml). The retry runs this script again in the same
# workspace, so it must not rebuild what the first attempt already produced:
# every root that finished is recorded here and skipped on the next pass.
# Within one job this is exactly the resume semantics we want; a fresh job has a
# fresh WORK, so nothing is ever skipped across dispatches.
BUILT_MARKER="$WORK/built-$ARCH${GROUP:+-$GROUP}.txt"
mkdir -p "$WORK"
touch "$BUILT_MARKER"

# -F, not -f: -f only forces the root to rebuild and lets build-package.sh
# DOWNLOAD its dependencies as prebuilt debs from the upstream termux repository
# (termux_step_get_dependencies.sh). Those debs carry the com.termux prefix, so
# extracting them into a com.codeci.ide build puts every file at the wrong path:
# the dependency is then invisible to pkg-config and to the linker while looking
# "installed". That mechanism is real and it is why -F is the default, but it is
# NOT the pulseaudio story: under -F the leg still reports 'Dependency "sndfile"
# not found (tried pkg-config)' with libsndfile force-built into the same prefix
# (run 52941806397 — libopus, libvorbis, libsoxr, abseil-cpp,
# libwebrtc-audio-processing, speexdsp and pulseaudio itself all in that single
# step), and making libsndfile the group's first root changed nothing (run
# 52923489347). The pkgconfig listing below is what decides that question; -F is
# still the default because it is the only way the published channel can contain
# a complete dependency graph.
#
# -C is the companion: termux_step_cleanup_packages.sh deletes OTHER packages'
# build trees when free space drops below its threshold. K15's aarch64 leg reached
# 84% used / 25 GB free while building lynx — qpdf, poppler and ghostscript's
# sources had filled the runner (run 52896401745) — and a full disk looks exactly
# like a silent death in the log.
#
# Diagnostics, because "the library is installed but pkg-config cannot see it"
# has now cost four legs (K10 JVM heavy twice, K16 heavy, and the K5 glib scare).
# Ask the very container that built the root which .pc files the prefix holds:
# the line is greppable and cheap, and it turns the next such failure into a fact
# instead of a theory — pulseaudio keeps finding dbus-1 and glib-2.0 there while
# missing sndfile, even with libsndfile force-built into the same prefix.
list_pkgconfig() {
  local label="$1" listing
  # The listing is captured and re-printed rather than streamed: the container's
  # `tr '\n' ' '` leaves no trailing newline, so a streamed line glued itself to
  # the NEXT log line and hid a banner — run 52941671786's aarch64 leg reported
  # "last banner: qpdf" while poppler was building, and the one line that would
  # have said where it died was unreadable.
  listing="$(cd "$SRC" && \
    CONTAINER_NAME="${CODEC_CONTAINER_NAME:-codec-package-repository-${ARCH}}" \
      ./scripts/run-docker.sh bash -lc "ls '/data/data/${TERMUX_APP_PACKAGE}/files/usr/lib/pkgconfig' 2>/dev/null | tr '\\n' ' '" \
    2>/dev/null)" || listing="(listing failed)"
  echo "CODEC_PKGCONFIG ${label}: ${listing}"
}

# The listing has to survive a failure too, and that is the whole point of it:
# the annotation that arrives names the package that DIED, and the listing that
# would explain it is only emitted after a root that finishes. A trap keeps the
# diagnostic inside the container — which still exists after a failed exec — and
# labels it with the root that was being built when the leg stopped.
CODEC_CURRENT_ROOT=""
trap 'rc=$?; if (( rc != 0 )) && [[ -n "${CODEC_CURRENT_ROOT:-}" && "${CODEC_USE_DOCKER:-1}" == "1" ]]; then list_pkgconfig "${CODEC_CURRENT_ROOT} (failed)" || true; where_pc || true; fi' EXIT

# Run 52947875952 answered the first half of the sndfile question and asked the
# second: after libsndfile was force-built the prefix held 122 .pc files, every
# one of them abseil's, and not one from libopus, libvorbis, libsoxr, speexdsp —
# or libsndfile. Yet pulseaudio's meson found dbus-1 1.16.2 and glib-2.0 2.88.3
# two minutes earlier from "the same prefix". So the deps' pkg-config files live
# somewhere else in the container, and guessing that path has already cost more
# legs than it is worth. This prints every pkgconfig directory the container has,
# with a count, in one line.
where_pc() {
  local found
  found="$(cd "$SRC" && \
    CONTAINER_NAME="${CODEC_CONTAINER_NAME:-codec-package-repository-${ARCH}}" \
      ./scripts/run-docker.sh bash -lc '
        for d in $(find /data /home/builder/.termux-build -maxdepth 8 -type d -name pkgconfig 2>/dev/null); do
          printf "%s=%s " "$d" "$(ls "$d" 2>/dev/null | wc -l)"
        done
        printf "| sndfile.pc: "
        find /data /home/builder/.termux-build -name sndfile.pc 2>/dev/null | head -3 | tr "\n" " "
      ' 2>/dev/null)" || found="(search failed)"
  echo "CODEC_PCWHERE ${found}"
}

# A retried leg resumes instead of starting the root again from zero: termux's
# -c continues from the step that was in progress. This is what makes a retry
# affordable for a silent death (k4's both legs died inside mc's massage, k15's
# inside a dependency download) as well as for a host timeout — and it is also
# why retrying a DETERMINISTIC failure is cheap: configure fails in seconds
# rather than recompiling an hour of C.
CONTINUE_ARGS=()
if [[ "${CODEC_CONTINUE_BUILD:-0}" == "1" ]]; then
  CONTINUE_ARGS+=("-c")
fi

build_one() {
  local package="$1"
  local status=0
  CODEC_CURRENT_ROOT="$package"
  # The banner is what makes a failed leg name the package it died on: the tail
  # of the build log is otherwise an anonymous wall of compiler output, and the
  # workflow's failure step greps exactly this line.
  echo "===== building $package for $ARCH ====="
  # The last 200 lines of THIS root's own output, kept apart from the leg log.
  # The failure annotation can only carry 3900 bytes, and it was spending them on
  # the override stage — the whole file's tail was the last retry's startup, not
  # the build that died. k14's libwebp stopped twice on both arches with nothing
  # readable (525k, 327k, 325k log lines and no error in any of them; runs
  # 53106266542, 53130586338, 53155358148) precisely because the annotation was
  # looking at the wrong end of the file.
  local root_tail="$WORK/build-last-root.txt"
  : > "$root_tail"
  if [[ "${CODEC_USE_DOCKER:-1}" == "1" ]]; then
    if [[ ! -x "$SRC/scripts/run-docker.sh" ]]; then
      echo "build-package-repository: official run-docker.sh is missing" >&2
      exit 2
    fi
    (cd "$SRC" && \
      CONTAINER_NAME="${CODEC_CONTAINER_NAME:-codec-package-repository-${ARCH}}" \
        ./scripts/run-docker.sh ./build-package.sh -a "$ARCH" -F -C ${CONTINUE_ARGS[@]+"${CONTINUE_ARGS[@]}"} "$package") \
      2>&1 | tee >(tail -n 200 > "$root_tail") || status=$?
  else
    echo "build-package-repository: CODEC_USE_DOCKER=0 (host build)" >&2
    (cd "$SRC" && ./build-package.sh -a "$ARCH" -F -C ${CONTINUE_ARGS[@]+"${CONTINUE_ARGS[@]}"} "$package") \
      2>&1 | tee >(tail -n 200 > "$root_tail") || status=$?
  fi
  # A leg that stops without printing anything is a leg we cannot explain, and
  # four of them have now cost hours: k15's x86_64 inside the symbol check, k4's
  # x86_64 twice inside mc, k14's both arches inside libwebp (runs 52941671786,
  # 53112560869, 53106266542). The container's exit status is the one fact the
  # build log cannot lose, so it is printed as a line of its own — 137 means the
  # kernel's OOM killer took it, 143 SIGTERM, anything else a real recipe error
  # that the log will also have shown.
  if [[ "$status" != 0 ]]; then
    # Give the tail writer a moment to flush before the annotation step reads it.
    sleep 1
    # A file as well as a line: GitHub keeps only a dozen annotations per check run
    # and drops the rest silently, so the exit status must ride in the one
    # annotation that is always emitted first.
    printf '%s %s %s\n' "$package" "$ARCH" "$status" > "$WORK/last-exit.txt"
    echo "CodeC: $package for $ARCH exited $status"
    if [[ "$status" == 137 ]]; then
      echo "CodeC: 137 is SIGKILL — the container was killed (out of memory), not a recipe error"
      free -m | sed 's/^/CodeC: memory /' || true
    fi
    return "$status"
  fi
  list_pkgconfig "$package"
}

for package in $PACKAGES; do
  if grep -qxF "$package" "$BUILT_MARKER"; then
    echo "===== skipping $package for $ARCH (built earlier in this job) ====="
    continue
  fi
  build_one "$package"
  printf '%s\n' "$package" >> "$BUILT_MARKER"
done

DEB_DIR="$SRC/output"
[[ -d "$DEB_DIR" ]] || DEB_DIR="$SRC/debs"
[[ -d "$DEB_DIR" ]] || {
  echo "build-package-repository: no package output directory" >&2
  exit 1
}

# The generator has to know which packages are ROOTS: an empty root is a channel
# hole and must fail, while an empty subpackage is simply not published.
CODEC_REPO_ROOTS="$PACKAGES" \
  "$ROOT/scripts/generate-repository.sh" "$DEB_DIR" "$DIST" "$ARCH"
echo "build-package-repository: wrote $DIST"
