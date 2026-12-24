package com.codeci.ide.ui.editor.lsp

import com.codeci.ide.ui.modules.InstallRoot
import com.codeci.ide.ui.modules.PackageCategory
import com.codeci.ide.ui.modules.PackageItem
import com.codeci.ide.ui.modules.RootSource

/**
 * Phase 31.2 / 31.3 — the "IntelliSense as Packages" cards.
 *
 * The orchestrator's [LspServerCatalog] owns the *server* half: the
 * argv list the manager runs, the LSP `languageId`, the probe binary.
 * This file owns the *install* half: the package card the user taps in
 * the Packages hub. The two stay in lock-step by `id` (a card and a
 * server config share the same `id`, so a fix to one is obvious in the
 * other).
 *
 * **Pure Kotlin, Android-free, host-testable.** The cards re-use the
 * existing Phase 10 [PackageItem] data class so the ModulesScreen
 * surfaces them with no UI change beyond a new category.
 *
 * **Phase 31.2 — clangd** is the C/C++ card. The probe binary is
 * `clangd`, which ships inside the `clang` package (Phase 20.1
 * `apply-recipe-overrides.sh` strips `bin/cc` from the libllvm deb to
 * keep the TCC invariant — the manager's probe is `clangd`, not `cc`,
 * so the 21.4 invariant stands).
 *
 * **Phase 31.3 — pylsp + tsserver** rides pip/npm inside PREFIX after
 * `python` / `nodejs` exist; the install command is the documented
 * `pip install` / `npm i -g`. If the user does not have python/node
 * yet, the install command still works (pip/npm will explain the
 * missing `python3` / `node`), and the LSP manager's probe will keep
 * returning false until the server is on disk.
 */
object IntelliSenseCatalog {

    // ---- Phase 106.2: what each card installs, and what proves that it runs. ----

    /**
     * [replaces] is a package that earlier versions of CodeC installed for the same
     * programs. It has to go **before** the new one comes: npm refuses to install over
     * another package's programs, and forced to, it deletes them when the old package is
     * removed afterwards. `npm cache add` comes first so that a phone without internet
     * stops there, with everything it had.
     */
    private fun npmServer(
        packages: String,
        binary: String,
        probe: String = InstallRoot.probeCommand(binary, "--version"),
        replaces: String? = null,
    ): List<InstallRoot> = listOf(
        InstallRoot("npm", "npm", prerequisite = true),
        InstallRoot(
            name = binary,
            binary = binary,
            probe = probe,
            source = RootSource.TOOL,
            installCommand = "npm install -g $packages",
            repairCommand = (if (replaces == null) "" else "npm cache add $packages && npm uninstall -g $replaces && ") +
                "npm install -g --force $packages",
            removeCommand = "npm uninstall -g " + listOfNotNull(packages, replaces).joinToString(" "),
        ),
    )

    private fun pipServer(packageName: String, binary: String): List<InstallRoot> = listOf(
        InstallRoot("python-pip", "pip", prerequisite = true),
        InstallRoot(
            name = packageName,
            binary = binary,
            source = RootSource.TOOL,
            installCommand = "pip install $packageName",
            repairCommand = "pip install --force-reinstall $packageName",
            removeCommand = "pip uninstall -y $packageName",
        ),
    )

    /**
     * The three vscode servers have no version flag: started without a transport, a
     * healthy one stops with "Use arguments of createConnection …". That sentence is
     * the proof that its code loaded. A server whose files are missing from the npm
     * package dies earlier, with "Cannot find module".
     */
    private fun vscodeServer(binary: String): List<InstallRoot> = npmServer(
        packages = "vscode-langservers-extracted",
        binary = binary,
        probe = InstallRoot.probeCommand(binary, "--version") + " 2>&1 | grep -q createConnection",
        replaces = "@zed-industries/vscode-langservers-extracted",
    )

