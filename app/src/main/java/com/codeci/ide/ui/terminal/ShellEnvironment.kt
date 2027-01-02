package com.codeci.ide.ui.terminal

import android.content.Context
import android.os.Build
import android.os.Environment
import com.codeci.ide.ui.projects.StorageAccessAndroid
import com.codeci.ide.ui.services.CompilerSettings
import com.codeci.ide.ui.services.EmbeddedCompiler
import com.codeci.ide.ui.utils.AppLogger
import com.codeci.ide.ui.utils.FileManager
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Phase-1 Mini-Termux userland that lives under the app-private prefix
 * (`/data/data/com.codeci.ide/files/usr`).
 *
 * Writes the `cc` frontend (wired to the embedded TCC), a `pkg` placeholder
 * and a `bash` shim so the terminal can `exec bash` before a real bootstrap
 * lands. After Phase 2 extract, [resolveShell] prefers ELF bash/busybox.
 * Script bodies are pure strings so they are unit-tested.
 */
object ShellEnvironment {
    const val BOOTSTRAP_VERSION = "27"
    const val PREFIX_NAME = "usr"
    const val HOME_NAME = "home"
    /**
     * Phase 109 — the channel is eight small repositories, not one big tree.
     *
     * GitHub Pages is a website host with a 1 GB soft limit, and the single apt
     * tree passed it (the Pages artifact reached 1,092,662,725 bytes), so the
     * tree moved to an object store and was split into family repositories the
     * way Termux ships termux-main / termux-x11 / termux-root. `core` carries the
     * whole dependency closure and is the only family enabled by default; the
     * other seven carry roots and a user adds them when they want them
     * (`pkg family add tools`).
     */
    const val PACKAGE_REPOSITORY_BASE_URL = "https://packages.codec.dev/apt"
    const val PACKAGE_REPOSITORY_CORE_URL = "$PACKAGE_REPOSITORY_BASE_URL/core"
    /**
     * The card-free channel: one GitHub release per family, a flat tree inside it.
     *
     * An object store needs a payment method before it will switch on, and this
     * project does not have one, so the same signed families are also published as
     * releases — `<this>/apt-core`, `<this>/apt-tools`, … — where release assets
     * live in one flat name space and apt reads them as `deb <url> ./`.
     */
    const val PACKAGE_REPOSITORY_RELEASES_URL = "https://github.com/pabi277/CodeC/releases/download"
    const val PACKAGE_REPOSITORY_RELEASES_TAG_PREFIX = "apt"
    /** The pre-split tree, still served while a device has not migrated yet. */
    const val PACKAGE_REPOSITORY_LEGACY_URL = "https://pabi277.github.io/CodeC/dev"
    /** Transports, in the order they are tried: store, then releases, then legacy. */
    val PACKAGE_REPOSITORY_TRANSPORTS = listOf("store", "releases", "legacy")
    /**
     * The old single-tree URL. Kept as the name the rest of the app and the trust
     * screen already use, because a device that has never reached the store still
     * updates from it — see [repositoryLayout].
     */
    const val PACKAGE_REPOSITORY_URL = PACKAGE_REPOSITORY_LEGACY_URL
    val PACKAGE_REPOSITORY_FAMILIES = listOf("core", "tools", "net", "langs", "text", "gui", "media", "docs")
    val PACKAGE_REPOSITORY_DEFAULT_FAMILIES = listOf("core")
    const val PACKAGE_REPOSITORY_SUITE = "stable"
    const val PACKAGE_REPOSITORY_COMPONENT = "main"
    const val PACKAGE_REPOSITORY_KEYRING = "codec-archive-keyring-v1.gpg"
    const val SIGNING_SUBKEY_FINGERPRINT = "328500868CE9B0F74B62CEFC1D7D52F6F8135015"
    const val SIGNING_PRIMARY_FINGERPRINT = "3185B4D219C5EF30B263F5E50A458891ED0FB8D3"

    data class RepositoryTrustInfo(
        val channelName: String,
        val repositoryUrl: String,
        val repositoryUrls: List<String> = emptyList(),
        val families: List<String> = emptyList(),
        val suite: String,
        val component: String,
        val keyringName: String,
        val signingFingerprint: String,
        val keyringFile: File,
        val keyringInstalled: Boolean,
        val keyringSize: Long,
        val userlandInstalled: Boolean,
        val arch: String?
    )

    /**
     * Which repository layout this device is on: `families` (the store) or
     * `legacy` (the single pre-split tree). The pkg frontend records what it
     * actually reached in `var/lib/codec-pkg/layout`, and the app only reports it.
     */
    fun repositoryLayout(prefix: File): String =
        if (layoutFile(prefix).let { it.isFile && it.readText().trim() == "legacy" }) "legacy" else "families"

    /**
     * Where this device actually reached the channel last time: `store`, `releases`
     * or `legacy`. The pkg frontend probes them in that order and records the one
     * that answered, which is why switching the channel to an object store later
     * needs no app release — the next `pkg update` simply finds it first.
     */
    fun repositoryTransport(prefix: File): String {
        val stored = layoutFile(prefix).let { if (it.isFile) it.readText().trim() else "" }
        // `families` is what the first build of this code wrote; treat it as store.
        val normalized = if (stored == "families") "store" else stored
        return if (normalized in PACKAGE_REPOSITORY_TRANSPORTS) normalized else "store"
    }

    /** The URL of one family on the transport this device is on. */
    fun familyUrl(prefix: File, family: String): String = when (repositoryTransport(prefix)) {
        "releases" -> "$PACKAGE_REPOSITORY_RELEASES_URL/$PACKAGE_REPOSITORY_RELEASES_TAG_PREFIX-$family"
        "legacy" -> PACKAGE_REPOSITORY_LEGACY_URL
        else -> "$PACKAGE_REPOSITORY_BASE_URL/$family"
    }

    /**
     * Families this device installs from. `core` until the user adds another one
     * with `pkg family add <name>`; unknown names are ignored rather than sent
     * to a 404.
     */
    fun enabledFamilies(prefix: File): List<String> {
        val stored = File(packageStateDir(prefix), "families")
        if (!stored.isFile) return PACKAGE_REPOSITORY_DEFAULT_FAMILIES
        val names = stored.readText()
            .split(',', ' ', '\n', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it in PACKAGE_REPOSITORY_FAMILIES }
            .distinct()
        return if (names.isEmpty()) PACKAGE_REPOSITORY_DEFAULT_FAMILIES else names
    }

    /** Every `deb` URL the device would install from right now, in order. */
    fun repositoryUrls(prefix: File): List<String> = when (repositoryTransport(prefix)) {
        "legacy" -> listOf(PACKAGE_REPOSITORY_LEGACY_URL)
        else -> enabledFamilies(prefix).map { familyUrl(prefix, it) }
    }

    /** The `deb` line apt is given for one URL on the current transport. */
    fun sourcesLine(prefix: File, url: String): String {
        val options = "[signed-by=${prefix.absolutePath}/etc/apt/keyrings/$PACKAGE_REPOSITORY_KEYRING]"
        // A flat repository (a GitHub release) has no suite and no component: apt
        // selects it with `./`, which is what tells it to look for Packages, Release
        // and InRelease in the same directory as the debs.
        return if (repositoryTransport(prefix) == "releases") {
            "deb $options $url ./"
        } else {
            "deb $options $url $PACKAGE_REPOSITORY_SUITE $PACKAGE_REPOSITORY_COMPONENT"
        }
    }

    private fun packageStateDir(prefix: File): File = File(prefix, "var/lib/codec-pkg")

    private fun layoutFile(prefix: File): File = File(packageStateDir(prefix), "layout")

    fun getRepositoryTrustInfo(filesDir: File): RepositoryTrustInfo {
        val prefix = prefixDir(filesDir)
        val keyring = File(prefix, "etc/apt/keyrings/$PACKAGE_REPOSITORY_KEYRING")
        val isUserland = hasRealUserland(prefix)
        val arch = UserlandManifest.archNameForAbis(Build.SUPPORTED_ABIS ?: emptyArray())
        val urls = repositoryUrls(prefix)
        val families = if (repositoryTransport(prefix) == "legacy") emptyList() else enabledFamilies(prefix)
        return RepositoryTrustInfo(
            channelName = "Development ($PACKAGE_REPOSITORY_SUITE/$PACKAGE_REPOSITORY_COMPONENT" +
                (if (families.isEmpty()) "" else ", ${families.joinToString("+")}") + ")",
            repositoryUrl = urls.firstOrNull() ?: PACKAGE_REPOSITORY_CORE_URL,
            repositoryUrls = urls,
            families = families,
            suite = PACKAGE_REPOSITORY_SUITE,
            component = PACKAGE_REPOSITORY_COMPONENT,
            keyringName = PACKAGE_REPOSITORY_KEYRING,
            signingFingerprint = SIGNING_SUBKEY_FINGERPRINT,
            keyringFile = keyring,
            keyringInstalled = keyring.exists() && keyring.length() > 0,
            keyringSize = if (keyring.exists()) keyring.length() else 0L,
            userlandInstalled = isUserland,
            arch = arch
        )
    }

    suspend fun checkRepositoryOnline(
        url: String = PACKAGE_REPOSITORY_CORE_URL,
        suite: String = PACKAGE_REPOSITORY_SUITE
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val inreleaseUrl = "$url/dists/$suite/InRelease"
            val conn = (URL(inreleaseUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = true
            }
            conn.responseCode in 200..399
        } catch (_: Exception) {
            false
        }
    }

    /**
     * dpkg and every published `.deb` record the userland prefix using
     * Android's canonical `/data/data/` spelling, while
     * [android.content.Context.getFilesDir] reports the `/data/user/0/`
     * user-emulation alias on modern Android. The two names address the same
     * inodes, so dpkg/apt never notice — but a manual `update-alternatives`
     * that mixes them fails with a `Cross-device link` error, and greps over
     * `--display` output mismatch (KI-2). This helper resolves the shell's
     * exported `$PREFIX` to the dpkg-recorded spelling so `update-alternatives`
     * and the dpkg DB agree; Termux hardcodes its `/data/data` prefix the same
     * way. No-op for any other prefix (host-test temp dirs, secondary users).
     *
     * IMPORTANT: this is applied ONLY to the `$PREFIX` value exported into the
     * shell environment ([buildEnv], [profileScript]) — never to [prefixDir],
     * which the bootstrap installer uses for real filesystem operations. The
     * `/data/data` and `/data/user/0` names resolve to the same inodes, so the
     * installer and the exported variable stay consistent without rewriting the
     * installer's paths.
     */
    fun canonicalPrefix(path: String): String = CodecApiProtocol.canonicalUserPrefix(path)

    fun prefixDir(filesDir: File): File = File(filesDir, PREFIX_NAME)

    fun homeDir(filesDir: File): File = File(filesDir, HOME_NAME)

    fun binDir(prefix: File): File = File(prefix, "bin")
    fun etcDir(prefix: File): File = File(prefix, "etc")
    fun tmpDir(prefix: File): File = File(prefix, "tmp")

    /**
     * Phase 104.1 — the `~/.profile` a login bash reads: the prefix profile,
     * then `~/.bashrc` when it exists (login bash does not read `.bashrc` by
     * itself, so this is where the rc load happens).
     */
    fun homeProfileScript(etcProfile: String): String =
        ". ${TerminalHandoff.shellEscape(etcProfile)}\n" +
            "if [ -f \"\$HOME/.bashrc\" ]; then . \"\$HOME/.bashrc\"; fi\n"

