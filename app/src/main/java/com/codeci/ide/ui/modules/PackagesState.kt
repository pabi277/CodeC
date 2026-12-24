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
 * @param download the text of `repository.json`, or null when it cannot be had.
 */
class RepositoryManifestStore(
    private val saved: File,
    private val bundled: () -> RepositoryManifest,
    private val download: () -> String?,
) {
    fun lastKnown(): KnownManifest {
        val manifest = runCatching { saved.takeIf { it.isFile }?.readText() }.getOrNull()
            ?.let(RepositoryManifestParser::parse)
        return if (manifest != null) {
            KnownManifest(manifest, ListSource.SAVED, saved.lastModified())
        } else {
            KnownManifest(bundled(), ListSource.BUNDLED)
        }
    }

    /** Null when the repository gave no usable manifest; the saved copy then stays as it was. */
    fun refresh(): KnownManifest? {
        val text = download() ?: return null
        val manifest = RepositoryManifestParser.parse(text) ?: return null
        runCatching {
            saved.parentFile?.mkdirs()
            val partial = File(saved.parentFile, saved.name + ".partial")
            partial.writeText(text)
            if (!partial.renameTo(saved)) partial.delete()
        }
        return KnownManifest(manifest, ListSource.LIVE, saved.lastModified())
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
