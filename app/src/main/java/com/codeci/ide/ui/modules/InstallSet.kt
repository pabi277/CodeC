package com.codeci.ide.ui.modules

/**
 * Phase 106.2: one thing a card installs, and the one command that proves it runs.
 *
 * A **root** is usually a CodeC package (`npm`). An IntelliSense card also has
 * roots that `pip` or `npm` install (`python-lsp-server`), and the built-in C
 * compiler is a root that nothing installs.
 *
 * [probe] is a full shell line, always aimed at `$PREFIX/bin`: Android ships its
 * own `tar`, `grep` and `sed`, and a bare name would let those answer for a
 * package that is broken or not there.
 */
data class InstallRoot(
    val name: String,
    /** The file under `$PREFIX/bin` that this root provides. */
    val binary: String,
    val probe: String = probeCommand(binary, "--version"),
    val source: RootSource = RootSource.PKG,
    val installCommand: String = "pkg install -y $name",
    /** Puts the same version back over a damaged one. */
    val repairCommand: String = "pkg install -y --reinstall $name",
    /** Null when this root must not be removed. */
    val removeCommand: String? = "pkg uninstall -y $name",
    /** Needed by the card but not what the card is about (`npm` for a language server). */
    val prerequisite: Boolean = false,
) {
    /** Two cards may use one package through different programs (`clang`, `clangd`). */
    val key: String get() = "$name/$binary"

    companion object {
        fun probeCommand(binary: String, flag: String): String = "\"\$PREFIX/bin/$binary\" $flag"
    }
}

enum class RootSource { PKG, TOOL, BUILT_IN }

/** What `$PREFIX` says about one root, read without running anything. */
data class RootFacts(
    /** The package manager lists it, or its own program is there. */
    val present: Boolean = false,
    /** Its program exists and can be executed. */
    val executable: Boolean = false,
    /** What the program file is (size and date); null when there is no file. */
    val stamp: String? = null,
    /** The package manager lists it as completely installed. */
    val recorded: Boolean = false,
    /**
     * When the file was last put there. The same version installed twice has the
     * same [stamp], because both package managers keep the packed file's date.
     */
    val written: String? = stamp,
)

/** One tap on INSTALL, RETRY or REINSTALL: the roots in order, and how far it has come. */
data class InstallRun(
    val itemId: String,
    val roots: List<InstallRoot>,
    val startedAtSec: Long,
    /** [RootFacts.written] of each root before the install, by [InstallRoot.key]. */
    val writtenBefore: Map<String, String?> = emptyMap(),
    /** Nothing of this card was installed before: only then is a finish news. */
    val fresh: Boolean = true,
    val index: Int = 0,
    val stepStartedAtSec: Long = startedAtSec,
    val outcome: InstallOutcome = InstallOutcome.WAITING,
    /** The finish has been shown to the user. */
    val announced: Boolean = false,
) {
    val current: InstallRoot? get() = roots.getOrNull(index)
    val active: Boolean get() = outcome == InstallOutcome.WAITING && current != null

    /** The root the install stopped at, for the sentence on the card. */
    val stoppedAt: InstallRoot?
        get() = current.takeIf {
            outcome == InstallOutcome.FAILED || outcome == InstallOutcome.ENDED_WITHOUT_INSTALL
        }
}

/**
 * Phase 106.2: install sets. Node is `nodejs` **then** `npm`; the set installs in
 * that order, each root reports its own end, and a retry leaves alone every root
 * that is already in place.
 *
 * The whole set goes to the terminal as one line, joined with `&&`: it finishes
 * even when the user leaves Packages, and `&&` guarantees that a later root never
 * starts after an earlier one failed. Progress is read from the result line `pkg`
 * writes for each root ([PkgResult]); nothing is guessed from time.
 */
object InstallSets {

    fun installCommand(roots: List<InstallRoot>): String = roots.joinToString(" && ") { it.installCommand }

    /**
     * What one tap on the card's install button has to deal with, in order:
     * everything when nothing is there, only the roots in question when the set is
     * incomplete or broken, and the whole card for a deliberate REINSTALL.
     */
    fun rootsToInstall(
        roots: List<InstallRoot>,
        status: CardStatus,
        facts: Map<String, RootFacts>,
    ): List<InstallRoot> = when (status.face) {
        CardFace.AVAILABLE -> roots
        CardFace.INCOMPLETE, CardFace.FAILED ->
            roots.filter { if (it.prerequisite) facts[it.key]?.present != true else it in status.about }
        CardFace.UNCHECKED, CardFace.VERIFIED ->
            roots.filter { !it.prerequisite || facts[it.key]?.present != true }
    }