    fun ccScript(): String = """
        #!/system/bin/sh
        # CodeC cc — frontend for the embedded TCC compiler (Phase 1).
        if [ ! -x "${'$'}{TCC_BIN:-}" ]; then
          echo "cc: built-in TCC is not available on this device." >&2
          echo "cc: reinstall the app, or pick another Compiler Engine in Settings." >&2
          exit 127
        fi
        if [ ! -d "${'$'}{TCC_BUNDLE:-}" ]; then
          echo "cc: TCC support files missing. Open the editor and tap RUN once to extract them." >&2
          exit 127
        fi
        CWD=${'$'}(pwd)
        outfile=""
        out_next=0
        # Rebuild the argument list with each source path converted to an
        # absolute one, keeping every argument a SEPARATE word. The old code
        # flattened them into a string and expanded it unquoted, so a source
        # path with a space ("C Programming/02_..._of_three.c") was word-split
        # and tcc only saw "C" (owner bug 2026-09-09).
        arg_count=${'$'}#
        while [ "${'$'}arg_count" -gt 0 ]; do
          arg="${'$'}1"
          shift
          arg_count=${'$'}((arg_count - 1))
          if [ "${'$'}out_next" = 1 ]; then
            case "${'$'}arg" in
              /*) ;;
              *) arg="${'$'}CWD/${'$'}arg" ;;
            esac
            outfile="${'$'}arg"
            out_next=0
            continue
          fi
          case "${'$'}arg" in
            -o) out_next=1; continue ;;
            -*) ;;
            *)
              case "${'$'}arg" in
                /*) ;;
                *)
                  if [ -e "${'$'}CWD/${'$'}arg" ]; then
                    arg="${'$'}CWD/${'$'}arg"
                  elif [ -n "${'$'}CODEC_PROJECTS" ] && [ -e "${'$'}CODEC_PROJECTS/${'$'}arg" ]; then
                    arg="${'$'}CODEC_PROJECTS/${'$'}arg"
                  else
                    arg="${'$'}CWD/${'$'}arg"
                  fi
                  if [ ! -e "${'$'}arg" ]; then
                    echo "cc: not found: ${'$'}arg" >&2
                    echo "cc: save the file in the Editor, then run: cc main.c -o a.out" >&2
                    exit 1
                  fi
                  ;;
              esac
              ;;
          esac
          set -- "${'$'}@" "${'$'}arg"
        done
        if [ -z "${'$'}outfile" ]; then
          outfile="${'$'}CWD/a.out"
        fi
        cd "${'$'}TCC_BUNDLE" || exit 1
        extra="-nostdlib -static"
        [ -n "${'$'}CC_STD" ] && extra="${'$'}extra -std=${'$'}CC_STD"
        [ -n "${'$'}CC_WARN" ] && extra="${'$'}extra ${'$'}CC_WARN"
        [ -n "${'$'}CC_OPT" ] && extra="${'$'}extra ${'$'}CC_OPT"
        extra="${'$'}extra -I include-tcc -I include -B . -L ."
        [ ! -f codec_stdio.o ] && [ -f codec_stdio.c ] && "${'$'}TCC_BIN" -c -I include-tcc -I include -o codec_stdio.o codec_stdio.c
        # Same order as EmbeddedCompiler.buildCompileCommand: archives then -o last.
        # "$@" carries each converted argument as its own word, so a source
        # path containing spaces reaches TCC intact.
        # Do not exec: we must chmod +x the ELF afterwards or ./a.out is denied.
        # shellcheck disable=SC2086
        "${'$'}TCC_BIN" ${'$'}extra crt1.o crti.o codec_stdio.o "${'$'}@" libtcc1.a libc.a libtcc1.a libc.a crtn.o -o "${'$'}outfile"
        status=${'$'}?
        if [ "${'$'}status" -eq 0 ] && [ -n "${'$'}outfile" ] && [ -f "${'$'}outfile" ]; then
          chmod 755 "${'$'}outfile" 2>/dev/null
        fi
        exit ${'$'}status
    """.trimIndent() + "\n"

