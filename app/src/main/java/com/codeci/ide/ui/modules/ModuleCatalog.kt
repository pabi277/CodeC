package com.codeci.ide.ui.modules

import com.codeci.ide.ui.editor.lsp.IntelliSenseCatalog

enum class PackageCategory(val title: String) {
    ALL("All"),
    COMPILERS("Compilers & Build"),
    EDITORS("Editors & Shells"),
    LANGUAGES("Languages"),
    CLI_TOOLS("CLI & Search"),
    UTILS("Archives & Utils")
}

/**
 * Phase 33.2 — the human-first grouping the Packages hub renders in. The
 * "Languages & IntelliSense" section is what a new user needs to RUN code
 * (languages, compilers, and the Phase 31 IntelliSense cards), always open;
 * everything else (editors, shells, cli/search, archives) folds into a
 * "Unix tools" section that is collapsed by default.
 */
enum class PackageSection(val title: String) {
    LANGUAGES_INTELLISENSE("Languages & IntelliSense"),
    UNIX_TOOLS("Unix tools");

    companion object {
        /** Render order: the language section is the one the hub opens on. */
        val ordered: List<PackageSection> = listOf(LANGUAGES_INTELLISENSE, UNIX_TOOLS)
    }
}

data class PackageItem(
    val id: String,
    val name: String,
    val binary: String,
    val category: PackageCategory,
    val description: String,
    val version: String = "latest",
    val installCommand: String = "pkg install -y $id",
    val runCommand: String = binary,
    val isBuiltIn: Boolean = false,
    /** Phase 106.2: everything this card installs, in order. Read it through [roots]. */
    val installSet: List<InstallRoot> = emptyList(),
    /** Phase 106.1: the recipe a subpackage comes from (`curl` is part of `libcurl`). */
    val partOf: String? = null,
) {
    val roots: List<InstallRoot> get() = installSet.ifEmpty { listOf(InstallRoot(id, binary)) }
}

data class QuickAction(
    val title: String,
    val subtitle: String,
    val command: String
)

/**
 * Phase 106.1: a thin adapter. The cards are written in the repository manifest;
 * [ManifestCatalog] is the policy that turns it into cards.
 */
object PackageCatalog {
    private const val DISPLAY_RESOURCE = "/codec-package-display.json"
    private const val SNAPSHOT_RESOURCE = "/codec-package-snapshot.json"

    /** The card text of this APK (`codec-packages/catalog/`), for manifests that carry none. */
    val bundledDisplay: List<CardDisplay> by lazy {
        resource(DISPLAY_RESOURCE)?.let(RepositoryManifestParser::parseDisplay).orEmpty()
    }

    /**
     * The manifest as it stood when this APK was made: the last one known on a phone
     * that has never been online. The screen labels it as possibly out of date.
     */
    val bundledManifest: RepositoryManifest by lazy {
        resource(SNAPSHOT_RESOURCE)?.let(RepositoryManifestParser::parse) ?: RepositoryManifest(emptyList())
    }

    /** The cards of [bundledManifest]. The Packages screen itself shows the live list. */
    val ALL_PACKAGES: List<PackageItem> by lazy { cardsOf(bundledManifest, architecture = null) }

    /** Every card [manifest] supports on this device, IntelliSense included. */
    fun cardsOf(manifest: RepositoryManifest, architecture: String?): List<PackageItem> =
        ManifestCatalog.cards(manifest, bundledDisplay, architecture) +
            IntelliSenseCatalog.cards.filter { ManifestCatalog.installable(it, manifest, architecture) }

    private fun resource(path: String): String? =
        PackageCatalog::class.java.getResourceAsStream(path)?.bufferedReader()?.use { it.readText() }

    val QUICK_ACTIONS: List<QuickAction> = listOf(
        QuickAction("pkg update", "Refresh package indexes", "pkg update"),
        QuickAction("pkg upgrade", "Upgrade all packages", "pkg upgrade -y"),
        QuickAction("setup-storage", "Connect ~/storage links", "codec-setup-storage"),
        QuickAction("pkg status", "Check trust & keyring", "pkg status"),
        QuickAction("pkg heal", "Repair alternatives DB", "pkg heal"),
        QuickAction("pkg repair", "Fix interrupted state", "pkg repair")
    )

    /**
     * Phase 33.2 — which hub section a package belongs to. Languages and
     * compilers/build tools (including every `intellisense-*` card, which
     * already carries [PackageCategory.LANGUAGES]) sit in the always-open
     * "Languages & IntelliSense" section; the rest of the toolkit folds into
     * the collapsed "Unix tools" section.
     */
    fun sectionOf(item: PackageItem): PackageSection = when (item.category) {
        PackageCategory.LANGUAGES, PackageCategory.COMPILERS -> PackageSection.LANGUAGES_INTELLISENSE
        else -> PackageSection.UNIX_TOOLS
    }
}
