package com.codeci.ide.ui.modules

import com.codeci.ide.ui.editor.snippets.JsonValue
import com.codeci.ide.ui.editor.snippets.SnippetJson

/** One line of `repository.json`: a package that is published for one architecture. */
data class ManifestPackage(
    val name: String,
    val version: String,
    val architecture: String,
    val description: String,
    val published: Boolean = true,
)

/** What a card says and which programs it stands for. Text only: never a command. */
data class CardDisplay(
    val packageName: String,
    /** The recipe this package comes out of (`curl` is part of `libcurl`). */
    val partOf: String? = null,
    val name: String? = null,
    val summary: String? = null,
    val category: PackageCategory? = null,
    val binary: String,
    val probeFlag: String,
    val runArgument: String,
    val set: List<SetMember> = emptyList(),
    val removable: Boolean = true,
    val builtIn: Boolean = false,
    /** Published, but deliberately without a card. */
    val hidden: Boolean = false,
)

data class SetMember(val packageName: String, val binary: String, val probeFlag: String)

data class RepositoryManifest(
    val packages: List<ManifestPackage>,
    val display: List<CardDisplay> = emptyList(),
    /** Entries that were left out because they are malformed, for the log. */
    val skipped: List<String> = emptyList(),
)

/**
 * Phase 106.1: reads the published manifest and the display block.
 *
 * The manifest arrives over HTTPS but outside the repository signature (`pkg`
 * checks that one itself, for every download). Its text ends up in terminal
 * commands, so names must match the package and program grammars and flags must be
 * on a fixed list. Anything else is skipped: a tampered manifest can hide cards or
 * reword them, but it cannot make CodeC run something.
 */
object RepositoryManifestParser {

    private val PACKAGE = Regex("[a-z0-9][a-z0-9+.-]{0,63}")
    private val BINARY = Regex("[A-Za-z0-9][A-Za-z0-9._+-]{0,63}")
    val PROBE_FLAGS = setOf("--version", "-version", "-V", "-v", "version")
    val RUN_ARGUMENTS = PROBE_FLAGS + setOf("", "--help", "status")

    private val CATEGORIES = mapOf(
        "compilers" to PackageCategory.COMPILERS,
        "editors" to PackageCategory.EDITORS,
        "languages" to PackageCategory.LANGUAGES,
        "cli" to PackageCategory.CLI_TOOLS,
        "utils" to PackageCategory.UTILS,
    )

    /** Null when this is not a usable manifest (a login page, half a file, no packages). */
    fun parse(text: String): RepositoryManifest? {
        val root = SnippetJson.parse(text) as? JsonValue.Obj ?: return null
        val skipped = mutableListOf<String>()
        val packages = (root["packages"] as? JsonValue.Arr)?.items.orEmpty().mapIndexedNotNull { i, node ->
            readPackage(node) ?: null.also { skipped += "package #$i" }
        }
        if (packages.isEmpty()) return null
        val block = root["display"] as? JsonValue.Obj
        return RepositoryManifest(packages, readCards(block, skipped), skipped)
    }

    /** The display file on its own (the copy inside the APK). */
    fun parseDisplay(text: String): List<CardDisplay> =
        readCards(SnippetJson.parse(text) as? JsonValue.Obj, mutableListOf())

    /**
     * One manifest from the family repositories.
     *
     * The channel is split, so each family publishes the `repository.json` for the
     * debs it carries — `core` has the dependency closure, `tools`/`net`/... have
     * roots. The screen shows one list, so the parts are joined here: a package
     * published in two families (it should not be, see split-channel.py) appears
     * once, first family wins.
     */
    fun merge(manifests: List<RepositoryManifest>): RepositoryManifest? {
        if (manifests.isEmpty()) return null
        val packages = manifests.flatMap { it.packages }.distinctBy { it.name to it.architecture }
        val display = manifests.flatMap { it.display }.distinctBy { it.packageName }
        val skipped = manifests.flatMap { it.skipped }
        if (packages.isEmpty()) return null
        return RepositoryManifest(packages, display, skipped)
    }

    private fun readPackage(node: JsonValue): ManifestPackage? {
        val obj = node as? JsonValue.Obj ?: return null
        val name = obj.text("name")?.takeIf(PACKAGE::matches) ?: return null
        val architecture = obj.text("architecture") ?: return null
        return ManifestPackage(
            name = name,
            version = obj.text("version").orEmpty(),
            architecture = architecture,
            description = obj.text("description").orEmpty(),
            published = obj.flag("published", default = true),
        )
    }

    private fun readCards(block: JsonValue.Obj?, skipped: MutableList<String>): List<CardDisplay> =
        (block?.get("cards") as? JsonValue.Arr)?.items.orEmpty().mapIndexedNotNull { i, node ->
            readCard(node) ?: null.also { skipped += "card #$i" }
        }

    private fun readCard(node: JsonValue): CardDisplay? {
        val obj = node as? JsonValue.Obj ?: return null
        val main = readMember(obj) ?: return null
        val run = obj.text("run").orEmpty()
        if (run !in RUN_ARGUMENTS) return null
        val setNodes = (obj["set"] as? JsonValue.Arr)?.items.orEmpty()
        val set = setNodes.mapNotNull { (it as? JsonValue.Obj)?.let(::readMember) }
        // Half a set is not a set: installing it would be the bug this phase removes.
        if (set.size != setNodes.size) return null
        return CardDisplay(
            packageName = main.packageName,
            partOf = obj.text("partOf")?.takeIf(PACKAGE::matches),
            name = obj.text("name")?.oneLine(),
            summary = obj.text("summary")?.oneLine(),
            category = obj.text("category")?.let(CATEGORIES::get),
            binary = main.binary,
            probeFlag = main.probeFlag,
            runArgument = run,
            set = set,
            removable = obj.flag("removable", default = true),
            builtIn = obj.flag("builtIn", default = false),
            hidden = obj.flag("hidden", default = false),
        )
    }

    private fun readMember(obj: JsonValue.Obj): SetMember? {
        val name = obj.text("package")?.takeIf(PACKAGE::matches) ?: return null
        val binary = (obj.text("binary") ?: name).takeIf(BINARY::matches) ?: return null
        val flag = (obj.text("probe") ?: "--version").takeIf { it in PROBE_FLAGS } ?: return null
        return SetMember(name, binary, flag)
    }

    private fun JsonValue.Obj.text(key: String): String? = SnippetJson.asString(this[key])

    private fun JsonValue.Obj.flag(key: String, default: Boolean): Boolean =
        (this[key] as? JsonValue.Bool)?.value ?: default

    private fun String.oneLine(): String? =
        replace(Regex("\\s+"), " ").trim().take(MAX_TEXT).takeIf { it.isNotEmpty() }

    private const val MAX_TEXT = 300
}
