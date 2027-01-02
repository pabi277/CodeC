package com.codeci.ide.ui.viewmodels

import android.app.Application
import android.system.Os
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codeci.ide.ui.modules.InstallOutcome
import com.codeci.ide.ui.modules.InstallRoot
import com.codeci.ide.ui.modules.InstallRun
import com.codeci.ide.ui.modules.InstallSets
import com.codeci.ide.ui.modules.KnownManifest
import com.codeci.ide.ui.modules.PackageCatalog
import com.codeci.ide.ui.modules.PackageDisk
import com.codeci.ide.ui.modules.PackageItem
import com.codeci.ide.ui.modules.PackagesState
import com.codeci.ide.ui.modules.PkgResult
import com.codeci.ide.ui.modules.ProbeLedger
import com.codeci.ide.ui.modules.ProbeRecord
import com.codeci.ide.ui.modules.RepositoryManifestStore
import com.codeci.ide.ui.modules.RootFacts
import com.codeci.ide.ui.modules.RootSource
import com.codeci.ide.ui.services.EmbeddedCompiler
import com.codeci.ide.ui.services.ExecutionRunner
import com.codeci.ide.ui.services.RunEvent
import com.codeci.ide.ui.services.RunSpec
import com.codeci.ide.ui.terminal.PreparedShell
import com.codeci.ide.ui.terminal.ShellBootstrap
import com.codeci.ide.ui.terminal.ShellEnvironment
import com.codeci.ide.ui.terminal.UserlandManifest
import com.codeci.ide.ui.utils.AppLogger
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Phase 106: the wiring behind the Packages screen. The decisions are pure
 * ([PackagesState], [InstallSets], `ManifestCatalog`, `CardTruth`); this class does
 * the downloading, the disk reads and the probes.
 *
 * It belongs to the activity, not to the screen: an install sends the user to the
 * Terminal, and the Packages screen has to know about it when they come back.
 */
class PackagesViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val prefix = ShellEnvironment.prefixDir(application.filesDir)

    // A device CodeC has no Linux tools for is offered none of their packages.
    private val architecture = UserlandManifest.archName() ?: "unsupported"
    private val store = RepositoryManifestStore(
        saved = File(application.filesDir, "packages/repository.json"),
        bundled = { PackageCatalog.bundledManifest },
        // The channel is split: every family publishes the manifest for the debs it
        // carries, and the screen shows their union. The catalogue is asked of all
        // eight so a card is never hidden just because its family is not enabled;
        // what `pkg install` may use is decided by the enabled list, not by this.
        download = {
            val base = ShellEnvironment.PACKAGE_REPOSITORY_BASE_URL
            ShellEnvironment.PACKAGE_REPOSITORY_FAMILIES.mapNotNull { family ->
                downloadText("$base/$family/repository.json")?.let { family to it }
            }
        },
    )

    private val _state = MutableStateFlow(PackagesState())
    val state: StateFlow<PackagesState> = _state.asStateFlow()

    /** One probe at a time: they are cheap, and a phone is not a build server. */
    private val probeLock = Mutex()

    /** The screen came into view: look at the disk, and ask the repository once. No probes. */
    fun open() {
        viewModelScope.launch {
            if (!_state.value.loaded) {
                val known = withContext(Dispatchers.IO) { store.lastKnown() }
                val records = withContext(Dispatchers.IO) { ProbeLedger.read(prefix) }
                val cards = withContext(Dispatchers.Default) { cardsOf(known) }
                _state.update { it.withManifest(known, cards).copy(records = records) }
            }
            val facts = readFacts()
            _state.update { it.copy(facts = facts, loaded = true) }
            if (_state.value.stale) fetch()
        }
    }

    /** The refresh button: a new list, and every installed program is run once. */
    fun refresh() {
        if (_state.value.refreshing) return
        viewModelScope.launch {
            fetch()
            val result = withContext(Dispatchers.IO) { PkgResult.read(prefix) }
            val facts = readFacts()
            _state.update { it.copy(facts = facts).endedByRefresh(result, nowSec()) }
            probe(_state.value.rootsToCheck())
        }
    }

    /** Records the install and returns the command the screen has to send. */
    fun startInstall(item: PackageItem, startedAtSec: Long): String {
        _state.update { it.starting(item, startedAtSec) }
        val now = _state.value
        return InstallSets.fixCommand(now.runs.getValue(item.id).roots, now.facts)
    }

    fun startRemoval(item: PackageItem) = _state.update { it.removing(item, nowSec()) }

    fun announced(itemId: String) = _state.update { it.announced(itemId) }

    /** One look at the disk while an install runs; what has just ended is then checked. */
    fun observe(facts: Map<String, RootFacts>, decide: (InstallRun) -> InstallOutcome) {
        val now = nowSec()
        val before = _state.getAndUpdate { it.observed(facts, now, decide) }
        val waiting = before.observed(facts, now, decide).checking - before.checking
        if (waiting.isNotEmpty()) {
            viewModelScope.launch { probe(before.roots.filter { it.key in waiting }) }
        }
    }

    suspend fun readFacts(): Map<String, RootFacts> = withContext(Dispatchers.IO) {
        val installed = PackageDisk.installedPackages(prefix)
        _state.value.roots.associate { it.key to factsOf(it, installed) }
    }

    private fun factsOf(root: InstallRoot, installed: Set<String>): RootFacts {
        if (root.source != RootSource.BUILT_IN) return PackageDisk.facts(prefix, root, installed, ::writtenAt)
        val tcc = EmbeddedCompiler.tccBinary(app) ?: return RootFacts()
        return RootFacts(present = true, executable = true, stamp = "${tcc.length()}:${tcc.lastModified()}")
    }

    private suspend fun fetch() {
        _state.update { it.copy(refreshing = true) }
        try {
            val known = withContext(Dispatchers.IO) { store.refresh() }
            if (known == null) {
                _state.update { it.unreachable() }
                return
            }
            known.manifest.skipped.forEach { AppLogger.w(TAG, "skipped a malformed manifest entry: $it") }
            val cards = withContext(Dispatchers.Default) { cardsOf(known) }
            _state.update { it.withManifest(known, cards) }
            // Cards that are new to the list have roots nobody has looked for yet.
            val facts = readFacts()
            _state.update { it.copy(facts = facts) }
        } finally {
            _state.update { it.copy(refreshing = false) }
        }
    }

    private fun cardsOf(known: KnownManifest): List<PackageItem> =
        PackageCatalog.cardsOf(known.manifest, architecture)

    /** Runs each root's one check in the prefix shell, never in the user's session. */
    private suspend fun probe(roots: List<InstallRoot>) {
        if (roots.isEmpty()) return
        _state.update { s -> s.copy(checking = s.checking + roots.map { it.key }) }
        probeLock.withLock {
            val shell = withContext(Dispatchers.IO) {
                runCatching { ShellBootstrap(app).prepare() }
                    .onFailure { AppLogger.e(TAG, "no shell to check packages with", it) }
                    .getOrNull()
            }
            for (root in roots) {
                val record = shell?.let { check(root, it) }
                _state.update { it.checked(root, record) }
            }
            withContext(Dispatchers.IO) { ProbeLedger.write(prefix, _state.value.records) }
        }
    }

    private suspend fun check(root: InstallRoot, shell: PreparedShell): ProbeRecord? {
        val facts = withContext(Dispatchers.IO) { factsOf(root, PackageDisk.installedPackages(prefix)) }
        // In a subshell, so that no program waits for input that nobody will type.
        val command = "( ${root.probe} ) </dev/null"
        val finished = runCatching {
            ExecutionRunner(shell.shell, shell.env).run(RunSpec(shell.home, null, command))
                .filterIsInstance<RunEvent.RunFinished>().firstOrNull()
        }.onFailure { AppLogger.e(TAG, "could not check ${root.name}", it) }.getOrNull() ?: return null
        val record = ProbeRecord.of(facts, finished.exitCode, finished.timedOut, nowSec())
        if (!record.passed) AppLogger.w(TAG, "${root.name} did not pass its check (exit ${finished.exitCode})")
        return record
    }

    /** `lstat`: a tool's program is a link into its package, and it is the link that is new. */
    private fun writtenAt(file: File): String? =
        runCatching { Os.lstat(file.absolutePath).let { "${it.st_ino}:${it.st_ctime}" } }.getOrNull()

    private fun nowSec(): Long = System.currentTimeMillis() / 1000

    private fun downloadText(url: String): String? = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "CodeC-IDE")
            if (connection.responseCode !in 200..299) {
                AppLogger.w(TAG, "package list: HTTP ${connection.responseCode}")
                null
            } else {
                connection.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        check(out.size() <= MAX_MANIFEST_BYTES) { "package list is too large" }
                    }
                    out.toString("UTF-8")
                }
            }
        } finally {
            connection.disconnect()
        }
    } catch (e: Exception) {
        AppLogger.w(TAG, "package list not available: ${e.message}")
        null
    }

    private companion object {
        const val TAG = "Packages"
        const val MAX_MANIFEST_BYTES = 8 * 1024 * 1024
    }
}