    /** The command for exactly [roots]: missing ones are installed, the others are put back. */
    fun fixCommand(roots: List<InstallRoot>, facts: Map<String, RootFacts>): String =
        roots.joinToString(" && ") { root ->
            if (facts[root.key]?.present == true) root.repairCommand else root.installCommand
        }

    /** Removes what the card owns; null when it owns nothing removable. */
    fun removeCommand(roots: List<InstallRoot>): String? {
        val owned = roots.filterNot { it.prerequisite }
        if (owned.isEmpty() || owned.any { it.removeCommand == null }) return null
        // Reversed: npm goes before the nodejs it depends on.
        return owned.reversed().mapNotNull { it.removeCommand }.joinToString(" && ")
    }

    /** What `pkg` was asked for in the current step; empty for a step another tool runs. */
    fun pkgTargets(run: InstallRun): List<String> =
        run.current?.takeIf { it.source == RootSource.PKG }?.let { listOf(it.name) } ?: emptyList()

    /**
     * True when the current root is certainly in place **because of this run**.
     *
     * For a package that is `pkg`'s own zero exit for it, or a later root of the
     * same run having ended (the `&&` proves the earlier one ended well). `pkg`
     * keeps only its last line, so when another command has replaced it the disk
     * answers: the package is listed as installed and its program was written after
     * the tap. Being on disk alone proves nothing: a reinstall starts with the file
     * there. A tool leaves no line at all, so there the program has to be new.
     */
    fun landed(run: InstallRun, facts: Map<String, RootFacts>, result: PkgResult?): Boolean {
        val root = run.current ?: return false
        val mine = result != null && result.isInstall && result.epochSec >= run.startedAtSec
        if (mine) {
            val later = run.roots.drop(run.index + 1).filter { it.source == RootSource.PKG }.map { it.name }
            if (result!!.targets.any { it in later }) return true
        }
        val fact = facts[root.key] ?: return false
        val rewritten = fact.written != null && fact.written != run.writtenBefore[root.key]
        return when (root.source) {
            RootSource.PKG ->
                (mine && result!!.exit == 0 && root.name in result.targets && fact.present) ||
                    (replaced(run, result) && fact.recorded && rewritten)
            RootSource.TOOL -> fact.executable && rewritten
            RootSource.BUILT_IN -> true
        }
    }

    /** `pkg` has since finished something that is not part of [run]. */
    private fun replaced(run: InstallRun, result: PkgResult?): Boolean =
        result != null && result.epochSec >= run.startedAtSec && result.targets.none { t -> run.roots.any { it.name == t } }

    /** One step forward. A step nobody has heard from in [STEP_LIMIT_SEC] is given up on. */
    fun advance(run: InstallRun, outcome: InstallOutcome, nowSec: Long): InstallRun = when {
        !run.active -> run
        outcome == InstallOutcome.INSTALLED ->
            if (run.index == run.roots.lastIndex) {
                run.copy(outcome = InstallOutcome.INSTALLED)
            } else {
                run.copy(index = run.index + 1, stepStartedAtSec = nowSec)
            }
        outcome == InstallOutcome.WAITING ->
            if (nowSec - run.stepStartedAtSec > STEP_LIMIT_SEC) {
                run.copy(outcome = InstallOutcome.ENDED_WITHOUT_INSTALL)
            } else {
                run
            }
        else -> run.copy(outcome = outcome)
    }

    /**
     * A manual refresh may end an install that can no longer report its own end: a
     * tool (`npm install -g …`) that failed says so only in the terminal, and `pkg`'s
     * line may have been replaced by another command's.
     */
    fun endedByRefresh(run: InstallRun, result: PkgResult?, nowSec: Long): Boolean =
        run.active && nowSec - run.stepStartedAtSec > REFRESH_GRACE_SEC &&
            (run.current?.source == RootSource.TOOL || replaced(run, result))

    /** A large package on a slow connection is still one step. */
    const val STEP_LIMIT_SEC = 2 * 60 * 60L
    const val REFRESH_GRACE_SEC = 60L
}
