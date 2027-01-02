package com.codeci.ide.ui.modules

import java.io.File

/** Where the list on the screen comes from. Anything but [LIVE] is labelled. */
enum class ListSource { BUNDLED, SAVED, LIVE }

data class KnownManifest(
    val manifest: RepositoryManifest,
    val source: ListSource,
    /** When it was downloaded; null for the copy inside the APK. */
    val savedAtMs: Long? = null,
)

/**
 * Phase 106.1: the published manifest, and the last one that was readable.
 *
 * Phase 109: the channel is split into family repositories, so a refresh asks
 * every family for its own `repository.json` and the parts are merged into the one
 * list the screen shows. Each answer is cached under its own name, so a family
 * that is offline does not erase what the others already said.
 *
 * @param download every family's name and the text of its `repository.json`;
 *   families that could not be reached are simply absent.
 */
class RepositoryManifestStore(
    private val saved: File,
    private val bundled: () -> RepositoryManifest,
    private val download: () -> List<Pair<String, String>>,
) {
    /** The legacy single-tree cache plus one file per family. */
    private fun cachedTexts(): List<String> {
        val directory = saved.parentFile ?: return emptyList()
        val legacy = saved.takeIf { it.isFile }?.let { runCatching { it.readText() }.getOrNull() }
        val family = directory.listFiles()
            ?.filter { it.isFile && it.name.startsWith(FAMILY_PREFIX) && it.name.endsWith(".json") }
            ?.sortedBy { it.name }
            ?.mapNotNull { runCatching { it.readText() }.getOrNull() }
            .orEmpty()
        return family + listOfNotNull(legacy)
    }

    private fun familyCache(name: String): File =
        File(saved.parentFile, "$FAMILY_PREFIX$name.json")

    fun lastKnown(): KnownManifest {
        val manifests = cachedTexts().mapNotNull(RepositoryManifestParser::parse)
        val merged = RepositoryManifestParser.merge(manifests)
        return if (merged != null) {
            KnownManifest(merged, ListSource.SAVED, savedAt())
        } else {
            KnownManifest(bundled(), ListSource.BUNDLED)
        }
    }

    /** Null when no repository gave a usable manifest; the saved copy then stays as it was. */
    fun refresh(): KnownManifest? {
        val answers = download()
        val manifests = answers.mapNotNull { (_, text) -> RepositoryManifestParser.parse(text) }
        val merged = RepositoryManifestParser.merge(manifests) ?: return null
        runCatching {
            saved.parentFile?.mkdirs()
            val written = mutableSetOf<File>()
            for ((name, text) in answers) {
                val target = familyCache(name)
                val partial = File(target.parentFile, target.name + ".partial")
                partial.writeText(text)
                if (!partial.renameTo(target)) partial.delete()
                written += target
            }
            // A family that stopped answering must not keep its old packages on
            // the screen: drop the caches that this refresh did not rewrite.
            saved.parentFile?.listFiles()
                ?.filter { it.isFile && it.name.startsWith(FAMILY_PREFIX) && it.name.endsWith(".json") && it !in written }
                ?.forEach { it.delete() }
            // The single-tree cache belongs to a channel that no longer exists once
            // the families answer: keeping it would put retired packages back on
            // the screen at the next start.
            if (written.isNotEmpty()) saved.delete()
        }
        return KnownManifest(merged, ListSource.LIVE, savedAt())
    }

    /** When the newest cached answer was written; null when nothing is cached. */
    private fun savedAt(): Long? {
        val directory = saved.parentFile ?: return saved.takeIf { it.isFile }?.lastModified()
        val times = directory.listFiles()
            ?.filter { it.isFile && it.name.startsWith(FAMILY_PREFIX) && it.name.endsWith(".json") }
            ?.map { it.lastModified() }
            .orEmpty() + listOfNotNull(saved.takeIf { it.isFile }?.lastModified())
        return times.maxOrNull()
    }

    private companion object {
        // Deliberately not a prefix of the legacy `repository.json`: that file is
        // the pre-split cache and must not be mistaken for a family's.
        const val FAMILY_PREFIX = "repository.family-"
    }
}