    fun pkgScript(): String = """
        #!/system/bin/sh
        # CodeC pkg — guarded frontend for the CodeC-only apt/dpkg backend.
        # This script never reads an ambient Termux sources.list.
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        # Maintainer scripts are generated at build time with the canonical
        # /data/data/ prefix; on a running device Android exposes the same
        # location as /data/user/0/ (a symlink alias). Build the expected
        # alternative specs against the canonical form so the byte check
        # matches the generated postinst/prerm.
        case "${'$'}PREFIX" in
          /data/user/0/*) CANON_PREFIX="/data/data/${'$'}{PREFIX#/data/user/0/}" ;;
          *) CANON_PREFIX="${'$'}PREFIX" ;;
        esac
        # Phase 109 — the channel is a set of family repositories on an object
        # store, not one 1 GB tree on a website host. `core` carries the whole
        # dependency closure and is the only family enabled by default; the other
        # seven carry roots and are added on request (`pkg family add tools`).
        # A device that has not migrated yet still updates from the old single
        # tree, so the layout is remembered in ${'$'}STATE/layout.
        REPOSITORY_BASE="${PACKAGE_REPOSITORY_BASE_URL}"
        RELEASES_BASE="${PACKAGE_REPOSITORY_RELEASES_URL}"
        RELEASE_TAG_PREFIX="${PACKAGE_REPOSITORY_RELEASES_TAG_PREFIX}"
        LEGACY_REPOSITORY="${PACKAGE_REPOSITORY_LEGACY_URL}"
        ALL_FAMILIES="${PACKAGE_REPOSITORY_FAMILIES.joinToString(" ")}"
        SUITE="${PACKAGE_REPOSITORY_SUITE}"
        COMPONENT="${PACKAGE_REPOSITORY_COMPONENT}"
        STATE="${'$'}PREFIX/var/lib/codec-pkg"
        SOURCES="${'$'}STATE/sources.list"
        FAMILIES_FILE="${'$'}STATE/families"
        LAYOUT_FILE="${'$'}STATE/layout"
        CACHE="${'$'}PREFIX/var/cache/apt/archives"
        LOCK="${'$'}STATE/lock"
        KEYRING="${'$'}PREFIX/etc/apt/keyrings/${PACKAGE_REPOSITORY_KEYRING}"
        MIN_FREE_KB=32768

        error() {
          echo "pkg: ${'$'}*" >&2
          exit 1
        }

        # Three ways the same signed channel is served, in the order they are
        # tried: an object store (families under /apt), a GitHub release per family
        # (flat trees, no payment method needed), and the old single tree. The one
        # that answered last time is remembered, but the order above decides: when
        # a store appears, the next update finds it first and moves the device.
        layout() {
          _layout="${'$'}(cat "${'$'}LAYOUT_FILE" 2>/dev/null || true)"
          case "${'$'}_layout" in
            releases|legacy) printf '%s\n' "${'$'}_layout" ;;
            families|store) printf '%s\n' store ;;
            *) printf '%s\n' store ;;
          esac
        }

        # The URL of one family on a named transport.
        url_on() {
          case "${'$'}1" in
            releases) printf '%s\n' "${'$'}RELEASES_BASE/${'$'}{RELEASE_TAG_PREFIX}-${'$'}2" ;;
            legacy) printf '%s\n' "${'$'}LEGACY_REPOSITORY" ;;
            *) printf '%s\n' "${'$'}REPOSITORY_BASE/${'$'}2" ;;
          esac
        }

        # Where that transport keeps its signed index.
        index_url() {
          case "${'$'}1" in
            releases) printf '%s\n' "${'$'}2/InRelease" ;;
            *) printf '%s\n' "${'$'}2/dists/${'$'}SUITE/InRelease" ;;
          esac
        }

        set_layout() {
          printf '%s\n' "${'$'}1" > "${'$'}LAYOUT_FILE" 2>/dev/null || true
        }

        enabled_families() {
          # One or more names in ${'$'}FAMILIES_FILE, separated by spaces, commas or
          # newlines. Anything unknown is dropped: a typo must not become a 404 in
          # the middle of an install.
          _names=""
          if [ -s "${'$'}FAMILIES_FILE" ]; then
            _names="${'$'}(tr ', ' '  ' < "${'$'}FAMILIES_FILE" 2>/dev/null | tr '\t' ' ' | tr -s ' ')"
          fi
          _kept=""
          for _name in ${'$'}_names; do
            for _known in ${'$'}ALL_FAMILIES; do
              if [ "${'$'}_name" = "${'$'}_known" ]; then
                case " ${'$'}_kept " in
                  *" ${'$'}_name "*) ;;
                  *) _kept="${'$'}{_kept}${'$'}{_kept:+ }${'$'}_name" ;;
                esac
                break
              fi
            done
          done
          [ -n "${'$'}_kept" ] || _kept=core
          printf '%s\n' "${'$'}_kept"
        }

        repository_urls() {
          if [ "${'$'}(layout)" = legacy ]; then
            printf '%s\n' "${'$'}LEGACY_REPOSITORY"
            return 0
          fi
          for _family in ${'$'}(enabled_families); do
            url_on "${'$'}(layout)" "${'$'}_family"
          done
        }

        write_sources() {
          # Only this file is supplied to apt. sourceparts=- prevents a stale
          # sources.list.d from mixing another repository into the transaction.
          : > "${'$'}SOURCES" || error "cannot write ${'$'}SOURCES"
          _options="[signed-by=${'$'}CANON_PREFIX/etc/apt/keyrings/${PACKAGE_REPOSITORY_KEYRING}]"
          for _url in ${'$'}(repository_urls); do
            case "${'$'}(layout)" in
              releases)
                # A flat repository (a release asset has no directories) is
                # selected with './': apt finds Packages and Release beside the debs.
                printf '%s\n' "deb ${'$'}_options ${'$'}_url ./" >> "${'$'}SOURCES"
                ;;
              *)
                printf '%s\n' "deb ${'$'}_options ${'$'}_url ${'$'}SUITE ${'$'}COMPONENT" >> "${'$'}SOURCES"
                ;;
            esac
          done
          [ -s "${'$'}SOURCES" ] || error "no CodeC repository is enabled"
        }

        # Fetch a URL with whatever tool the userland has. Defined once, because
        # both the signature preflight and the layout probe need it.
        fetch_metadata() {
          dest="${'$'}1"
          url="${'$'}2"
          _limit="${'$'}{3:-120}"
          if [ -x "${'$'}PREFIX/bin/curl" ]; then
            "${'$'}PREFIX/bin/curl" -fsSL --max-time "${'$'}_limit" -o "${'$'}dest" "${'$'}url"
          elif [ -x "${'$'}PREFIX/bin/python3" ]; then
            "${'$'}PREFIX/bin/python3" -c 'import sys, urllib.request; urllib.request.urlretrieve(sys.argv[1], sys.argv[2])' "${'$'}url" "${'$'}dest"
          elif [ -x "${'$'}PREFIX/bin/wget" ]; then
            "${'$'}PREFIX/bin/wget" -q -T "${'$'}_limit" -O "${'$'}dest" "${'$'}url"
          else
            return 1
          fi
        }

        # Phase 71.1 — how did the last package operation END? The app used to
        # guess from the disk alone, so a failed install left the Packages row
        # on a disabled INSTALLING button forever. Every install / upgrade /
        # uninstall / update now leaves ONE line for the app to read:
        #   <epoch-seconds> <command> <exit-status> <package names…>
        # Written on the way out (also for early error() exits), replaced
        # atomically, never printed — the command the user sees is unchanged.
        LOCK_HELD=0
        COMMAND=""
        TARGETS=""
        record_result() {
          case "${'$'}COMMAND" in
            install|i|upgrade|uninstall|remove|rm|update) ;;
            *) return 0 ;;
          esac
          mkdir -p "${'$'}STATE" 2>/dev/null || return 0
          printf '%s %s %s %s\n' "${'$'}(date +%s 2>/dev/null || echo 0)" "${'$'}COMMAND" "${'$'}1" "${'$'}TARGETS" \
            > "${'$'}STATE/last-result.tmp" 2>/dev/null &&
            mv -f "${'$'}STATE/last-result.tmp" "${'$'}STATE/last-result" 2>/dev/null
          return 0
        }
        finish() {
          _finish_rc="${'$'}?"
          if [ "${'$'}LOCK_HELD" -eq 1 ]; then rm -rf "${'$'}LOCK"; fi
          record_result "${'$'}_finish_rc"
          return "${'$'}_finish_rc"
        }
        trap finish EXIT

        require_backend() {
          [ -x "${'$'}PREFIX/bin/apt-get" ] || error "package manager is not present in this userland. Install a Phase 3 CodeC bootstrap; never add an official Termux repository."
          [ -x "${'$'}PREFIX/bin/dpkg" ] || error "dpkg is not present in this CodeC userland; refusing to use an external package manager."
          [ -x "${'$'}PREFIX/bin/gpgv" ] || error "gpgv is missing from this CodeC userland; signed repository verification is unavailable."
          [ -s "${'$'}KEYRING" ] || error "CodeC repository keyring is missing; update CodeC or reinstall the signed userland."
          # dpkg executes maintainer scripts (reviewed alternatives postinst/
          # prerm only); the kernel can only run shebang scripts under ${'$'}PREFIX
          # with the termux-exec LD_PRELOAD library. Export it defensively so
          # even a session started before the bootstrap update stays correct.
          for _codec_preload in "${'$'}PREFIX/lib/libtermux-exec-ld-preload.so" "${'$'}PREFIX/lib/libtermux-exec.so"; do
            if [ -f "${'$'}_codec_preload" ]; then export LD_PRELOAD="${'$'}_codec_preload"; break; fi
          done
          unset _codec_preload
          mkdir -p "${'$'}STATE" "${'$'}CACHE/partial" || error "cannot create package state under ${'$'}PREFIX"
          # The published userland-v2-dev bootstrap predates the dpkg-perl
          # recipe fix and seeds "Depends: perl, clang, make" into the dpkg
          # status DB. clang is a build tool, absent from the runtime repo, so
          # apt treats dpkg-perl as broken and refuses every install. Heal the
          # stale entry in place so a re-extracted stale bootstrap self-repairs
          # on first pkg use (idempotent: no-op once clang is already gone).
          status_db="${'$'}PREFIX/var/lib/dpkg/status"
          if [ -f "${'$'}status_db" ]; then
            sed -i '/^Package: dpkg-perl${'$'}/,/^${'$'}/ s/ clang,//' "${'$'}status_db"
          fi
          # dpkg runs every maintainer script through `sh`. Termux normally
          # gets bin/sh from termux-tools, which CodeC intentionally drops
          # (its termux-am Android wrapper chain is unwanted). Provide the
          # missing bin/sh here so dpkg can run the reviewed postinst/prerm.
          [ -e "${'$'}PREFIX/bin/sh" ] || ln -s bash "${'$'}PREFIX/bin/sh" 2>/dev/null || true
          # apt writes its EIPP plan/log under Dir::Log during the install
          # (non-download-only) phase; the dir must exist or apt aborts.
          mkdir -p "${'$'}PREFIX/var/log/apt" 2>/dev/null || true
          # The official apt recipe's RM_AFTER_INSTALL drops etc/apt/apt.conf.d
          # and etc/apt/preferences.d, and the Phase 3 bootstrap does not
          # recreate them. apt still tries to read both and warns
          # "DirectoryExists"; create them so apt stays quiet.
          mkdir -p "${'$'}PREFIX/etc/apt/apt.conf.d" "${'$'}PREFIX/etc/apt/preferences.d" 2>/dev/null || true
          write_sources
        }

        reclaim_stale_lock() {
          # mkdir is the per-lock-instance claim: only one waiter may inspect
          # and move this lock. The claim directory moves with a stale lock, so
          # another waiter cannot accidentally reclaim a newly-created lock.
          mkdir "${'$'}LOCK/reclaiming" 2>/dev/null || return 1
          owner_pid="${'$'}(cat "${'$'}LOCK/pid" 2>/dev/null || true)"
          case "${'$'}owner_pid" in
            ''|*[!0-9]*)
              rmdir "${'$'}LOCK/reclaiming" 2>/dev/null || true
              return 1
              ;;
          esac
          if kill -0 "${'$'}owner_pid" 2>/dev/null; then
            rmdir "${'$'}LOCK/reclaiming" 2>/dev/null || true
            return 1
          fi
          stale_lock="${'$'}LOCK.stale.${'$'}${'$'}"
          if mv "${'$'}LOCK" "${'$'}stale_lock" 2>/dev/null; then
            rm -rf "${'$'}stale_lock"
            echo "pkg: recovered stale package-operation lock (dead pid ${'$'}owner_pid)" >&2
            return 0
          fi
          rmdir "${'$'}LOCK/reclaiming" 2>/dev/null || true
          return 1
        }

        acquire_lock() {
          i=0
          while ! mkdir "${'$'}LOCK" 2>/dev/null; do
            if reclaim_stale_lock; then
              continue
            fi
            i=${'$'}((i + 1))
            [ "${'$'}i" -lt 60 ] || error "another package operation is still running (lock: ${'$'}LOCK)"
            sleep 1
          done
          printf '%s\n' "${'$'}${'$'}" > "${'$'}LOCK/pid"
          LOCK_HELD=1
          trap 'rm -rf "${'$'}LOCK"' HUP INT TERM
        }

        free_kb() {
          df -Pk "${'$'}PREFIX" 2>/dev/null | awk 'NR == 2 { print ${'$'}4 }'
        }

        format_kb() {
          _kb="${'$'}1"
          case "${'$'}_kb" in
            ''|*[!0-9]*) _kb=0 ;;
          esac
          if [ "${'$'}_kb" -ge 1024 ]; then
            _mb_int=${'$'}(( _kb / 1024 ))
            _mb_dec=${'$'}(( (_kb * 10 / 1024) % 10 ))
            printf '%d.%d MB' "${'$'}_mb_int" "${'$'}_mb_dec"
          else
            printf '%d KB' "${'$'}_kb"
          fi
        }

        confirm_transaction() {
          _action_desc="${'$'}1"
          if [ "${'$'}YES_FLAG" -eq 1 ]; then
            return 0
          fi
          printf 'Do you want to continue? [Y/n] '
          if [ -t 0 ]; then
            read -r _resp || _resp="n"
          else
            if ! read -r _resp; then
              echo "" >&2
              error "standard input is not a terminal and -y was not specified"
            fi
          fi
          case "${'$'}_resp" in
            ""|[yY]|[yY][eE][sS])
              return 0
              ;;
            *)
              echo "pkg: ${'$'}{_action_desc} aborted by user."
              return 1
              ;;
          esac
        }

        apt_get() {
          # Dir::Etc::sourceparts=- is intentional: only the CodeC source above
          # is permitted. APT still keeps its lists/cache under this prefix.
          "${'$'}PREFIX/bin/apt-get" \
            -o "Dir::Etc::sourcelist=${'$'}SOURCES" \
            -o "Dir::Etc::sourceparts=-" \
            -o "Dir::State=${'$'}PREFIX/var/lib/apt" \
            -o "Dir::State::status=${'$'}PREFIX/var/lib/dpkg/status" \
            -o "Dir::Cache=${'$'}PREFIX/var/cache/apt" \
            -o "Dir::Log=${'$'}PREFIX/var/log/apt" \
            -o "Acquire::Retries=3" \
            -o "Acquire::https::Verify-Peer=true" \
            "${'$'}@"
        }

        apt_cache() {
          "${'$'}PREFIX/bin/apt-cache" \
            -o "Dir::Etc::sourcelist=${'$'}SOURCES" \
            -o "Dir::Etc::sourceparts=-" \
            -o "Dir::State=${'$'}PREFIX/var/lib/apt" \
            -o "Dir::State::status=${'$'}PREFIX/var/lib/dpkg/status" \
            -o "Dir::Cache=${'$'}PREFIX/var/cache/apt" \
            "${'$'}@"
        }

        verify_release_signature() {
          # Fetch signed metadata independently and verify it before apt is
          # allowed to read any repository index. apt repeats the same check
          # through signed-by=; this preflight provides an early, clear failure
          # and prevents an unsigned downgrade from reaching package handling.
          #
          # Every enabled family is verified: a user who adds `net` trusts a
          # second signed tree, and "it worked for core" is not a check of it.
          # Which transport answers? Store first, then the release, then the old
          # single tree: that order is what moves a device to the object store by
          # itself the day one exists, with no app release and no user action.
          _chosen=""
          for _candidate in store releases legacy; do
            _probe="${'$'}(url_on "${'$'}_candidate" core)"
            if fetch_metadata /dev/null "${'$'}(index_url "${'$'}_candidate" "${'$'}_probe")" 20 2>/dev/null; then
              _chosen="${'$'}_candidate"
              break
            fi
          done
          if [ -n "${'$'}_chosen" ] && [ "${'$'}_chosen" != "${'$'}(layout)" ]; then
            echo "pkg: the channel answered on the ${'$'}_chosen transport"
            set_layout "${'$'}_chosen"
            write_sources
          fi
          _first=1
          for _url in ${'$'}(repository_urls); do
            _family="${'$'}{_url##*/}"
            inrelease="${'$'}STATE/InRelease.${'$'}_family.partial"
            release="${'$'}STATE/Release.${'$'}_family.partial"
            verify_log="${'$'}STATE/gpgv.log"
            rm -f "${'$'}inrelease" "${'$'}release" "${'$'}verify_log"
            fetch_metadata "${'$'}inrelease" "${'$'}_url/dists/${'$'}SUITE/InRelease" || error "offline or signed CodeC InRelease metadata is unavailable for ${'$'}_family (HTTPS required)"
            if ! "${'$'}PREFIX/bin/gpgv" --keyring "${'$'}KEYRING" --output "${'$'}release" "${'$'}inrelease" >"${'$'}verify_log" 2>&1; then
              cat "${'$'}verify_log" >&2 2>/dev/null || true
              rm -f "${'$'}inrelease" "${'$'}release"
              error "CodeC InRelease signature verification failed for ${'$'}_family; no package was installed"
            fi
            grep -qx 'Origin: CodeC' "${'$'}release" || error "signed repository Origin is not CodeC"
            grep -qx "Suite: ${'$'}SUITE" "${'$'}release" || error "signed repository suite is not ${'$'}SUITE"
            mv "${'$'}inrelease" "${'$'}STATE/InRelease.${'$'}_family"
            mv "${'$'}release" "${'$'}STATE/Release.${'$'}_family"
            if [ "${'$'}_first" -eq 1 ]; then
              # `pkg status` reads one cached index; the first family is the one
              # the app shows, and on a default device that is core.
              cp "${'$'}STATE/Release.${'$'}_family" "${'$'}STATE/Release" 2>/dev/null || true
              _first=0
            fi
          done
          [ -s "${'$'}STATE/Release" ] || error "no CodeC repository was verified; check the network and try again"
        }

        friendly_apt() {
          # Do not capture apt/dpkg output in command substitution. That made
          # a download look frozen and then dumped the transaction at the end.
          # A PTY is already a stream: let every progress line reach the
          # terminal immediately and preserve the command's exit code.
          "${'$'}@"
          status="${'$'}?"
          if [ "${'$'}status" -ne 0 ]; then
            echo "pkg: apt failed; check the streamed output above and retry." >&2
            # The channel is split: "Unable to locate package" usually means the
            # package lives in a family this device has not enabled, not that the
            # package is missing.
            case "${'$'}COMMAND" in
              install|i|upgrade)
                echo "pkg: a package apt cannot locate may be in a family you have not enabled (try: pkg family list)" >&2
                ;;
            esac
          fi
          return "${'$'}status"
        }

        spec_in_file() {
          # Exact byte substring check. The userland grep (BusyBox 1.38)
          # fails to match some -F patterns that are verifiably present in
          # the file (e.g. the alternatives spec strings), so the reviewed-
          # spec checks do not rely on grep at all. This must not depend on
          # python3 either: the fresh-device Phase 3 closure ships no
          # python3 (verified 2026-08-23), so a python-based check would
          # break `pkg install` preflight even with curl seeded. Command
          # substitution strips only trailing newlines, so an exact byte
          # substring mid-file still matches; the specs are single lines.
          codec_spec_body="${'$'}(cat "${'$'}1" 2>/dev/null)" || return 1
          case "${'$'}codec_spec_body" in
            *"${'$'}2"*) return 0 ;;
            *) return 1 ;;
          esac
        }

        validate_control_scripts() {
          package_name="${'$'}1"
          control_dir="${'$'}2"
          scripts=""
          for script in preinst postinst prerm postrm; do
            [ -e "${'$'}control_dir/${'$'}script" ] || continue
            scripts="${'$'}scripts ${'$'}script"
          done
          [ -z "${'$'}scripts" ] && return 0
          # The only reviewed maintainer-script policy in the first channel is
          # Termux's generated coreutils cat.alternatives postinst/prerm. It
          # only calls the CodeC update-alternatives binary.
          case "${'$'}package_name" in
            coreutils) alt_name=pager; alt_link=bin/pager; alt_target=libexec/coreutils/cat; priority=1; slave_link=share/man/man1/pager.1.gz; slave_name=pager.1.gz; slave_target=share/man/man1/cat.1.gz ;;
            less) alt_name=pager; alt_link=bin/pager; alt_target=bin/less; priority=50; slave_link=share/man/man1/pager.1.gz; slave_name=pager.1.gz; slave_target=share/man/man1/less.1.gz ;;
            nano) alt_name=editor; alt_link=bin/editor; alt_target=bin/nano; priority=50; slave_link=share/man/man1/editor.1.gz; slave_name=editor.1.gz; slave_target=share/man/man1/nano.1.gz ;;
            bat) alt_name=pager; alt_link=bin/pager; alt_target=bin/bat; priority=10; slave_link=share/man/man1/pager.1.gz; slave_name=pager.1.gz; slave_target=share/man/man1/bat.1.gz ;;
            util-linux) alt_name=pager; alt_link=bin/pager; alt_target=bin/more; priority=25; slave_link=share/man/man1/pager.1.gz; slave_name=pager.1.gz; slave_target=share/man/man1/more.1.gz ;;
            *) error "maintainer scripts are forbidden for ${'$'}package_name: ${'$'}scripts" ;;
          esac
          [ ! -e "${'$'}control_dir/preinst" ] && [ ! -e "${'$'}control_dir/postrm" ] || error "${'$'}package_name has an unapproved maintainer script"
          install_spec="--install \"${'$'}CANON_PREFIX/${'$'}alt_link\" \"${'$'}alt_name\" \"${'$'}CANON_PREFIX/${'$'}alt_target\" ${'$'}priority"
          slave_spec="--slave \"${'$'}CANON_PREFIX/${'$'}slave_link\" \"${'$'}slave_name\" \"${'$'}CANON_PREFIX/${'$'}slave_target\""
          remove_spec="--remove \"${'$'}alt_name\" \"${'$'}CANON_PREFIX/${'$'}alt_target\""
          for script in postinst prerm; do
            file="${'$'}control_dir/${'$'}script"
            [ -e "${'$'}file" ] || continue
            grep -q 'Automatically added by termux_step_create_alternatives' "${'$'}file" || error "${'$'}package_name ${'$'}script is not the reviewed alternatives script"
            if [ "${'$'}script" = postinst ]; then
              spec_in_file "${'$'}file" "${'$'}install_spec" || error "unexpected ${'$'}package_name install alternative"
              spec_in_file "${'$'}file" "${'$'}slave_spec" || error "unexpected ${'$'}package_name slave alternative"
            else
              spec_in_file "${'$'}file" "${'$'}remove_spec" || error "unexpected ${'$'}package_name removal alternative"
            fi
            grep -E -q '(\$\(|`|com\.termux|/system/)' "${'$'}file" 2>/dev/null && error "unsafe command in ${'$'}package_name ${'$'}script"
            grep -E -v '^[[:space:]]*(if \[|#|fi|then|${'$'})' "${'$'}file" 2>/dev/null | grep -E -q '(;|&&|\|\||(^|[^[:alnum:]_])(rm|curl|wget|chmod|chown|ln|cp|mv|dd|eval|exec|source)([^[:alnum:]_]|${'$'}))' && error "unsafe command in ${'$'}package_name ${'$'}script"
            while IFS= read -r line; do
              line="${'$'}{line#"${'$'}{line%%[![:space:]]*}"}"
              case "${'$'}line" in
                ""|\#*|fi|then) ;;
                "if [ \"\${'$'}1\" = 'configure' ]"*|"if [ \"\${'$'}1\" = 'remove' ]"*|"if [ -x \"/data/data/com.codeci.ide/files/usr/bin/update-alternatives\" ]"*) ;;
                update-alternatives*|--install*|--slave*|--remove*)
                  case "${'$'}line" in
                    *com.termux*|*"/system/"*|*".."*) error "unsafe path in coreutils ${'$'}script" ;;
                  esac
                  ;;
                *) error "unapproved line in coreutils ${'$'}script: ${'$'}line" ;;
              esac
            done < "${'$'}file"
          done
        }

        preflight_deb() {
          deb="${'$'}1"
          [ -f "${'$'}deb" ] || error "downloaded package is missing: ${'$'}deb"
          arch="${'$'}(${'$'}PREFIX/bin/dpkg-deb -f "${'$'}deb" Architecture 2>/dev/null)" || error "cannot read package metadata: ${'$'}deb"
          device_arch="${'$'}(${'$'}PREFIX/bin/dpkg --print-architecture 2>/dev/null)" || error "cannot determine CodeC architecture"
          case "${'$'}arch" in
            all|"${'$'}device_arch") ;;
            *) error "package ${'$'}deb is for architecture ${'$'}arch, device is ${'$'}device_arch" ;;
          esac
          if grep -a -q 'com.termux' "${'$'}deb" 2>/dev/null; then
            error "package ${'$'}deb contains the official com.termux identity"
          fi
          control="${'$'}STATE/control-${'$'}${'$'}"
          rm -rf "${'$'}control"
          mkdir -p "${'$'}control" || error "cannot create package preflight directory"
          "${'$'}PREFIX/bin/dpkg-deb" --control "${'$'}deb" "${'$'}control" >/dev/null 2>&1 || error "invalid .deb control archive: ${'$'}deb"
          package_name="${'$'}(${'$'}PREFIX/bin/dpkg-deb -f "${'$'}deb" Package 2>/dev/null)" || error "cannot read package name: ${'$'}deb"
          validate_control_scripts "${'$'}package_name" "${'$'}control"
          members="${'$'}STATE/members-${'$'}${'$'}"
          "${'$'}PREFIX/bin/dpkg-deb" --contents "${'$'}deb" > "${'$'}members" 2>/dev/null || error "invalid .deb data archive: ${'$'}deb"
          while IFS= read -r line; do
            member="${'$'}{line##* ./}"
            member="${'$'}{member%% -> *}"
            case "${'$'}member" in
              ""|data|data/|data/data|data/data/|data/data/com.codeci.ide|data/data/com.codeci.ide/|data/data/com.codeci.ide/files|data/data/com.codeci.ide/files/|data/data/com.codeci.ide/files/usr|data/data/com.codeci.ide/files/usr/*) ;;
              *) error "package ${'$'}deb contains a path outside the CodeC prefix: ${'$'}member" ;;
            esac
            case "${'$'}member" in
              /*|*"/../"*|../*|*"/..") error "unsafe package path: ${'$'}member" ;;
            esac
            if printf '%s\n' "${'$'}line" | grep -q ' -> '; then
              target="${'$'}{line#* -> }"
              case "${'$'}target" in
                /*) error "unsafe absolute symlink target in ${'$'}deb: ${'$'}target" ;;
              esac
              # Relative targets may climb with ../ as long as they stay
              # inside the CodeC prefix (Termux license symlinks, e.g.
              # share/licenses/nano -> ../../LICENSES/GPL-3.0.txt). Resolve
              # the climb against the link's directory and reject escapes.
              resolved_dir="${'$'}{member%/*}"
              remaining="${'$'}target"
              while :; do
                case "${'$'}remaining" in
                  ../*) remaining="${'$'}{remaining#../}"; resolved_dir="${'$'}{resolved_dir%/*}" ;;
                  ./*) remaining="${'$'}{remaining#./}" ;;
                  *) break ;;
                esac
              done
              case "${'$'}resolved_dir" in
                data/data/com.codeci.ide/files/usr|data/data/com.codeci.ide/files/usr/*) ;;
                *) error "unsafe symlink target in ${'$'}deb: ${'$'}target" ;;
              esac
            fi
          done < "${'$'}members"
        }

        preflight_cache() {
          found=0
          for deb in "${'$'}CACHE"/*.deb; do
            [ -f "${'$'}deb" ] || continue
            found=1
            preflight_deb "${'$'}deb"
          done
          [ "${'$'}found" -eq 1 ] || error "apt downloaded no packages; run pkg update and retry"
        }

        display_cache_summary() {
          _operation="${'$'}1"
          _pkg_count=0
          _total_dl_kb=0
          _total_inst_kb=0
          _pkg_list=""
          for _deb in "${'$'}CACHE"/*.deb; do
            [ -f "${'$'}_deb" ] || continue
            _p_name="${'$'}("${'$'}PREFIX/bin/dpkg-deb" -f "${'$'}_deb" Package 2>/dev/null || true)"
            [ -n "${'$'}_p_name" ] || continue
            _p_ver="${'$'}("${'$'}PREFIX/bin/dpkg-deb" -f "${'$'}_deb" Version 2>/dev/null || echo "unknown")"
            _p_inst="${'$'}("${'$'}PREFIX/bin/dpkg-deb" -f "${'$'}_deb" Installed-Size 2>/dev/null || echo 0)"
            case "${'$'}_p_inst" in
              ''|*[!0-9]*) _p_inst=0 ;;
            esac
            _deb_bytes="${'$'}(wc -c < "${'$'}_deb" 2>/dev/null || echo 0)"
            case "${'$'}_deb_bytes" in
              ''|*[!0-9]*) _deb_bytes=0 ;;
            esac
            _deb_kb=${'$'}(( (_deb_bytes + 1023) / 1024 ))
            _total_dl_kb=${'$'}(( _total_dl_kb + _deb_kb ))
            _total_inst_kb=${'$'}(( _total_inst_kb + _p_inst ))
            _pkg_count=${'$'}(( _pkg_count + 1 ))
            _fmt_dl="${'$'}(format_kb "${'$'}_deb_kb")"
            _fmt_inst="${'$'}(format_kb "${'$'}_p_inst")"
            _pkg_list="${'$'}{_pkg_list}    • ${'$'}{_p_name} ${'$'}{_p_ver} (download: ${'$'}{_fmt_dl}, installed: ~${'$'}{_fmt_inst})\n"
          done

          _fmt_total_dl="${'$'}(format_kb "${'$'}_total_dl_kb")"
          _fmt_total_inst="${'$'}(format_kb "${'$'}_total_inst_kb")"

          printf '\nCodeC Package Manager — Transaction Summary:\n'
          printf '  Operation:        %s\n' "${'$'}_operation"
          printf '  Packages (%d):\n' "${'$'}_pkg_count"
          printf '%b' "${'$'}_pkg_list"
          printf '  Preflight:        PASSED (signed repo, verified ABI, prefix-confined, script allowlist)\n'
          printf '  Total download:   %s\n' "${'$'}_fmt_total_dl"
          printf '  Space change:     ~%s\n\n' "${'$'}_fmt_total_inst"
        }

        # Phase 71.1 — the first `pkg install` after a userland install used to
        # fail with "Unable to locate package" until the user typed `pkg update`,
        # a step nobody had told them about. A fresh userland has no package
        # index at all, so the index is refreshed HERE, once, by the command
        # that needs it. `pkg update` stays as the explicit way to refresh later.
        index_cached() {
          for _idx in "${'$'}PREFIX"/var/lib/apt/lists/*Packages*; do
            [ -s "${'$'}_idx" ] && return 0
          done
          return 1
        }

        ensure_index() {
          index_cached && return 0
          echo "pkg: no package list yet (first use after setup) — refreshing it now, one time only."
          verify_release_signature
          friendly_apt apt_get update || return "${'$'}?"
          echo "pkg: package list ready."
        }

        install_specs() {
          [ "${'$'}#" -gt 0 ] || error "usage: pkg install [-y] <name> [name ...]"
          before="${'$'}(free_kb)"
          if [ -n "${'$'}before" ] && [ "${'$'}before" -lt "${'$'}MIN_FREE_KB" ]; then
            error "insufficient disk space under ${'$'}PREFIX (${'$'}before KB free; need at least ${'$'}MIN_FREE_KB KB)"
          fi
          ensure_index || return "${'$'}?"
          marker="${'$'}STATE/transaction.pending"
          printf '%s\n' "${'$'}*" > "${'$'}marker"
          verify_release_signature
          rm -f "${'$'}CACHE"/*.deb
          # Phase 106.2: --reinstall is how a damaged package is repaired. A
          # plain install answers "already the newest version" and leaves the
          # broken file where it is.
          _reinstall=""
          [ "${'$'}REINSTALL_FLAG" -eq 1 ] && _reinstall="--reinstall"
          friendly_apt apt_get --download-only --yes --no-install-recommends ${'$'}_reinstall install "${'$'}@" || { _err="${'$'}?"; rm -f "${'$'}marker" "${'$'}CACHE"/*.deb; return "${'$'}_err"; }
          # KI-1: when apt succeeds but downloads nothing, every requested
          # package is already at its newest installed version. That is a
          # success, not a fetch failure, so report it and exit 0 (hostile to
          # scripts and idempotent re-runs otherwise).
          found=0
          for _deb in "${'$'}CACHE"/*.deb; do
            [ -f "${'$'}_deb" ] && found=1
          done
          if [ "${'$'}found" -eq 0 ]; then
            rm -f "${'$'}marker"
            [ "${'$'}REINSTALL_FLAG" -eq 0 ] || error "could not download ${'$'}* again; nothing was changed"
            echo "pkg: ${'$'}* already installed (already the newest version)."
            return 0
          fi
          preflight_cache
          display_cache_summary "Install"
          if ! confirm_transaction "installation"; then
            rm -f "${'$'}marker" "${'$'}CACHE"/*.deb
            return 0
          fi
          # The package set was validated before dpkg is allowed to run. The
          # repository policy rejects maintainer scripts, so no untrusted code
          # is executed as part of this first milestone.
          heal_alternatives_db
          friendly_apt apt_get --yes --no-install-recommends ${'$'}_reinstall install "${'$'}@" || { _err="${'$'}?"; rm -f "${'$'}marker" "${'$'}CACHE"/*.deb; return "${'$'}_err"; }
          rm -f "${'$'}marker" "${'$'}CACHE"/*.deb
          echo "pkg: installed ${'$'}*"
        }

        upgrade_packages() {
          before="${'$'}(free_kb)"
          if [ -n "${'$'}before" ] && [ "${'$'}before" -lt "${'$'}MIN_FREE_KB" ]; then
            error "insufficient disk space under ${'$'}PREFIX (${'$'}before KB free; need at least ${'$'}MIN_FREE_KB KB)"
          fi
          ensure_index || return "${'$'}?"
          marker="${'$'}STATE/transaction.pending"
          printf '%s\n' upgrade > "${'$'}marker"
          verify_release_signature
          rm -f "${'$'}CACHE"/*.deb
          friendly_apt apt_get --download-only --yes --no-install-recommends upgrade || { _err="${'$'}?"; rm -f "${'$'}marker" "${'$'}CACHE"/*.deb; return "${'$'}_err"; }
          found=0
          for _deb in "${'$'}CACHE"/*.deb; do
            if [ -f "${'$'}_deb" ]; then found=1; break; fi
          done
          if [ "${'$'}found" -eq 0 ]; then
            rm -f "${'$'}marker"
            echo "pkg: all packages are up to date."
            return 0
          fi
          preflight_cache
          display_cache_summary "Upgrade"
          if ! confirm_transaction "upgrade"; then
            rm -f "${'$'}marker" "${'$'}CACHE"/*.deb
            return 0
          fi
          heal_alternatives_db
          friendly_apt apt_get --yes --no-install-recommends upgrade || { _err="${'$'}?"; rm -f "${'$'}marker" "${'$'}CACHE"/*.deb; return "${'$'}_err"; }
          rm -f "${'$'}marker" "${'$'}CACHE"/*.deb
          echo "pkg: upgraded CodeC packages"
        }

        heal_alternatives_db() {
          # update-alternatives admin files can be left truncated when a device
          # is interrupted in the middle of a transaction (observed on-device
          # 2026-08-25: the pager admin file ended mid-record and every later
          # postinst failed with "corrupt ... unexpected end of file"). dpkg
          # refuses to parse them, so quarantine any file that no longer
          # parses; the next postinst re-registers the group from scratch (the
          # exact recovery proven on-device for the pager group).
          _alt_bin="${'$'}PREFIX/bin/update-alternatives"
          _alt_dir="${'$'}PREFIX/var/lib/dpkg/alternatives"
          [ -x "${'$'}_alt_bin" ] || return 0
          [ -d "${'$'}_alt_dir" ] || return 0
          for _alt in "${'$'}_alt_dir"/*; do
            [ -f "${'$'}_alt" ] || continue
            case "${'$'}(basename "${'$'}_alt")" in
              *.corrupt-*) continue ;;
            esac
            if ! "${'$'}_alt_bin" --display "${'$'}(basename "${'$'}_alt")" >/dev/null 2>&1; then
              mv -f "${'$'}_alt" "${'$'}_alt.corrupt-${'$'}(date +%s)" || continue
              echo "pkg: quarantined unreadable alternatives admin file: ${'$'}(basename "${'$'}_alt")"
              echo "pkg: the alternatives group re-registers on the next install or reinstall of its packages"
            fi
          done
          return 0
        }

        repair() {
          [ -e "${'$'}STATE/transaction.pending" ] || { echo "pkg: no interrupted transaction"; return 0; }
          echo "pkg: repairing the recorded transaction: ${'$'}(cat "${'$'}STATE/transaction.pending")"
          heal_alternatives_db
          friendly_apt apt_get --yes --no-install-recommends -f install
          rm -f "${'$'}STATE/transaction.pending"
        }

        show_status() {
          printf 'CodeC Package Repository & Trust Status:\n'
          printf '  Channel:             %s/%s (Development)\n' "${'$'}SUITE" "${'$'}COMPONENT"
          printf '  Channel Layout:      %s\n' "${'$'}(layout)"
          printf '  Enabled Families:    %s\n' "${'$'}(enabled_families)"
          for _url in ${'$'}(repository_urls); do
            printf '  Repository URL:      %s\n' "${'$'}_url"
          done
          printf '  Keyring File:        %s\n' "${'$'}KEYRING"
          if [ -s "${'$'}KEYRING" ]; then
            _kbytes="${'$'}(wc -c < "${'$'}KEYRING" 2>/dev/null || echo 0)"
            printf '  Keyring Status:      Installed & Active (%d bytes)\n' "${'$'}_kbytes"
          else
            printf '  Keyring Status:      MISSING\n'
          fi
          printf '  Trust Model:         OpenPGP gpgv (Fail-Closed, signed-by=)\n'
          printf '  Signing Subkey:      %s\n' "${SIGNING_SUBKEY_FINGERPRINT}"
          printf '  Primary Fingerprint: %s\n' "${SIGNING_PRIMARY_FINGERPRINT}"
          _arch="${'$'}("${'$'}PREFIX/bin/dpkg" --print-architecture 2>/dev/null || echo "unknown")"
          printf '  Architecture:        %s\n' "${'$'}_arch"
          printf '  Prefix:              %s\n' "${'$'}PREFIX"
          if [ -f "${'$'}STATE/Release" ]; then
            _origin="${'$'}(grep '^Origin:' "${'$'}STATE/Release" 2>/dev/null || echo "Origin: CodeC")"
            _suite="${'$'}(grep '^Suite:' "${'$'}STATE/Release" 2>/dev/null || echo "Suite: ${'$'}SUITE")"
            printf '  Cached Index:        %s, %s\n' "${'$'}_origin" "${'$'}_suite"
          else
            printf '  Cached Index:        Not cached yet (run: pkg update)\n'
          fi
        }

        YES_FLAG=0
        VERBOSE_FLAG=0
        REINSTALL_FLAG=0

        while [ "${'$'}#" -gt 0 ]; do
          case "${'$'}1" in
            -y|--yes|--assume-yes)
              YES_FLAG=1
              shift
              ;;
            -v|--verbose)
              VERBOSE_FLAG=1
              shift
              ;;
            --reinstall)
              REINSTALL_FLAG=1
              shift
              ;;
            -h|--help)
              if [ -z "${'$'}COMMAND" ]; then
                COMMAND="help"
              fi
              shift
              ;;
            -*)
              error "unknown option '${'$'}1' (try: pkg help)"
              ;;
            *)
              if [ -z "${'$'}COMMAND" ]; then
                COMMAND="${'$'}1"
              else
                TARGETS="${'$'}{TARGETS}${'$'}{TARGETS:+ }${'$'}1"
              fi
              shift
              ;;
          esac
        done

        COMMAND="${'$'}{COMMAND:-help}"

        if [ "${'$'}COMMAND" = help ] || [ "${'$'}COMMAND" = -h ] || [ "${'$'}COMMAND" = --help ]; then
          cat <<'HELP'
CodeC packages (CodeC repository only)
  pkg update                 refresh CodeC package indexes
  pkg search <name>          search the cached CodeC catalog
  pkg install [-y] <name>... download, verify, and install packages
  pkg upgrade [-y]           upgrade installed CodeC packages
  pkg uninstall [-y] <name>  remove packages from this userland
  pkg status                 show repository channel and trust info
  pkg family [list]          list the channel's families and which are enabled
  pkg family add <name>...   install from another family (e.g. net, tools)
  pkg family remove <name>   stop installing from a family
  pkg repair                 recover an interrupted transaction
  pkg heal                   quarantine corrupted alternatives admin files

Flags:
  -y, --yes                  automatic yes to confirmation prompts
  --reinstall                with install: download and install again, to repair
  -h, --help                 show this help message

The Phase 3 development channel requires a CodeC apt/dpkg bootstrap. It never
uses official com.termux packages or repositories.

The channel is split into families. `core` carries every dependency and is always
enabled; `tools`, `net`, `langs`, `text`, `gui`, `media` and `docs` carry roots
and are added with `pkg family add <name>` (then run: pkg update).
HELP
          exit 0
        fi
        require_backend
        set -- ${'$'}TARGETS
        case "${'$'}COMMAND" in
          update)
            acquire_lock
            verify_release_signature
            friendly_apt apt_get update
            ;;
          search)
            [ "${'$'}#" -gt 0 ] || error "usage: pkg search <name>"
            acquire_lock
            ensure_index || exit "${'$'}?"
            apt_cache search "${'$'}@"
            ;;
          install|i)
            acquire_lock
            install_specs "${'$'}@"
            ;;
          upgrade)
            acquire_lock
            upgrade_packages
            ;;
          status|trust|channel)
            show_status
            ;;
          family|families)
            _sub="${'$'}{1:-list}"
            case "${'$'}_sub" in
              list|'')
                printf 'Channel families (%s):\n' "${'$'}(layout)"
                for _known in ${'$'}ALL_FAMILIES; do
                  case " ${'$'}(enabled_families) " in
                    *" ${'$'}_known "*) printf '  [x] %s\n' "${'$'}_known" ;;
                    *) printf '  [ ] %s\n' "${'$'}_known" ;;
                  esac
                done
                printf 'Add one with: pkg family add <name>   (then: pkg update)\n'
                ;;
              add|enable)
                shift
                [ "${'$'}#" -gt 0 ] || error "usage: pkg family add <name> [name ...]"
                acquire_lock
                _current="${'$'}(enabled_families)"
                for _name in "${'$'}@"; do
                  _known_name=0
                  for _known in ${'$'}ALL_FAMILIES; do
                    [ "${'$'}_name" = "${'$'}_known" ] && _known_name=1
                  done
                  [ "${'$'}_known_name" -eq 1 ] || error "unknown family '${'$'}_name' (known: ${'$'}ALL_FAMILIES)"
                  case " ${'$'}_current " in
                    *" ${'$'}_name "*) ;;
                    *) _current="${'$'}{_current}${'$'}{_current:+ }${'$'}_name" ;;
                  esac
                done
                printf '%s\n' "${'$'}_current" > "${'$'}FAMILIES_FILE" || error "cannot write ${'$'}FAMILIES_FILE"
                # Switching a family on is a deliberate move to the family layout:
                # the old single tree has all of them already.
                set_layout store
                write_sources
                printf 'pkg: enabled families:%s\n' "${'$'}_current"
                # Fetch the new family's index now: otherwise apt answers the very
                # next install with "Unable to locate package" although the family
                # is enabled, which looks like a broken channel.
                # A subshell, because the signature preflight fails with exit 1: without it
                # an offline device would "fail" a command that has already enabled the
                # family it asked for.
                if ( verify_release_signature && friendly_apt apt_get update ); then
                  printf 'pkg: index refreshed\n'
                else
                  printf 'pkg: index not refreshed (offline?); run: pkg update\n' >&2
                fi
                ;;
              remove|disable)
                shift
                [ "${'$'}#" -gt 0 ] || error "usage: pkg family remove <name> [name ...]"
                acquire_lock
                _current="${'$'}(enabled_families)"
                for _name in "${'$'}@"; do
                  if [ "${'$'}_name" = core ]; then
                    error "core carries every dependency and cannot be disabled"
                  fi
                  _next=""
                  for _have in ${'$'}_current; do
                    [ "${'$'}_have" = "${'$'}_name" ] || _next="${'$'}{_next}${'$'}{_next:+ }${'$'}_have"
                  done
                  _current="${'$'}{_next:-core}"
                done
                printf '%s\n' "${'$'}_current" > "${'$'}FAMILIES_FILE" || error "cannot write ${'$'}FAMILIES_FILE"
                write_sources
                printf 'pkg: enabled families:%s\n' "${'$'}_current"
                ;;
              *)
                error "unknown family command '${'$'}_sub' (try: pkg family list)"
                ;;
            esac
            ;;
          heal)
            acquire_lock
            heal_alternatives_db
            ;;
          uninstall|remove|rm)
            [ "${'$'}#" -gt 0 ] || error "usage: pkg uninstall [-y] <name> [name ...]"
            for name in "${'$'}@"; do
              case "${'$'}name" in
                bash|busybox|apt|dpkg|codec-pkg) error "refusing to remove CodeC base package ${'$'}name" ;;
              esac
            done
            acquire_lock
            printf '\nCodeC Package Manager — Transaction Summary:\n'
            printf '  Operation:        Uninstall\n'
            printf '  Packages to remove: %s\n\n' "${'$'}*"
            if ! confirm_transaction "uninstallation"; then
              return 0
            fi
            friendly_apt apt_get --yes remove "${'$'}@"
            echo "pkg: uninstalled ${'$'}*"
            ;;
          repair)
            acquire_lock
            repair
            ;;
          *) error "unknown command '${'$'}COMMAND' (try: pkg help)" ;;
        esac
    """.trimIndent() + "\n"

