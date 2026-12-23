package com.codeci.ide.ui.modules

/**
 * Phase 106.1: manifest in, cards out.
 *
 * **A card exists if, and only if, every package it installs is published for this
 * device.** The display block decides what a card says, never whether it is there;
 * so taking a package out of the repository takes its card away with no app
 * update, and a chunk that publishes a package together with its display text
 * shows up on the next refresh.
 *
 * A published package without display text gets no card: the repository also holds
 * some two hundred libraries. `test_package_display.py` stops a root from being
 * published that way by accident.
 */
object ManifestCatalog {

    /**
     * @param bundledDisplay the display file of this APK, for text the manifest does not carry
     *   (manifests published before Phase 106 carry none) and for the built-in compiler.
     * @param architecture `aarch64` or `x86_64`; null accepts any, for the list inside the APK.
     */
    fun cards(
        manifest: RepositoryManifest,
        bundledDisplay: List<CardDisplay>,
        architecture: String?,
    ): List<PackageItem> {
        val published = manifest.packages
            .filter { it.published }
            .filter { architecture == null || it.architecture == "all" || it.architecture == architecture }
            .associateBy { it.name }
        val live = manifest.display.filterNot { it.builtIn }.associateBy { it.packageName }
        val known = bundledDisplay.map { live[it.packageName].takeUnless { _ -> it.builtIn } ?: it }
        val added = live.values.filter { card -> bundledDisplay.none { it.packageName == card.packageName } }
        return (known + added).mapNotNull { card ->
            when {
                card.hidden -> null
                card.builtIn -> builtInItem(card)
                card.set.any { it.packageName !in published } -> null
                else -> published[card.packageName]?.let { item(card, it) }
            }
        }
    }

    /** IntelliSense cards install through `npm`, `pip` or `clang`; without those they cannot. */
    fun installable(item: PackageItem, manifest: RepositoryManifest, architecture: String?): Boolean =
        item.roots.filter { it.source == RootSource.PKG }.all { root ->
            manifest.packages.any {
                it.published && it.name == root.name &&
                    (architecture == null || it.architecture == "all" || it.architecture == architecture)
            }
        }

    private fun item(card: CardDisplay, entry: ManifestPackage): PackageItem {
        val roots = listOf(root(card.packageName, card.binary, card.probeFlag, card.removable)) +
            card.set.map { root(it.packageName, it.binary, it.probeFlag, card.removable) }
        return PackageItem(
            id = card.packageName,
            name = card.name ?: card.packageName,
            binary = card.binary,
            category = card.category ?: PackageCategory.UTILS,
            description = card.summary ?: entry.description.ifBlank { card.packageName },
            version = entry.version.ifBlank { "latest" },
            installCommand = InstallSets.installCommand(roots),
            runCommand = "${card.binary} ${card.runArgument}".trim(),
            installSet = roots,
            partOf = card.partOf,
        )
    }

    private fun builtInItem(card: CardDisplay): PackageItem = PackageItem(
        id = card.packageName,
        name = card.name ?: card.packageName,
        binary = card.binary,
        category = card.category ?: PackageCategory.COMPILERS,
        description = card.summary.orEmpty(),
        installCommand = "${card.binary} --help",
        runCommand = "${card.binary} ${card.runArgument}".trim(),
        isBuiltIn = true,
        installSet = listOf(
            InstallRoot(
                name = card.packageName,
                binary = card.binary,
                // `cc` always links something; the compiler itself is what answers a version.
                probe = "\"\$TCC_BIN\" ${card.probeFlag}",
                source = RootSource.BUILT_IN,
                removeCommand = null,
            )
        ),
    )

    private fun root(name: String, binary: String, flag: String, removable: Boolean) = InstallRoot(
        name = name,
        binary = binary,
        probe = InstallRoot.probeCommand(binary, flag),
        removeCommand = if (removable) "pkg uninstall -y $name" else null,
    )
}
