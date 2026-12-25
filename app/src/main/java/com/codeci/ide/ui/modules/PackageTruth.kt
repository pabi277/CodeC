package com.codeci.ide.ui.modules

import java.io.File

/** How one probe ended. A pure function of the root and the run result, nothing else. */
data class ProbeRecord(
    val passed: Boolean,
    /** [RootFacts.stamp] at the time: the verdict is about that file and no other. */
    val stamp: String?,
    val atSec: Long,
) {
    companion object {
        fun of(facts: RootFacts, exitCode: Int?, timedOut: Boolean, atSec: Long): ProbeRecord =
            ProbeRecord(passed = exitCode == 0 && !timedOut, stamp = facts.stamp, atSec = atSec)
    }
}

/**
 * Phase 106.2: the verdicts, one line per root:
 * `<epoch-seconds> <ok|failed> <stamp> <name/binary>`.
 *
 * Kept under `$PREFIX`, next to `pkg`'s result file, so a userland that is
 * replaced takes its verdicts with it.
 */
object ProbeLedger {
    const val RELATIVE_PATH = "var/lib/codec-pkg/probes"

    fun encode(records: Map<String, ProbeRecord>): String = records.entries
        .sortedBy { it.key }
        .joinToString("") { (key, r) -> "${r.atSec} ${if (r.passed) "ok" else "failed"} ${r.stamp ?: "-"} $key\n" }

    /** A garbled line is skipped: the worst case is a card that asks to be checked again. */
    fun decode(text: String?): Map<String, ProbeRecord> = text.orEmpty().lineSequence().mapNotNull { line ->
        val parts = line.trim().split(' ')
        if (parts.size != 4) return@mapNotNull null
        val at = parts[0].toLongOrNull() ?: return@mapNotNull null
        val passed = when (parts[1]) {
            "ok" -> true
            "failed" -> false
            else -> return@mapNotNull null
        }
        parts[3] to ProbeRecord(passed, parts[2].takeIf { it != "-" }, at)
    }.toMap()

    fun read(prefix: File): Map<String, ProbeRecord> =
        decode(runCatching { File(prefix, RELATIVE_PATH).takeIf { it.isFile }?.readText() }.getOrNull())

    fun write(prefix: File, records: Map<String, ProbeRecord>) {
        val file = File(prefix, RELATIVE_PATH)
        runCatching {
            file.parentFile?.mkdirs()
            val partial = File(file.parentFile, "probes.partial")
            partial.writeText(encode(records))
            if (!partial.renameTo(file)) partial.delete()
        }
    }
}

/** Reads [RootFacts] from a userland prefix. No shell, no process. */
object PackageDisk {

    /** Names dpkg lists as fully installed, stanza by stanza. */
    fun installedPackages(status: String): Set<String> {
        val names = HashSet<String>()
        var name: String? = null
        var installed = false
        for (line in status.lineSequence() + "") {
            when {
                line.isBlank() -> {
                    if (installed) name?.let(names::add)
                    name = null
                    installed = false
                }
                line.startsWith("Package:") -> name = line.substringAfter(':').trim()
                line.startsWith("Status:") -> installed = line.substringAfter(':').trim() == "install ok installed"
            }
        }
        return names
    }

    fun installedPackages(prefix: File): Set<String> = installedPackages(
        runCatching { File(prefix, "var/lib/dpkg/status").takeIf { it.isFile }?.readText() }.getOrNull().orEmpty()
    )

    /** @param writtenAt identifies the moment a file was put there; null when it cannot be told. */
    fun facts(
        prefix: File,
        root: InstallRoot,
        installed: Set<String>,
        writtenAt: (File) -> String? = { null },
    ): RootFacts {
        val file = File(prefix, "bin/${root.binary}")
        val executable = file.isFile && file.canExecute()
        // BusyBox answers to `tar` and `grep` too. That is not GNU tar being installed.
        val stand = executable && root.binary != "busybox" &&
            runCatching { file.canonicalFile.name }.getOrNull() == "busybox"
        val recorded = root.source == RootSource.PKG && root.name in installed
        val stamp = if (file.isFile) "${file.length()}:${file.lastModified()}" else null
        return RootFacts(
            present = recorded || (executable && !stand),
            executable = executable && !stand,
            stamp = stamp,
            recorded = recorded,
            written = if (stamp == null) null else writtenAt(file) ?: stamp,
        )
    }
}

enum class RootState {
    MISSING,

    /** There, and never run by CodeC, or changed since it was. */
    UNCHECKED,

    /** There, and it did not run. */
    FAILED,
    VERIFIED,
}

/** Which of the card's five faces to show. [INCOMPLETE], [UNCHECKED] and [FAILED] never wear a ✓. */
enum class CardFace { AVAILABLE, INCOMPLETE, UNCHECKED, FAILED, VERIFIED }

data class CardStatus(
    val face: CardFace,
    /** The roots the face is about: the missing, unchecked or failed ones. */
    val about: List<InstallRoot> = emptyList(),
) {
    val installed: Boolean get() = face != CardFace.AVAILABLE
}

/**
 * Phase 106.2: a ✓ means that every probe in the set passed, against the files that
 * are there now. A prerequisite is not judged: a language server that runs does not
 * need `npm` any more, and `npm` has its own place on the Node card.
 */
object CardTruth {

    fun stateOf(root: InstallRoot, facts: RootFacts?, record: ProbeRecord?): RootState = when {
        facts == null || !facts.present -> RootState.MISSING
        // Listed as installed with nothing to run: no shell is needed to know that.
        !facts.executable -> RootState.FAILED
        record == null || record.stamp != facts.stamp -> RootState.UNCHECKED
        record.passed -> RootState.VERIFIED
        else -> RootState.FAILED
    }

    fun of(
        roots: List<InstallRoot>,
        facts: Map<String, RootFacts>,
        records: Map<String, ProbeRecord>,
    ): CardStatus {
        val owned = roots.filterNot { it.prerequisite }
        val states = owned.associateWith { stateOf(it, facts[it.key], records[it.key]) }
        fun having(state: RootState) = owned.filter { states[it] == state }
        return when {
            owned.all { states[it] == RootState.MISSING } -> CardStatus(CardFace.AVAILABLE)
            having(RootState.MISSING).isNotEmpty() -> CardStatus(CardFace.INCOMPLETE, having(RootState.MISSING))
            having(RootState.FAILED).isNotEmpty() -> CardStatus(CardFace.FAILED, having(RootState.FAILED))
            having(RootState.UNCHECKED).isNotEmpty() -> CardStatus(CardFace.UNCHECKED, having(RootState.UNCHECKED))
            else -> CardStatus(CardFace.VERIFIED)
        }
    }

    /** The roots of [items] worth running: each once, and only what is there to run. */
    fun rootsToProbe(items: List<PackageItem>, facts: Map<String, RootFacts>): List<InstallRoot> =
        items.flatMap { it.roots }.filterNot { it.prerequisite }.distinctBy { it.key }
            .filter { facts[it.key]?.executable == true }
}