/** Everything the Packages screen shows. Every change goes through a function here. */
data class PackagesState(
    /** False until the disk has been read once. */
    val loaded: Boolean = false,
    val cards: List<PackageItem> = emptyList(),
    val source: ListSource = ListSource.BUNDLED,
    val savedAtMs: Long? = null,
    val refreshing: Boolean = false,
    val facts: Map<String, RootFacts> = emptyMap(),
    val records: Map<String, ProbeRecord> = emptyMap(),
    /** The last install of each card, by card id. */
    val runs: Map<String, InstallRun> = emptyMap(),
    /** Cards being uninstalled, and since when. */
    val removals: Map<String, Long> = emptyMap(),
    /** Roots whose probe is running or waiting its turn. */
    val checking: Set<String> = emptySet(),
) {
    /** The list may be out of date, and nothing is being done about it right now. */
    val stale: Boolean get() = loaded && !refreshing && source != ListSource.LIVE

    /** Something the user started is still changing the disk. */
    val busy: Boolean get() = removals.isNotEmpty() || runs.values.any { it.active }

    /** Every root on the screen, plus those of an install whose card has gone. */
    val roots: List<InstallRoot>
        get() = (cards.flatMap { it.roots } + runs.values.flatMap { it.roots }).distinctBy { it.key }

    fun statusOf(item: PackageItem): CardStatus = CardTruth.of(item.roots, facts, records)

    fun checkingRoot(item: PackageItem): InstallRoot? =
        item.roots.firstOrNull { !it.prerequisite && it.key in checking }

    fun withManifest(known: KnownManifest, cards: List<PackageItem>): PackagesState =
        copy(cards = cards, source = known.source, savedAtMs = known.savedAtMs)

    /** The repository did not answer: the same list, no longer claimed to be current. */
    fun unreachable(): PackagesState =
        if (source == ListSource.LIVE) copy(source = ListSource.SAVED) else this

    fun starting(item: PackageItem, atSec: Long): PackagesState {
        val status = statusOf(item)
        val roots = InstallSets.rootsToInstall(item.roots, status, facts)
        val run = InstallRun(
            itemId = item.id,
            roots = roots,
            startedAtSec = atSec,
            writtenBefore = roots.associate { it.key to facts[it.key]?.written },
            fresh = status.face == CardFace.AVAILABLE,
        )
        return copy(runs = runs + (item.id to run), removals = removals - item.id)
    }

    fun removing(item: PackageItem, atSec: Long): PackagesState =
        copy(removals = removals + (item.id to atSec), runs = runs - item.id)

    /**
     * One look at the disk while something is going on. An install that has just
     * ended puts its roots in [checking] in the same step, so there is no moment in
     * which a finished install looks verified without having been run.
     */
    fun observed(
        facts: Map<String, RootFacts>,
        nowSec: Long,
        decide: (InstallRun) -> InstallOutcome,
    ): PackagesState {
        val next = runs.mapValues { (_, run) ->
            if (run.active) InstallSets.advance(run, decide(run), nowSec) else run
        }
        val ended = next.filter { (id, run) -> !run.active && runs[id]?.active == true }.values
        val touched = ended.flatMap { it.roots }.filterNot { it.prerequisite }
        // One npm package holds the HTML, CSS and JSON servers: installing it for one
        // card has replaced the programs of the other two as well.
        val shared = touched.filter { it.source == RootSource.TOOL }.map { it.installCommand }.toSet()
        val toCheck = (touched + roots.filter { it.source == RootSource.TOOL && it.installCommand in shared })
            .map { it.key }.filter { facts[it]?.executable == true }
        val left = removals.filter { (id, since) ->
            val owned = cards.firstOrNull { it.id == id }?.roots.orEmpty().filterNot { it.prerequisite }
            nowSec - since < REMOVAL_LIMIT_SEC && owned.any { facts[it.key]?.present == true }
        }
        return copy(facts = facts, runs = next, removals = left, checking = checking + toCheck)
    }

    fun endedByRefresh(result: PkgResult?, nowSec: Long): PackagesState = copy(
        runs = runs.mapValues { (_, run) ->
            if (InstallSets.endedByRefresh(run, result, nowSec)) {
                run.copy(outcome = InstallOutcome.ENDED_WITHOUT_INSTALL)
            } else {
                run
            }
        }
    )

    /** What a manual refresh runs: all that is there, except what is being replaced right now. */
    fun rootsToCheck(): List<InstallRoot> {
        val moving = runs.values.filter { it.active }.flatMap { it.roots }.map { it.key }.toSet()
        return CardTruth.rootsToProbe(cards, facts).filterNot { it.key in moving }
    }

    fun checked(root: InstallRoot, record: ProbeRecord?): PackagesState = copy(
        records = if (record == null) records else records + (root.key to record),
        checking = checking - root.key,
    )

    /** An install that is complete, checked, and not yet mentioned to the user. */
    fun toAnnounce(): InstallRun? = runs.values.firstOrNull { run ->
        run.outcome == InstallOutcome.INSTALLED && !run.announced && run.roots.none { it.key in checking }
    }

    fun announced(itemId: String): PackagesState {
        val run = runs[itemId] ?: return this
        return copy(runs = runs + (itemId to run.copy(announced = true)))
    }

    private companion object {
        const val REMOVAL_LIMIT_SEC = 5 * 60L
    }
}