    fun bashShim(): String = """
        #!/system/bin/sh
        # Phase 1 stand-in: Android's /system/bin/sh until the bootstrap
        # ships a real bash (Phase 2). Keeps "exec bash" working today.
        exec /system/bin/sh "${'$'}@"
    """.trimIndent() + "\n"

    fun setupStorageScript(): String = """
        #!/system/bin/sh
        # CodeC codec-setup-storage — set up symlinks to Android shared storage in ~/storage.
        # Analogous to termux-setup-storage (Phase 4.1).
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        HOME="${'$'}{HOME:-$(cd "${'$'}PREFIX/../home" 2>/dev/null && pwd)}"
        STORAGE_DIR="${'$'}HOME/storage"

        echo "Setting up shared storage symlinks in ${'$'}STORAGE_DIR..."

        mkdir -p "${'$'}STORAGE_DIR" || {
          echo "codec-setup-storage: cannot create ${'$'}STORAGE_DIR" >&2
          exit 1
        }

        # Standard Android external storage root
        SHARED_ROOT="/storage/emulated/0"
        [ -d "${'$'}SHARED_ROOT" ] || SHARED_ROOT="${'$'}{EXTERNAL_STORAGE:-/sdcard}"

        setup_link() {
          target="${'$'}1"
          link_name="${'$'}2"
          link_path="${'$'}STORAGE_DIR/${'$'}link_name"
          rm -f "${'$'}link_path" 2>/dev/null
          ln -s "${'$'}target" "${'$'}link_path" 2>/dev/null || true
          if [ -L "${'$'}link_path" ] || [ -e "${'$'}link_path" ]; then
            echo "  ~/storage/${'$'}link_name -> ${'$'}target"
          fi
        }

        setup_link "${'$'}SHARED_ROOT" "shared"
        setup_link "${'$'}SHARED_ROOT/Download" "downloads"
        setup_link "${'$'}SHARED_ROOT/Documents" "documents"
        setup_link "${'$'}SHARED_ROOT/DCIM" "dcim"
        setup_link "${'$'}SHARED_ROOT/Pictures" "pictures"
        setup_link "${'$'}SHARED_ROOT/Music" "music"
        setup_link "${'$'}SHARED_ROOT/Movies" "movies"

        # Look for secondary external storage mounts (e.g. /storage/XXXX-XXXX)
        ext_idx=1
        for dev in /storage/*; do
          [ -d "${'$'}dev" ] || continue
          case "${'$'}{dev##*/}" in
            emulated|self|knox-emulated) continue ;;
            *)
              setup_link "${'$'}dev" "external-${'$'}ext_idx"
              ext_idx=${'$'}((ext_idx + 1))
              ;;
          esac
        done

        # Check read/write access to shared root
        probe_file="${'$'}SHARED_ROOT/Download/.codec_storage_probe_${'$'}${'$'}"
        if touch "${'$'}probe_file" 2>/dev/null; then
          rm -f "${'$'}probe_file" 2>/dev/null || true
          echo "Storage setup complete — write access OK."
        else
          # Signal terminal emulator via OSC 1337 in-band escape sequence to pop up permission screen
          printf '\033]1337;CodeCRequestStorage\007'
          echo "Storage setup complete."
          echo "Requesting All Files Access permission from CodeC..."
          echo "Please grant 'Allow access to manage all files' in the Android prompt."
        fi
    """.trimIndent() + "\n"

