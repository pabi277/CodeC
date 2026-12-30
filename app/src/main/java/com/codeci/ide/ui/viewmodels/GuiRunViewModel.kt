package com.codeci.ide.ui.viewmodels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codeci.ide.ui.gui.GuiDisplayNumber
import com.codeci.ide.ui.gui.GuiLaunchPolicy
import com.codeci.ide.ui.gui.GuiServerWait
import com.codeci.ide.ui.services.CompilerSettings
import com.codeci.ide.ui.services.ExecutionRunner
import com.codeci.ide.ui.services.RunEvent
import com.codeci.ide.ui.services.RunForegroundService
import com.codeci.ide.ui.services.RunSpec
import com.codeci.ide.ui.terminal.ShellBootstrap
import com.codeci.ide.ui.utils.AppLogger
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the editor asks the activity-scoped runner to show. */
data class GuiRunRequest(
    val workDir: File,
    /** The command that runs the script, exactly as RUN ▶ would have run it. */
    val runCommand: String,
    val title: String,
)

/** The run's life: nothing → starting the display → running → ended (or failed). */
sealed class GuiRunState {
    data object Idle : GuiRunState()
    data class Starting(val title: String) : GuiRunState()
    data class Running(val title: String, val port: Int, val width: Int, val height: Int) : GuiRunState()
    data class Ended(val title: String, val reason: String) : GuiRunState()
    data class Failed(val title: String, val reason: String) : GuiRunState()
}

/**
 * Phase 107.2 — the GUI run: one display server, one script, one lifetime.
 *
 * Activity-scoped on purpose (like the terminal's and packages' ViewModels):
 * the run outlives the editor's route, and the display screen reads its state.
 *
 * Lifecycle, pinned by `GuiLifecycleTest` on the pure policies and by
 * `GuiOrchestrationWiringTest` on this file:
 *
 * 1. `start` raises the foreground notification (the same service the LAN
 *    server and long runs use — no second service type), then starts
 *    `Xvnc` **directly** (no `sh -c`), so the process handle we hold is the
 *    server itself and `destroy()` reaches exactly it.
 * 2. The script runs only after the RFB port answers [GuiServerWait].
 * 3. Either side ending ends both: the script exits → the server is reaped;
 *    the server dies (the system's phantom-process pressure included) →
 *    the script is killed. Stop, Back and `onCleared` do the same.
 * 4. Everything is reaped in one `finally`; a failure before "Running"
 *    (no Xvnc, a port that never opens) is reported with the server's own
 *    last words, never a silent nothing.
 */
class GuiRunViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<GuiRunState>(GuiRunState.Idle)
    val state: StateFlow<GuiRunState> = _state.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    private var runJob: Job? = null
    private var xvnc: Process? = null
    private var script: ExecutionRunner? = null

    fun start(request: GuiRunRequest) {
        if (_state.value is GuiRunState.Starting || _state.value is GuiRunState.Running) return
        val app = getApplication<Application>()
        _log.value = emptyList()
        _state.value = GuiRunState.Starting(request.title)
        RunForegroundService.stopCallback = { stop() }
        RunForegroundService.start(app, app.getString(com.codeci.ide.R.string.foreground_run_title, "GUI · ${request.title}"))
        runJob = viewModelScope.launch {
            try {
                run(request)
            } finally {
                reap(app)
            }
        }
    }

    private suspend fun run(request: GuiRunRequest) {
        val app = getApplication<Application>()
        val prepared = withContext(Dispatchers.IO) {
            ShellBootstrap(app).prepare(CompilerSettings("c11", warnings = true, optimization = 0))
        }
        val xvncFile = File(File(prepared.prefix, "bin"), GuiLaunchPolicy.XVNC_BINARY)
        if (!xvncFile.canExecute()) {
            fail(request.title, app.getString(com.codeci.ide.R.string.gui_needs_xvnc))
            return
        }
        val tmp = File(prepared.env["TMPDIR"] ?: File(prepared.prefix, "tmp").absolutePath)
        val taken: List<String> = (tmp.list() ?: emptyArray()).toList() +
            (File(tmp, ".X11-unix").list() ?: emptyArray()).toList()
        val display = GuiDisplayNumber.firstFree(taken)
        val metrics = app.resources.displayMetrics
        val plan = GuiLaunchPolicy.plan(display, metrics.widthPixels, metrics.heightPixels, prepared.env)

        val server = ProcessBuilder(listOf(xvncFile.absolutePath) + plan.serverArgs).apply {
            environment().clear()
            environment().putAll(prepared.env)
            redirectErrorStream(true)
        }.start()
        xvnc = server
        pump(server, tag = "Xvnc")

        // The pure wait parks its thread; it runs on IO, and the park
        // notices Stop within one poll instead of waiting out the window.
        val runContext = currentCoroutineContext()
        val up = withContext(Dispatchers.IO) {
            GuiServerWait.awaitPort(
                port = plan.rfbPort,
                isReady = GuiServerWait::portIsOpen,
                sleep = { ms ->
                    if (!runContext.isActive) throw CancellationException("display wait cancelled")
                    Thread.sleep(ms)
                },
            )
        }
        if (!up) {
            val exit = exitOf(server)
            val reason = if (exit != null) {
                app.getString(com.codeci.ide.R.string.gui_run_xvnc_died, exit)
            } else {
                app.getString(com.codeci.ide.R.string.gui_run_timeout)
            }
            fail(request.title, reason)
            return
        }
        _state.value = GuiRunState.Running(request.title, plan.rfbPort, plan.width, plan.height)
        AppLogger.i("Gui", "display :$display up on 127.0.0.1:${plan.rfbPort} (${plan.width}x${plan.height})")

        // The server's heartbeat: if it dies under us (phantom-process
        // pressure, a crash), the script must not keep running against a
        // dead display.
        val watcher = viewModelScope.launch {
            while (true) {
                delay(SERVER_POLL_MS)
                val exit = exitOf(server)
                if (exit != null) {
                    end(request.title, app.getString(com.codeci.ide.R.string.gui_run_display_ended, exit))
                    script?.let { stop() }
                    break
                }
            }
        }
        try {
            val runner = ExecutionRunner(
                shell = prepared.shell,
                environment = plan.clientEnv,
                runTimeoutSeconds = RUN_TIMEOUT_SECONDS,
            )
            script = runner
            runner.run(RunSpec(workDir = request.workDir, buildCommand = null, runCommand = request.runCommand))
                .collect { event ->
                    when (event) {
                        is RunEvent.Output -> appendLog(event.line)
                        is RunEvent.RunFinished -> {
                            val exit = if (event.timedOut) ExecutionRunner.TIMED_OUT_EXIT_CODE else event.exitCode
                            end(request.title, app.getString(com.codeci.ide.R.string.gui_run_ended, exit))
                        }
                        is RunEvent.Failed -> fail(request.title, event.message)
                        else -> Unit
                    }
                }
        } finally {
            watcher.cancel()
        }
    }

    /** User Stop, Back, the notification's Stop, or a finished run: tear both down. */
    fun stop() {
        runJob?.cancel()
        runJob = null
    }

    /** The display screen was left: forget the last run's result. */
    fun clear() {
        if (_state.value !is GuiRunState.Running && _state.value !is GuiRunState.Starting) {
            _state.value = GuiRunState.Idle
            _log.value = emptyList()
        }
    }

    private fun reap(app: Application) {
        script = null
        val server = xvnc
        xvnc = null
        if (server != null) {
            destroyProcess(server)
            AppLogger.i("Gui", "display server reaped (alive=${isAlive(server)})")
        }
        RunForegroundService.stop(app)
    }

    private fun end(title: String, reason: String) {
        if (_state.value is GuiRunState.Running) {
            appendLog(reason)
            _state.value = GuiRunState.Ended(title, reason)
            runJob?.cancel()
        }
    }

    private fun fail(title: String, reason: String) {
        if (_state.value !is GuiRunState.Failed) {
            appendLog(reason)
            _state.value = GuiRunState.Failed(title, reason)
            runJob?.cancel()
        }
    }

    private fun appendLog(line: String) {
        _log.update { (it + line).takeLast(MAX_LOG_LINES) }
    }

    private fun pump(process: Process, tag: String) {
        Thread {
            try {
                BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val text = line ?: continue
                        if (text.isNotBlank()) appendLog(text)
                    }
                }
            } catch (_: Exception) {
                // Process ended — nothing more to forward.
            }
        }.also {
            it.name = "codec-gui-$tag"
            it.isDaemon = true
            it.start()
        }
    }

    private fun exitOf(process: Process): Int? = try {
        process.exitValue()
    } catch (_: IllegalThreadStateException) {
        null
    }

    private fun isAlive(process: Process): Boolean = exitOf(process) == null

    /** `destroy()` everywhere, then `destroyForcibly()` where the runtime has it (API 26+). */
    private fun destroyProcess(process: Process) {
        runCatching { process.destroy() }
        runCatching { Process::class.java.getMethod("destroyForcibly").invoke(process) }
    }

    override fun onCleared() {
        stop()
        reap(getApplication())
        super.onCleared()
    }

    companion object {
        /** A GUI program may stay open all day; the runner's timeout is a day. */
        const val RUN_TIMEOUT_SECONDS = 86_400L
        const val SERVER_POLL_MS = 500L
        const val MAX_LOG_LINES = 200
    }
}