    /**
     * The cards. A "language intelligence" card has the same shape as
     * a compiler / interpreter card so the existing ModulesScreen
     * surfaces it without a UI change: the user taps INSTALL, the
     * `installCommand` runs in the live terminal, and the orchestrator
     * picks the server up on the next request once the probe binary
     * lands in `$PREFIX/bin/`.
     *
     * **IDs are distinct from the `clang` / `python` / `nodejs`
     * package cards** because the ModulesScreen keys the LazyColumn
     * by `id` (a duplicate would crash). The `intellisense-` prefix
     * makes the lock-step with [LspServerCatalog] obvious; a future
     * "deduplicate" pass could merge the `clang` compiler card and
     * the `intellisense-c-cpp-clangd` card into one with a richer
     * description.
     */
    val cards: List<PackageItem> = listOf(
        // 31.2 — C / C++. clangd is the LSP server VS Code's C/C++
        // extension uses; it ships with the existing `clang` package.
        // The install command is `pkg install -y clang` (NOT
        // `pkg install -y clangd` — clangd is a sub-binary of the
        // clang deb at the pinned Phase 20.1 ref).
        PackageItem(
            id = "intellisense-c-cpp-clangd",
            name = "IntelliSense: C / C++ (clangd)",
            binary = "clangd",
            category = PackageCategory.LANGUAGES,
            description = "Adds clangd — VS Code's LSP server for C/C++. " +
                "Member access, struct fields, #include paths, jump to " +
                "definition, hover docs. Snippets stay the fallback. " +
                "RUN still uses CodeC's built-in `cc` (TCC); clangd is " +
                "analysis only.",
            installCommand = "pkg install -y clang",
            runCommand = "clangd --version",
            installSet = listOf(InstallRoot("clang", "clangd")),
        ),
        // 31.3 — Python via python-lsp-server (pylsp). `python` is
        // already in the CodeC repository (Phase 12); `python-pip` is
        // a SEPARATE Phase 12 package (the python pip-separation
        // postinst was neutralized in the CodeC repo so pip is its
        // own deb — see `docs/phases/03-editor/chat-phase12/PART_12_PYTHON.md`). The
        // card surfaces the chained install: `pkg install -y
        // python-pip` lands `pip` on PATH (idempotent if already
        // present), then `pip install python-lsp-server` (NO
        // `--user` — see below) installs the LSP server into
        // `$PREFIX/`. The orchestrator probes `$PREFIX/bin/pylsp`
        // after install. **Device round (2026-09-07, owner):** the
        // bare `pip install ...` command FAILED with `pip: command
        // not found` because the user had `python` (the interpreter)
        // but not `python-pip` (the wrapper). The chain makes the
        // card self-sufficient. **Device round 2 (2026-09-07):** the
        // `--user` form FAILED the orchestrator probe because
        // `pip install --user` writes scripts to `~/.local/bin/`,
        // NOT `$PREFIX/bin/`. The fix is to drop `--user` — a bare
        // `pip install <pkg>` uses the active python's `sys.prefix`
        // (the CodeC `python` is built with `--prefix=$PREFIX`, so
        // `sys.prefix` is `$PREFIX` and the script lands at
        // `$PREFIX/bin/pylsp`, exactly what the orchestrator probes).
        PackageItem(
            id = "intellisense-python-pylsp",
            name = "IntelliSense: Python (pylsp)",
            binary = "pylsp",
            category = PackageCategory.LANGUAGES,
            description = "Adds python-lsp-server — VS Code's Python LSP. " +
                "Jedi completions, import resolution, signature help, " +
                "hover docs, go-to-definition. Requires Python (pkg " +
                "install -y python) — install that first if not present. " +
                "This card also installs python-pip (the CodeC apt " +
                "package from Phase 12).",
            installCommand = "pkg install -y python-pip && pip install python-lsp-server",
            runCommand = "pylsp --version",
            installSet = pipServer("python-lsp-server", "pylsp"),
        ),
        // 31.3 — JavaScript / TypeScript via typescript-language-server.
        // nodejs is in the repo (Phase 20.1); `npm` is also a
        // separate Phase 20.1 package (it was split out of nodejs
        // upstream at 25.3.0-1). The install command is the chain
        // `pkg install -y npm && npm install -g typescript
        // typescript-language-server`. The `pkg install -y npm` is
        // idempotent: if `npm` is already on PATH, `pkg install` is
        // a no-op; the second half then runs `npm install -g` into
        // `$PREFIX/lib/node_modules/`. The orchestrator probes
        // `$PREFIX/bin/typescript-language-server` after install.
        // **Device round 2 (2026-09-07, owner):** the bare
        // `npm install -g ...` FAILED with `npm: command not found`
        // because the user had `node` (from `nodejs`) but not `npm`
        // (a separate deb). The chain makes the card self-sufficient
        // — same pattern as the Python `python-pip` chain above.
        PackageItem(
            id = "intellisense-js-tsserver",
            name = "IntelliSense: JavaScript / TypeScript (tsserver)",
            binary = "typescript-language-server",
            category = PackageCategory.LANGUAGES,
            description = "Adds typescript-language-server (tsserver). " +
                "Completion for document/console/Window, JSX/TSX types, " +
                "import resolution, signature help. Requires nodejs " +
                "(pkg install -y nodejs) — install that first if not " +
                "present. This card also installs `npm` (the CodeC " +
                "apt package from Phase 20.1).",
            installCommand = "pkg install -y npm && npm install -g typescript typescript-language-server",
            runCommand = "typescript-language-server --version",
            installSet = npmServer("typescript typescript-language-server", "typescript-language-server"),
        ),
        // 31.4 (device round 2026-09-07, owner request) — Shell via
        // bash-language-server. MIT, npm, 205k weekly downloads,
        // requires node 20+ (Phase 20.1 ships node 26.4). Adds
        // command-name completion, man-page hover, shellcheck, and
        // explainshell. Requires nodejs (pkg install -y nodejs) —
        // install that first if not present. Chain `pkg install -y
        // npm` so the user doesn't have to install `npm` separately
        // (same pattern as the Python card).
        PackageItem(
            id = "intellisense-shell-bash",
            name = "IntelliSense: Shell (bash)",
            binary = "bash-language-server",
            category = PackageCategory.LANGUAGES,
            description = "Adds bash-language-server — command-name " +
                "completion, man-page hover, shellcheck, explainshell. " +
                "Requires nodejs (pkg install -y nodejs) — install " +
                "that first if not present. This card also installs " +
                "`npm` (the CodeC apt package from Phase 20.1).",
            installCommand = "pkg install -y npm && npm install -g bash-language-server",
            runCommand = "bash-language-server --version",
            installSet = npmServer("bash-language-server", "bash-language-server"),
        ),
        // 31.4 — HTML via vscode-html-language-server. The npm
        // package is `vscode-langservers-extracted`, the original.
        // Until 2026-12-23 it was Zed's newer fork of it, which is
        // published without the files of its CSS and JSON servers:
        // they never started. The same npm install also lands
        // the CSS and JSON servers; the three cards document that
        // — installing any one of them flips the install command for
        // the other two to a no-op (npm -g is idempotent). Chain
        // `pkg install -y npm` so the user doesn't have to install
        // `npm` separately.
        PackageItem(
            id = "intellisense-html-vscode",
            name = "IntelliSense: HTML (vscode)",
            binary = "vscode-html-language-server",
            category = PackageCategory.LANGUAGES,
            description = "Adds vscode-html-language-server — HTML " +
                "element completion, attribute hints, HTML5 tag docs. " +
                "Also installs the CSS and JSON vscode servers " +
                "(vscode-langservers-extracted, one " +
                "npm package). Requires nodejs (pkg install -y nodejs). " +
                "This card also installs `npm` (the CodeC apt package " +
                "from Phase 20.1).",
            installCommand = "pkg install -y npm && npm install -g vscode-langservers-extracted",
            runCommand = "vscode-html-language-server --version",
            installSet = vscodeServer("vscode-html-language-server"),
        ),
        // 31.4 — CSS via vscode-css-language-server. Same npm
        // package as the HTML card; the install command is the
        // same. The card's `binary` (vscode-css-language-server) is
        // the per-language probe; the orchestrator's check is
        // per-language. The user only has to install ONE of the
        // three vscode cards to flip all three to INSTALLED (npm
        // -g is idempotent — running it again is a no-op).
        PackageItem(
            id = "intellisense-css-vscode",
            name = "IntelliSense: CSS (vscode)",
            binary = "vscode-css-language-server",
            category = PackageCategory.LANGUAGES,
            description = "Adds vscode-css-language-server — CSS " +
                "property completion, browser-specific properties, " +
                "@media / @keyframes awareness. Same npm install as " +
                "the HTML card " +
                "(vscode-langservers-extracted). " +
                "Requires nodejs (pkg install -y nodejs). This card " +
                "also installs `npm` (the CodeC apt package from " +
                "Phase 20.1).",
            installCommand = "pkg install -y npm && npm install -g vscode-langservers-extracted",
            runCommand = "vscode-css-language-server --version",
            installSet = vscodeServer("vscode-css-language-server"),
        ),
        // 31.4 — JSON via vscode-json-language-server. Same npm
        // package; same install command. It knows only the schema a
        // file names itself: nothing is configured for package.json.
        PackageItem(
            id = "intellisense-json-vscode",
            name = "IntelliSense: JSON (vscode)",
            binary = "vscode-json-language-server",
            category = PackageCategory.LANGUAGES,
            description = "Adds vscode-json-language-server — " +
                "completion from the ${'$'}schema a file names, and of " +
                "the names already used in that file. Same " +
                "npm install as the HTML card " +
                "(vscode-langservers-extracted). " +
                "Requires nodejs (pkg install -y nodejs). This card " +
                "also installs `npm` (the CodeC apt package from " +
                "Phase 20.1).",
            installCommand = "pkg install -y npm && npm install -g vscode-langservers-extracted",
            runCommand = "vscode-json-language-server --version",
            installSet = vscodeServer("vscode-json-language-server"),
        ),
        // 31.4 — YAML via redhat-developer/yaml-language-server.
        // MIT, npm, 2.4M weekly downloads, requires node 18+
        // (Phase 20.1 ships node 26). Schema-aware completion
        // for k8s manifests, GitHub Actions, docker-compose, etc.
        PackageItem(
            id = "intellisense-yaml-redhat",
            name = "IntelliSense: YAML (redhat)",
            binary = "yaml-language-server",
            category = PackageCategory.LANGUAGES,
            description = "Adds yaml-language-server — schema-aware " +
                "completion for Kubernetes manifests, GitHub Actions, " +
                "docker-compose, and any file with a ${'$'}schema. " +
                "Requires nodejs (pkg install -y nodejs). This card " +
                "also installs `npm` (the CodeC apt package from " +
                "Phase 20.1).",
            installCommand = "pkg install -y npm && npm install -g yaml-language-server",
            runCommand = "yaml-language-server --version",
            installSet = npmServer("yaml-language-server", "yaml-language-server"),
        ),
    )

    /**
     * Card ↔ server config lookup by `id`. The orchestrator and the
     * cards stay in lock-step; the comment on each entry above points
     * at the matching [LspServerCatalog.servers] row.
     */
    val cardById: Map<String, PackageItem> = cards.associateBy { it.id }
}