    /**
     * Phase 4.7 foundation: `codec-clipboard` talks to the app through the
     * in-band [CodecApiProtocol] bridge. The script never carries the
     * clipboard content inside the escape sequence — the payload only names
     * app-private files under `$PREFIX/tmp/codec-api`.
     */
    fun clipboardScript(): String = """
        #!/system/bin/sh
        # CodeC codec-clipboard — Android clipboard access via the CodeC terminal bridge.
        # Usage:
        #   codec-clipboard get            print the clipboard text (empty prints nothing, exit 0)
        #   codec-clipboard set [TEXT]     set the clipboard to TEXT (argv joined by spaces)
        #   codec-clipboard clear          empty the clipboard
        #   codec-clipboard status         describe the clipboard (text/empty/non-text + length)
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-clipboard get|set [TEXT]|clear|status" >&2
          exit 2
        }

        op="${'$'}{1:-}"
        case "${'$'}op" in
          get|clear|status) ;;
          set) [ "${'$'}#" -ge 2 ] || usage ;;
          *) usage ;;
        esac
        shift

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-clipboard: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req=""
        res=""
        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-clipboard: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        # The response name is derived from the request temp file: unique,
        # a direct child of the API dir, and NOT pre-created. The CLI polls
        # for the app's atomic rename, so an empty clipboard is a valid
        # empty response (mktemp would otherwise create an empty file).
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        if [ "${'$'}op" = "set" ]; then
          printf '%s' "${'$'}*" > "${'$'}req"
        fi

        # CLI subcommand names map to wire protocol names (CodeCApi:<domain>.<op>).
        wire_op="clipboard.${'$'}op"

        # Emit the request on the controlling terminal (/dev/tty) so the
        # channel still reaches the emulator when stdout is piped or
        # redirected (e.g. `codec-clipboard get | head`). Must attempt the
        # actual write: `[ -w /dev/tty ]` uses access(2), which reports
        # success even when no controlling terminal exists (open() then
        # fails with ENXIO). If the write cannot be delivered, fall back to
        # stdout so the current (unpiped) behaviour is preserved.
        if { printf '\033]1337;CodeCApi:%s:%s:%s\007' "${'$'}wire_op" "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          # Single backslashes on purpose: \033 is ESC and \007 is BEL.
          printf '\033]1337;CodeCApi:%s:%s:%s\007' "${'$'}wire_op" "${'$'}req" "${'$'}res"
        fi

        # Wait for the app to deliver <res> (created by an atomic rename).
        # ~2.5s in 50ms steps.
        i=0
        while [ ! -e "${'$'}res" ]; do
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 50 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-clipboard: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 4.8: `codec-notify` — Android notifications via the same
     * [CodecApiProtocol] in-band bridge as `codec-clipboard`.
     * `notify.send` is a runtime-permission operation (POST_NOTIFICATIONS on
     * Android 13+): the app writes `NEED_PERMISSION:...` while the system
     * dialog is up, so this script prints a hint and keeps polling; after
     * the user answers, the app replaces the response with `OK` or `ERR:`.
     */
    fun notifyScript(): String = """
        #!/system/bin/sh
        # CodeC codec-notify — Android notifications via the CodeC terminal bridge.
        # Usage:
        #   codec-notify send TITLE [BODY]   post a notification (TITLE = argv joined)
        #   codec-notify clear               dismiss the CodeC notification
        #   codec-notify status              describe permission + channel state
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-notify send TITLE [BODY]|clear|status" >&2
          exit 2
        }

        op="${'$'}{1:-}"
        case "${'$'}op" in
          clear|status) ;;
          send) [ "${'$'}#" -ge 2 ] || usage ;;
          *) usage ;;
        esac
        shift

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-notify: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req=""
        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-notify: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        # Same derived-response discipline as codec-clipboard: unique direct
        # child of the API dir, not pre-created, polled until atomic rename.
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        case "${'$'}op" in
          send)
            # All remaining argv is payload; the first line is the title
            # (argv is joined with spaces, so pass the title as ONE arg).
            printf '%s' "${'$'}*" > "${'$'}req"
            ;;
        esac

        wire_op="notify.${'$'}op"

        if { printf '\033]1337;CodeCApi:%s:%s:%s\007' "${'$'}wire_op" "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:%s:%s:%s\007' "${'$'}wire_op" "${'$'}req" "${'$'}res"
        fi

        # Wait for the app to deliver <res>. While the Android 13+
        # permission dialog is pending the app first writes
        # NEED_PERMISSION:<permission>; atomic rewrite with the real outcome
        # (OK or ERR) happens when the user answers. Print the hint ONCE and
        # be patient (30s in 50ms steps): answering the dialog can take a
        # while, and past feedback showed per-poll spam + a too-early timeout.
        i=0
        hint_shown=0
        while :; do
          if [ -e "${'$'}res" ]; then
            preview="$(cat "${'$'}res" 2>/dev/null || true)"
            case "${'$'}preview" in
              NEED_PERMISSION:*)
                if [ "${'$'}hint_shown" -eq 0 ]; then
                  echo "Android notification permission: allow it in the dialog (CodeC > Notifications)" >&2
                  hint_shown=1
                fi
                ;;
              *)
                break
                ;;
            esac
          fi
          i=${'$'}((i + 1))
          if [ "${'$'}hint_shown" -eq 0 ]; then
            [ "${'$'}i" -ge 50 ] && break
          else
            [ "${'$'}i" -ge 600 ] && break
          fi
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-notify: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          NEED_PERMISSION:*)
            echo "codec-notify: notification permission was not answered (open the app and retry)" >&2
            exit 3
            ;;
        esac
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 5.3: `codec-toast` — show an Android toast via the CodeCApi bridge.
     * No permission; the message is the joined argv.
     */
    fun toastScript(): String = """
        #!/system/bin/sh
        # CodeC codec-toast — Android toast via the CodeC terminal bridge.
        # Usage: codec-toast MESSAGE
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-toast MESSAGE" >&2
          exit 2
        }

        [ "${'$'}#" -ge 1 ] || usage

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-toast: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-toast: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        printf '%s' "${'$'}*" > "${'$'}req"

        if { printf '\033]1337;CodeCApi:toast.show:%s:%s\007' "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:toast.show:%s:%s\007' "${'$'}req" "${'$'}res"
        fi

        i=0
        while [ ! -e "${'$'}res" ]; do
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 50 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-toast: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 5.3: `codec-share` — launch the Android share sheet for text.
     */
    fun shareScript(): String = """
        #!/system/bin/sh
        # CodeC codec-share — Android share sheet via the CodeC terminal bridge.
        # Usage: codec-share TEXT
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-share TEXT" >&2
          exit 2
        }

        [ "${'$'}#" -ge 1 ] || usage

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-share: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-share: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        printf '%s' "${'$'}*" > "${'$'}req"

        if { printf '\033]1337;CodeCApi:share.text:%s:%s\007' "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:share.text:%s:%s\007' "${'$'}req" "${'$'}res"
        fi

        i=0
        while [ ! -e "${'$'}res" ]; do
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 50 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-share: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 5.3: `codec-open-url` — open a URL in the browser via the bridge.
     * Only http(s) URLs are accepted (enforced in the bridge core).
     */
    fun openUrlScript(): String = """
        #!/system/bin/sh
        # CodeC codec-open-url — open a URL in the browser via the CodeC bridge.
        # Usage: codec-open-url URL
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-open-url URL" >&2
          exit 2
        }

        [ "${'$'}#" -ge 1 ] || usage

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-open-url: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-open-url: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        printf '%s' "${'$'}1" > "${'$'}req"

        if { printf '\033]1337;CodeCApi:url.open:%s:%s\007' "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:url.open:%s:%s\007' "${'$'}req" "${'$'}res"
        fi

        i=0
        while [ ! -e "${'$'}res" ]; do
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 50 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-open-url: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 5.3: `codec-vibrate` — vibrate the device via the bridge.
     * `VIBRATE` is a normal (install-time) permission, so no runtime dialog.
     */
    fun vibrateScript(): String = """
        #!/system/bin/sh
        # CodeC codec-vibrate — vibrate the device via the CodeC terminal bridge.
        # Usage: codec-vibrate [MILLISECONDS]   (default 500)
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-vibrate [MILLISECONDS]" >&2
          exit 2
        }

        ms="${'$'}{1:-500}"
        case "${'$'}ms" in
          ''|*[!0-9]*) usage ;;
        esac

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-vibrate: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-vibrate: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        printf '%s' "${'$'}ms" > "${'$'}req"

        if { printf '\033]1337;CodeCApi:vibrate:%s:%s\007' "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:vibrate:%s:%s\007' "${'$'}req" "${'$'}res"
        fi

        i=0
        while [ ! -e "${'$'}res" ]; do
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 50 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-vibrate: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 18: `codec-battery` — battery status JSON via the same
     * [CodecApiProtocol] in-band bridge. No payload; no permission.
     */
    fun batteryScript(): String = """
        #!/system/bin/sh
        # CodeC codec-battery — battery status via the CodeC terminal bridge.
        # Usage: codec-battery
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-battery" >&2
          exit 2
        }

        [ "${'$'}#" -eq 0 ] || usage

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-battery: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-battery: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        if { printf '\033]1337;CodeCApi:battery.status:%s:%s\007' "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:battery.status:%s:%s\007' "${'$'}req" "${'$'}res"
        fi

        i=0
        while [ ! -e "${'$'}res" ]; do
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 50 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-battery: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 18: `codec-sensor` — one sample of a device sensor via the
     * bridge. The requested sensor type rides in the request file (the only
     * payload): `accelerometer` | `gyroscope` | `light`.
     */
    fun sensorScript(): String = """
        #!/system/bin/sh
        # CodeC codec-sensor — sensor sample via the CodeC terminal bridge.
        # Usage: codec-sensor [accelerometer|gyroscope|light]   (default accelerometer)
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-sensor [accelerometer|gyroscope|light]" >&2
          exit 2
        }

        type="${'$'}{1:-accelerometer}"
        case "${'$'}type" in
          accelerometer|gyroscope|light) ;;
          *) usage ;;
        esac
        [ "${'$'}#" -le 2 ] || usage

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-sensor: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-sensor: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        printf '%s' "${'$'}type" > "${'$'}req"

        if { printf '\033]1337;CodeCApi:sensor.read:%s:%s\007' "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:sensor.read:%s:%s\007' "${'$'}req" "${'$'}res"
        fi

        i=0
        while [ ! -e "${'$'}res" ]; do
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 50 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-sensor: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 18: `codec-tts` — speak text aloud through the Android
     * TextToSpeech engine via the bridge. The text is the joined argv.
     */
    fun ttsScript(): String = """
        #!/system/bin/sh
        # CodeC codec-tts — speak text via the CodeC terminal bridge.
        # Usage: codec-tts TEXT [TEXT ...]   (argv joined with spaces)
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-tts TEXT [TEXT ...]" >&2
          exit 2
        }

        [ "${'$'}#" -ge 1 ] || usage

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-tts: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-tts: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        printf '%s' "${'$'}*" > "${'$'}req"

        if { printf '\033]1337;CodeCApi:tts.speak:%s:%s\007' "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:tts.speak:%s:%s\007' "${'$'}req" "${'$'}res"
        fi

        i=0
        while [ ! -e "${'$'}res" ]; do
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 50 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-tts: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 18: `codec-camera` — capture a photo via the runtime CAMERA
     * permission flow. The output file name rides in the request file; the
     * app writes the photo under `$API_DIR/camera/` and answers
     * `OK:<path>` (the CLI prints it) or `ERR:`.
     */
    fun cameraScript(): String = """
        #!/system/bin/sh
        # CodeC codec-camera — photo capture via the CodeC terminal bridge.
        # Usage: codec-camera [OUTFILE]   (default photo-<epoch>.jpg; .jpg/.jpeg/.png)
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-camera [OUTFILE]   (.jpg/.jpeg/.png only)" >&2
          exit 2
        }

        name="${'$'}{1:-photo-$('date' +%s 2>/dev/null || echo 0).jpg}"
        case "${'$'}name" in
          *".."*|*/*|"") usage ;;
          *.jpg|*.jpeg|*.png) ;;
          *) usage ;;
        esac
        [ "${'$'}#" -le 2 ] || usage

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-camera: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-camera: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        printf '%s' "${'$'}name" > "${'$'}req"

        if { printf '\033]1337;CodeCApi:camera.capture:%s:%s\007' "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:camera.capture:%s:%s\007' "${'$'}req" "${'$'}res"
        fi

        # The CAMERA runtime dialog and the photo capture can take a while:
        # poll up to 60s, printing each hint once (permission first, then the
        # capture itself), and stop as soon as the app replaces the marker
        # with the real outcome.
        i=0
        perm_hint=0
        cap_hint=0
        while :; do
          if [ -e "${'$'}res" ]; then
            preview="$(cat "${'$'}res" 2>/dev/null || true)"
            case "${'$'}preview" in
              NEED_PERMISSION:*)
                if [ "${'$'}perm_hint" -eq 0 ]; then
                  echo "Android camera permission: allow it in the dialog (CodeC > Camera)" >&2
                  perm_hint=1
                fi
                ;;
              CAPTURING:*)
                if [ "${'$'}cap_hint" -eq 0 ]; then
                  echo "Taking photo... (open the camera app and confirm)" >&2
                  cap_hint=1
                fi
                ;;
              *)
                break
                ;;
            esac
          fi
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 1200 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-camera: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          NEED_PERMISSION:*)
            echo "codec-camera: camera permission was not answered (open the app and retry)" >&2
            exit 3
            ;;
          CAPTURING:*)
            echo "codec-camera: photo capture did not complete (open the app and retry)" >&2
            exit 3
            ;;
        esac
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    /**
     * Phase 18: `codec-intent` — dispatch a validated implicit Android
     * intent. Payload = first line action (view|dial|send), remainder data.
     */
    fun intentScript(): String = """
        #!/system/bin/sh
        # CodeC codec-intent — Android intent dispatch via the CodeC terminal bridge.
        # Usage:
        #   codec-intent view URI   open a URI (http/https/geo/mailto/tel/sms/market)
        #   codec-intent dial URI   open the dialer
        #   codec-intent send TEXT  share TEXT via the Android share sheet
        set -u

        PREFIX="${'$'}{PREFIX:-$(cd "${'$'}{0%/*}/.." 2>/dev/null && pwd)}"
        API_DIR="${'$'}PREFIX/tmp/codec-api"

        usage() {
          echo "usage: codec-intent view|dial|send DATA [DATA ...]" >&2
          exit 2
        }

        action="${'$'}{1:-}"
        case "${'$'}action" in
          view|dial|send) ;;
          *) usage ;;
        esac
        [ "${'$'}#" -ge 2 ] || usage
        shift
        data="${'$'}*"

        mkdir -p "${'$'}API_DIR" 2>/dev/null || {
          echo "codec-intent: cannot create ${'$'}API_DIR (is this a CodeC userland?)" >&2
          exit 1
        }
        chmod 700 "${'$'}API_DIR" 2>/dev/null || true

        req="$(mktemp "${'$'}API_DIR/req.XXXXXX" 2>/dev/null)" || {
          echo "codec-intent: mktemp failed (need mktemp in PATH)" >&2
          exit 1
        }
        res="${'$'}{req}.out"
        trap 'rm -f "${'$'}req" "${'$'}res" "${'$'}{res}.partial"' EXIT HUP INT TERM

        printf '%s\n%s' "${'$'}action" "${'$'}data" > "${'$'}req"

        if { printf '\033]1337;CodeCApi:intent.send:%s:%s\007' "${'$'}req" "${'$'}res" >/dev/tty; } 2>/dev/null; then
          :
        else
          printf '\033]1337;CodeCApi:intent.send:%s:%s\007' "${'$'}req" "${'$'}res"
        fi

        i=0
        while [ ! -e "${'$'}res" ]; do
          i=${'$'}((i + 1))
          [ "${'$'}i" -ge 50 ] && break
          sleep 0.05
        done

        if [ ! -e "${'$'}res" ]; then
          echo "codec-intent: no response from CodeC (is the terminal open and the app foreground?)" >&2
          exit 3
        fi

        out="$(cat "${'$'}res")"
        case "${'$'}out" in
          ERR:*)
            echo "${'$'}{out#ERR:}" >&2
            exit 1
            ;;
        esac
        printf '%s\n' "${'$'}out"
    """.trimIndent() + "\n"

    fun codecApiDir(prefix: File): File = File(prefix, "tmp/${CodecApiProtocol.API_DIR_NAME}")

    data class StorageLink(val name: String, val target: File)
    data class StorageSetupResult(
        val success: Boolean,
        val storageDir: File,
        val createdLinks: List<StorageLink>,
        val errorMessage: String? = null
    )

    /**
     * Phase 93 — delegates to [StorageAccessPolicy], the one place that answers
     * "does this phone hold the storage grant?". Two readers of the same question
     * used to disagree (this one and the AI self-check); now there is one rule.
     */
    fun hasStoragePermission(context: Context): Boolean =
        StorageAccessAndroid.granted(context)

    fun setupStorageDirectory(
        homeDir: File,
        externalStorageDir: File = Environment.getExternalStorageDirectory(),
        storageRoot: File = File("/storage")
    ): StorageSetupResult {
        val storageDir = File(homeDir, "storage")
        if (!storageDir.exists() && !storageDir.mkdirs()) {
            return StorageSetupResult(
                success = false,
                storageDir = storageDir,
                createdLinks = emptyList(),
                errorMessage = "Cannot create directory ${storageDir.absolutePath}"
            )
        }

        val targetPairs = mutableListOf(
            "shared" to externalStorageDir,
            "downloads" to File(externalStorageDir, "Download"),
            "documents" to File(externalStorageDir, "Documents"),
            "dcim" to File(externalStorageDir, "DCIM"),
            "pictures" to File(externalStorageDir, "Pictures"),
            "music" to File(externalStorageDir, "Music"),
            "movies" to File(externalStorageDir, "Movies")
        )

        if (storageRoot.isDirectory) {
            var extIndex = 1
            storageRoot.listFiles()?.filter { it.isDirectory }?.forEach { dev ->
                if (dev.name !in setOf("emulated", "self", "knox-emulated")) {
                    targetPairs.add("external-$extIndex" to dev)
                    extIndex++
                }
            }
        }

        val links = mutableListOf<StorageLink>()
        for ((name, target) in targetPairs) {
            val linkFile = File(storageDir, name)
            if (createOrUpdateSymlink(target, linkFile)) {
                links.add(StorageLink(name, target))
            }
        }

        return StorageSetupResult(
            success = true,
            storageDir = storageDir,
            createdLinks = links
        )
    }

    fun createOrUpdateSymlink(target: File, link: File): Boolean {
        try {
            link.delete()
        } catch (_: Exception) {
        }
        // Try android.system.Os.symlink on Android
        try {
            val osClass = Class.forName("android.system.Os")
            val symlinkMethod = osClass.getMethod("symlink", String::class.java, String::class.java)
            symlinkMethod.invoke(null, target.absolutePath, link.absolutePath)
            if (link.exists()) return true
        } catch (_: Throwable) {
        }
        // Try java.nio.file.Files via reflection (safe on host JVM and Android 26+)
        try {
            val filesClass = Class.forName("java.nio.file.Files")
            val pathsClass = Class.forName("java.nio.file.Paths")
            val getPathMethod = pathsClass.getMethod("get", String::class.java, Array<String>::class.java)
            val linkPath = getPathMethod.invoke(null, link.absolutePath, emptyArray<String>())
            val targetPath = getPathMethod.invoke(null, target.absolutePath, emptyArray<String>())
            val fileAttrArray = java.lang.reflect.Array.newInstance(Class.forName("java.nio.file.attribute.FileAttribute"), 0)
            val createSymlinkMethod = filesClass.getMethod(
                "createSymbolicLink",
                Class.forName("java.nio.file.Path"),
                Class.forName("java.nio.file.Path"),
                fileAttrArray.javaClass
            )
            createSymlinkMethod.invoke(null, linkPath, targetPath, fileAttrArray)
            if (link.exists()) return true
        } catch (_: Throwable) {
        }
        // Fallback: ln -s process
        return try {
            val process = ProcessBuilder("ln", "-s", target.absolutePath, link.absolutePath)
                .redirectErrorStream(true)
                .start()
            process.waitFor() == 0 && link.exists()
        } catch (_: Exception) {
            false
        }
    }

    fun profileScript(prefix: File, home: File, projects: File): String = """
        # CodeC login profile (Phase 1)
        # KI-2: export the dpkg-recorded /data/data/… spelling (same inode as
        # the /data/user/0/… alias) so manual update-alternatives and dpkg agree.
        export PREFIX='${canonicalPrefix(prefix.absolutePath)}'
        export HOME='${home.absolutePath}'
        # Prefer the path the app exported (current editor folder).
        if [ -z "${'$'}CODEC_PROJECTS" ]; then
          export CODEC_PROJECTS='${projects.absolutePath}'
        fi
        export TMPDIR="${'$'}PREFIX/tmp"
        export PATH="${'$'}PREFIX/bin:/system/bin:/system/xbin:${'$'}PATH"
        # termux-exec (Phase 3 bootstrap): lets the kernel execute shebang
        # scripts under the CodeC prefix. Only export when the library is
        # present; a dangling LD_PRELOAD would break every process.
        for _codec_preload in "${'$'}PREFIX/lib/libtermux-exec-ld-preload.so" "${'$'}PREFIX/lib/libtermux-exec.so"; do
          if [ -f "${'$'}_codec_preload" ]; then export LD_PRELOAD="${'$'}_codec_preload"; break; fi
        done
        unset _codec_preload
        export TERM="${'$'}{TERM:-xterm-256color}"
        export COLORTERM="${'$'}{COLORTERM:-truecolor}"
        export LANG="${'$'}{LANG:-C.UTF-8}"
        # Command substitution runs when the interactive shell paints each
        # prompt, so readiness means the actual child shell is usable (not
        # merely that the parent launcher sourced this file).
        #
        # The marker takes no columns, and each shell is told so in its own way:
        # bash with \[ \], Android's sh (mksh) with its \001 CR delimiter. A
        # shell that is not told wraps a long command at the wrong column and
        # overwrites its own row; a shell told in bash's way prints the brackets.
        if [ -n "${'$'}BASH_VERSION" ]; then
          export PS1='\[${'$'}(printf "\033]1337;CodeCShellReady\007")\]codec ${'$'} '
        elif [ -n "${'$'}KSH_VERSION" ]; then
          _codec_d=${'$'}(printf '\001')
          _codec_r=${'$'}(printf '\r')
          export PS1="${'$'}_codec_d${'$'}_codec_r${'$'}_codec_d"'${'$'}(printf "\033]1337;CodeCShellReady\007")'"${'$'}_codec_d"'codec ${'$'} '
          unset _codec_d _codec_r
        else
          export PS1='${'$'}(printf "\033]1337;CodeCShellReady\007")codec ${'$'} '
        fi
        mkdir -p "${'$'}HOME" "${'$'}TMPDIR" "${'$'}CODEC_PROJECTS" 2>/dev/null
        pj() { cd "${'$'}CODEC_PROJECTS" || return; }
        # The first shell of a tab picks its folder: the one the app asked for
        # (a new tab opens where the previous one was), else the projects folder.
        # Later shells in the same tab stay where they were started; Android's sh
        # reads this file twice for one tab, so the choice must not be repeated.
        if [ -z "${'$'}CODEC_CWD_SET" ]; then
          export CODEC_CWD_SET=1
          if [ -n "${'$'}CODEC_START_DIR" ] && cd "${'$'}CODEC_START_DIR" 2>/dev/null; then
            :
          else
            cd "${'$'}CODEC_PROJECTS" 2>/dev/null || cd "${'$'}HOME" 2>/dev/null || true
          fi
        fi
        if [ -z "${'$'}CODEC_MOTD_SHOWN" ]; then
          export CODEC_MOTD_SHOWN=1
          echo "CodeC terminal"
          /system/bin/ls
          echo
          if ! /system/bin/ls *.c >/dev/null 2>&1; then
            echo "(no .c files here — Editor: Save, then: ls)"
            echo
          fi
        fi
    """.trimIndent() + "\n"

    fun normalizeStandard(standard: String): String =
        "c" + standard.lowercase().removePrefix("c")

    fun warningFlags(warnings: Boolean): String =
        if (warnings) "-Wall -Wextra" else ""

    fun optimizationFlag(level: Int): String = "-O${level.coerceIn(0, 3)}"

    fun buildEnv(
        filesDir: File,
        nativeLibDir: File,
        tccBinary: File?,
        tccBundle: File,
        standard: String,
        warnings: Boolean,
        optimization: Int,
        extraPath: List<File> = emptyList(),
        projectsDir: File? = null
    ): Map<String, String> {
        // KI-2: export the dpkg-recorded /data/data/… spelling so the shell's
        // `$PREFIX`, PATH, TMPDIR, and ENV agree with the dpkg DB and the
        // alternatives admin files (Termux hardcodes /data/data the same way).
        val prefix = File(canonicalPrefix(prefixDir(filesDir).path))
        val home = homeDir(filesDir)
        val projects = projectsDir ?: File(filesDir, "CodeC/projects")
        val pathParts = buildList {
            add(binDir(prefix).absolutePath)
            add(nativeLibDir.absolutePath)
            extraPath.forEach { add(it.absolutePath) }
            add("/system/bin")
            add("/system/xbin")
            add("/vendor/bin")
        }
        return buildMap {
            put("PREFIX", prefix.absolutePath)
            put("HOME", home.absolutePath)
            put("TMPDIR", tmpDir(prefix).absolutePath)
            put("TERM", "xterm-256color")
            put("COLORTERM", "truecolor")
            put("LANG", "C.UTF-8")
            put("LC_ALL", "C.UTF-8")
            put("PATH", pathParts.joinToString(":"))
            // termux-exec (Phase 3 bootstrap): intercepts exec() so the kernel
            // can run shebang scripts under $PREFIX (dpkg maintainer scripts,
            // user scripts). Only set when the library exists — a dangling
            // LD_PRELOAD would break every process.
            termuxExecPreload(prefix)?.let { put("LD_PRELOAD", it.absolutePath) }
            put("CC_STD", normalizeStandard(standard))
            put("CC_WARN", warningFlags(warnings))
            put("CC_OPT", optimizationFlag(optimization))
            put("ENV", File(etcDir(prefix), "profile").absolutePath)
            put("PS1", "\\[\$(printf \"\\033]1337;CodeCShellReady\\007\")\\]codec \$ ")
            put("USER", "codec")
            put("CODEC_PROJECTS", projects.absolutePath)
            if (tccBinary != null) put("TCC_BIN", tccBinary.absolutePath)
            put("TCC_BUNDLE", tccBundle.absolutePath)
            // Phase 39.1 — park Python's __pycache__ under CodeC/temp when the
            // interpreter honours PYTHONPYCACHEPREFIX (CPython 3.8+). Older
            // interpreters ignore the var; 39.2's exclude table covers that
            // fallback. A fresh stamp dir per process keeps GC simple.
            val pycache = File(File(filesDir, "CodeC/temp/runs"), "pycache")
            runCatching { pycache.mkdirs() }
            put("PYTHONPYCACHEPREFIX", pycache.absolutePath)
            // python-pip refuses to replace itself, so pip must not advertise its own
            // upgrade. The recipe's postinst turns that notice off; CodeC packages
            // ship without maintainer scripts.
            put("PIP_DISABLE_PIP_VERSION_CHECK", "1")

            // Pandas approval (2026-12-23): `pip install pandas` must work. The
            // Android wheel is built by .github/workflows/pandas-android-wheel.yml
            // and hosted by website-pages.yml as a PEP 503 index on Pages — an
            // EXTRA index keeps PyPI primary for every other package.
            put("PIP_EXTRA_INDEX_URL", "https://pabi277.github.io/CodeC/pip/simple")
            // numpy has no final Android wheel yet (2.6.0rc1 is the only one), so
            // plain resolution picks 2.5.5 and dies compiling from source. The
            // pins mirror what the index actually carries; PIP_PRE makes the rc
            // eligible. Both are dropped once 2.6.0 final ships an Android wheel
            // (TROUBLESHOOTING section 72). A failed write (read-only filesDir)
            // omits the constraint rather than pointing pip at a missing file.
            val pipConstraints = File(filesDir, "CodeC/pip/constraints.txt")
            if (runCatching {
                pipConstraints.parentFile?.mkdirs()
                pipConstraints.writeText("pandas==3.1.2\nnumpy==2.6.0rc1\n")
            }.isSuccess) {
                put("PIP_CONSTRAINT", pipConstraints.absolutePath)
            }
            put("PIP_PRE", "1")
        }
    }

    fun isElf(file: File): Boolean {
        if (!file.isFile) return false
        return try {
            file.inputStream().use { input ->
                val mag = ByteArray(4)
                if (input.read(mag) != 4) return false
                mag[0] == 0x7f.toByte() && mag[1] == 'E'.code.toByte() &&
                    mag[2] == 'L'.code.toByte() && mag[3] == 'F'.code.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Result of a launch probe. [missingLibrary] is the shared library the
     * dynamic loader reported as absent (e.g. `libandroid-support.so`), when
     * the failure output contains one.
     */
    data class LaunchDiagnostic(val ok: Boolean, val missingLibrary: String? = null)

    private val MISSING_LIBRARY =
        Regex("""library\s*["']([^"']+)["']\s*not found""")

    /** Extract the missing shared-library name from loader diagnostics. */
    fun missingLibraryFromOutput(output: String): String? =
        MISSING_LIBRARY.find(output)?.groupValues?.get(1)

    /**
     * True only when a native shell can actually start. ELF magic alone is not
     * enough: a downloaded Bash may have an absent `libandroid-support.so` or
     * another missing shared library, in which case Android's PTY would die
     * immediately with "library ... not found".
     */
    fun hasRealUserland(prefix: File): Boolean {
        val bin = binDir(prefix)
        val bash = File(bin, "bash")
        val busybox = File(bin, "busybox")
        return canLaunch(bash, prefix, bash = true) || canLaunch(busybox, prefix, bash = false)
    }

    /** Try a minimal non-interactive command so the dynamic loader is tested. */
    fun canLaunch(file: File, prefix: File, bash: Boolean): Boolean =
        launchDiagnostic(file, prefix, bash).ok

    /**
     * Launch probe with diagnostics. Runs the shell with a minimal command so
     * the dynamic loader resolves every shared library; on failure the output
     * is scanned for the missing library name.
     */
    fun launchDiagnostic(file: File, prefix: File, bash: Boolean): LaunchDiagnostic {
        if (!isElf(file) || !file.canExecute()) return LaunchDiagnostic(false)
        return try {
            val command = if (bash) {
                arrayOf(file.absolutePath, "-c", "exit 0")
            } else {
                arrayOf(file.absolutePath, "sh", "-c", "exit 0")
            }
            val process = ProcessBuilder(*command)
                .directory(prefix)
                .apply {
                    environment()["PREFIX"] = prefix.absolutePath
                    environment()["LD_LIBRARY_PATH"] = File(prefix, "lib").absolutePath
                    environment()["PATH"] = File(prefix, "bin").absolutePath + ":/system/bin"
                }
                .redirectErrorStream(true)
                .start()
            val exitCode = process.waitFor()
            if (exitCode == 0) {
                LaunchDiagnostic(true)
            } else {
                // Output is bounded (linker diagnostics are a few lines);
                // reading after waitFor is safe.
                val output = process.inputStream.bufferedReader().readText()
                LaunchDiagnostic(false, missingLibraryFromOutput(output))
            }
        } catch (_: Exception) {
            LaunchDiagnostic(false)
        }
    }

    /**
     * The termux-exec LD_PRELOAD library that lets the kernel execute shebang
     * scripts under the CodeC prefix (dpkg maintainer scripts, user scripts).
     * `null` when the userland does not carry it (Phase 2 userland).
     */
    fun termuxExecPreload(prefix: File): File? {
        val lib = File(prefix, "lib")
        val primary = File(lib, "libtermux-exec-ld-preload.so")
        if (primary.isFile) return primary
        val compat = File(lib, "libtermux-exec.so")
        return if (compat.isFile) compat else null
    }

    /**
     * Preferred shell: runnable CodeC ELF Bash, then runnable BusyBox ash,
     * then the Phase-1 shim, then `/system/bin/sh`.
     */
    fun resolveShell(prefix: File): File {
        val bash = File(binDir(prefix), "bash")
        val busybox = File(binDir(prefix), "busybox")
        if (canLaunch(bash, prefix, bash = true)) return bash
        if (canLaunch(busybox, prefix, bash = false)) return busybox
        val candidates = listOf(
            bash,
            File("/system/bin/bash"),
            File("/system/bin/sh")
        )
        return candidates.firstOrNull { it.exists() && it.canExecute() }
            ?: File("/system/bin/sh")
    }

    fun envToArray(env: Map<String, String>): Array<String> =
        env.entries
            .sortedBy { it.key }
            .map { "${it.key}=${it.value}" }
            .toTypedArray()
}

data class PreparedShell(
    val prefix: File,
    val home: File,
    val shell: File,
    val cwd: File,
    val env: Map<String, String>
)

class ShellBootstrap(private val context: Context) {

    fun prefixDir(): File = ShellEnvironment.prefixDir(context.filesDir)
    fun homeDir(): File = ShellEnvironment.homeDir(context.filesDir)

    /**
     * Creates `$PREFIX/{bin,etc,tmp}` and `$HOME`, extracts TCC if needed,
     * and (re)writes the Phase-1 scripts when the bootstrap version changes.
     */
    fun prepare(settings: CompilerSettings = CompilerSettings("c11", warnings = true, optimization = 0)): PreparedShell {
        val prefix = prefixDir()
        val home = homeDir()
        val bin = ShellEnvironment.binDir(prefix)
        val etc = ShellEnvironment.etcDir(prefix)
        val tmp = ShellEnvironment.tmpDir(prefix)
        bin.mkdirs()
        etc.mkdirs()
        tmp.mkdirs()
        home.mkdirs()
        installRepositoryKey(prefix)

        val extracted = EmbeddedCompiler.ensureExtracted(context)
        if (!extracted) {
            AppLogger.w("ShellBootstrap", "TCC bundle not extracted; cc will report unavailable")
        }

        val projects = try {
            FileManager(context).getProjectDir()
        } catch (_: Exception) {
            File(context.filesDir, "CodeC/projects")
        }
        if (!projects.exists()) projects.mkdirs()

        val marker = File(prefix, ".bootstrap-v${ShellEnvironment.BOOTSTRAP_VERSION}")
        writeExecutable(File(bin, "cc"), ShellEnvironment.ccScript())
        writeExecutable(File(bin, "pkg"), ShellEnvironment.pkgScript())
        writeExecutable(File(bin, "codec-setup-storage"), ShellEnvironment.setupStorageScript())
        writeExecutable(File(bin, "termux-setup-storage"), ShellEnvironment.setupStorageScript())
        writeExecutable(File(bin, "codec-clipboard"), ShellEnvironment.clipboardScript())
        writeExecutable(File(bin, "codec-notify"), ShellEnvironment.notifyScript())
        writeExecutable(File(bin, "codec-toast"), ShellEnvironment.toastScript())
        writeExecutable(File(bin, "codec-share"), ShellEnvironment.shareScript())
        writeExecutable(File(bin, "codec-open-url"), ShellEnvironment.openUrlScript())
        writeExecutable(File(bin, "codec-vibrate"), ShellEnvironment.vibrateScript())
        writeExecutable(File(bin, "codec-battery"), ShellEnvironment.batteryScript())
        writeExecutable(File(bin, "codec-sensor"), ShellEnvironment.sensorScript())
        writeExecutable(File(bin, "codec-tts"), ShellEnvironment.ttsScript())
        writeExecutable(File(bin, "codec-camera"), ShellEnvironment.cameraScript())
        writeExecutable(File(bin, "codec-intent"), ShellEnvironment.intentScript())
        val bash = File(bin, "bash")
        if (!ShellEnvironment.isElf(bash)) {
            writeExecutable(bash, ShellEnvironment.bashShim())
        }
        File(etc, "profile").writeText(
            ShellEnvironment.profileScript(prefix, home, projects)
        )
        File(home, ".profile").writeText(ShellEnvironment.homeProfileScript(File(etc, "profile").absolutePath))
        marker.writeText(ShellEnvironment.BOOTSTRAP_VERSION)

        val tcc = EmbeddedCompiler.tccBinary(context)
        val bundle = EmbeddedCompiler.bundleDir(context)
        val nativeLib = File(context.applicationInfo.nativeLibraryDir)

        val env = ShellEnvironment.buildEnv(
            filesDir = context.filesDir,
            nativeLibDir = nativeLib,
            tccBinary = tcc,
            tccBundle = bundle,
            standard = settings.cStandard,
            warnings = settings.warnings,
            optimization = settings.optimization,
            projectsDir = projects
        )
        return PreparedShell(
            prefix = prefix,
            home = home,
            shell = ShellEnvironment.resolveShell(prefix),
            cwd = projects,
            env = env
        )
    }

    /**
     * Keep the compiler frontend write separate from the memoized shell
     * object. Terminal warm opens may reuse the prepared environment, but a
     * RUN must never inherit a stale or user-modified `cc` launcher.
     */
    fun rewriteCompilerFrontend() {
        writeExecutable(
            File(ShellEnvironment.binDir(prefixDir()), "cc"),
            ShellEnvironment.ccScript()
        )
    }

    private fun installRepositoryKey(prefix: File) {
        val keyDir = File(prefix, "etc/apt/keyrings")
        check(keyDir.mkdirs() || keyDir.isDirectory) { "cannot create CodeC apt keyring directory" }
        val target = File(keyDir, ShellEnvironment.PACKAGE_REPOSITORY_KEYRING)
        val publicKey = context.assets.open(ShellEnvironment.PACKAGE_REPOSITORY_KEYRING).use {
            it.readBytes()
        }
        check(publicKey.isNotEmpty()) { "CodeC repository public key asset is empty" }
        if (target.isFile && target.readBytes().contentEquals(publicKey)) return
        val partial = File(keyDir, ".${ShellEnvironment.PACKAGE_REPOSITORY_KEYRING}.partial")
        partial.writeBytes(publicKey)
        partial.setReadable(true, false)
        partial.setWritable(true, true)
        check(partial.renameTo(target)) { "cannot install CodeC repository public key" }
    }

    private fun writeExecutable(file: File, body: String) {
        file.parentFile?.mkdirs()
        // Phase 106.2: an identical script is left alone. `sh` reads a running
        // script from disk as it goes, so truncating bin/pkg in the middle of an
        // install set (a check or a RUN prepares the shell too) could cut it off.
        val unchanged = file.isFile && runCatching { file.readText() }.getOrNull() == body
        if (!unchanged) file.writeText(body)
        file.setExecutable(true, false)
    }
}
