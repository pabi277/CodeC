package com.codeci.ide.ui.terminal

import com.codeci.ide.ui.utils.AppLogger
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Glue between a [PtySession] and the [TerminalEmulator]: one reader
 * coroutine feeds bytes into the VT parser; keyboard input is written to
 * the PTY master. Safe to construct off the main thread.
 */
class TerminalSession(
    private val emulator: TerminalEmulator = TerminalEmulator()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = AtomicBoolean(false)
    private var pty: PtySession? = null
    private var readerJob: Job? = null

    /**
     * Phase 19.3: snapshots are published by a frame-paced emitter instead of
     * once per PTY chunk. Conflated StateFlow + per-chunk publishes dropped
     * intermediate frames, so streaming output only appeared when it finished.
     */
    private val renderPump = RenderPump { publish() }
    private var renderJob: Job? = null

    private val _snapshot = MutableStateFlow(emulator.snapshot())
    val snapshot: StateFlow<TerminalSnapshot> = _snapshot.asStateFlow()

    private val _alive = MutableStateFlow(false)
    val alive: StateFlow<Boolean> = _alive.asStateFlow()

    private val _exitCode = MutableStateFlow<Int?>(null)
    val exitCode: StateFlow<Int?> = _exitCode.asStateFlow()

    private val _lifecycle = MutableStateFlow(TerminalLifecycle.EXITED)
    val lifecycle: StateFlow<TerminalLifecycle> = _lifecycle.asStateFlow()

    private val _shellReady = MutableStateFlow(false)
    val shellReady: StateFlow<Boolean> = _shellReady.asStateFlow()

    private val _shellReadyEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val shellReadyEvents: SharedFlow<Unit> = _shellReadyEvents.asSharedFlow()

    private val _storagePermissionRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val storagePermissionRequests: SharedFlow<Unit> = _storagePermissionRequests.asSharedFlow()

    private val _codecApiRequests = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val codecApiRequests: SharedFlow<String> = _codecApiRequests.asSharedFlow()

    private val _bellEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val bellEvents: SharedFlow<Unit> = _bellEvents.asSharedFlow()

    /** Phase 19.5: OSC 52 clipboard-write requests from the running program. */
    private val _clipboardWrites = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val clipboardWrites: SharedFlow<String> = _clipboardWrites.asSharedFlow()

    init {
        emulator.onStoragePermissionRequested = {
            _storagePermissionRequests.tryEmit(Unit)
        }
        emulator.onCodecApiRequest = { payload ->
            _codecApiRequests.tryEmit(payload)
        }
        emulator.onBell = {
            _bellEvents.tryEmit(Unit)
        }
        emulator.onClipboardWrite = { text ->
            _clipboardWrites.tryEmit(text)
        }
        emulator.onShellReady = {
            if (_alive.value && !_shellReady.value) {
                _shellReady.value = true
                _lifecycle.value = TerminalLifecycle.RUNNING
                _shellReadyEvents.tryEmit(Unit)
            }
        }
    }

    val bracketedPaste: Boolean get() = synchronized(emulator) { emulator.bracketedPaste }

    fun wrapPaste(text: String): String = synchronized(emulator) { emulator.wrapPaste(text) }

    fun cursorKey(direction: Char): String =
        synchronized(emulator) { emulator.cursorKey(direction) }

    /** Paint the immediate startup state before install/prepare work begins. */
    fun beginStarting() {
        synchronized(this) {
            _shellReady.value = false
            _lifecycle.value = TerminalLifecycle.STARTING
        }
    }

    @Synchronized
    fun start(prepared: PreparedShell) {
        stopLocked()
        _shellReady.value = false
        _lifecycle.value = TerminalLifecycle.STARTING
        try {
            val session = PtySession.startShell(prepared)
            pty = session
            running.set(true)
            _alive.value = true
            _exitCode.value = null
            session.setWindowSize(emulator.rows, emulator.cols, lastWidthPx, lastHeightPx)
            renderJob?.cancel()
            renderJob = renderPump.start(scope)
            readerJob = scope.launch { readLoop(session) }
        } catch (e: Exception) {
            AppLogger.e("TerminalSession", "failed to start shell", e)
            val message = "\r\n[terminal] could not start a shell: ${e.message}\r\n" +
                "[terminal] PTY JNI=${PtyNative.nativeAvailable}\r\n"
            synchronized(emulator) { emulator.feed(message) }
            publish()
            _alive.value = false
            _shellReady.value = false
            _lifecycle.value = TerminalLifecycle.FAILED
        }
    }

    fun send(text: String) {
        val session = pty ?: return
        if (text.isEmpty() || session.closed) return
        try {
            session.write(text)
        } catch (e: Exception) {
            AppLogger.e("TerminalSession", "write failed", e)
        }
    }

    fun sendCommand(command: String) {
        if (command.isBlank()) return
        val clean = command.trim()
        // Phase 105.2: several lines go in as one paste when the shell takes one, so
        // a tab in them is text and not a completion key.
        send(if ('\n' in clean) wrapPaste(clean) + "\r" else "$clean\r")
    }

    /** Phase 104.3: true once the shell has really ended or failed; never while starting. */
    fun isDead(): Boolean {
        val life = _lifecycle.value
        return !_alive.value && (life == TerminalLifecycle.EXITED || life == TerminalLifecycle.FAILED)
    }

    /** Phase 104.3: SIGKILL the shell (terminal menu "Kill process"). */
    fun killProcess() {
        pty?.killProcess()
    }

    /** Phase 104.3: the shell's current directory, which a new tab inherits. */
    fun currentDirectory(): String? = pty?.currentDirectory()

    /**
     * Phase 104.2 / 104.2-fix: [widthPx]/[heightPx] are the whole grid's pixel
     * extent. They are remembered for the next real grid change, but the PTY is
     * signalled only when rows or columns change. Linux raises SIGWINCH on any
     * winsize change, pixels included, so a pinch that changes only the cell size
     * made the shell redraw its line mid-edit at a stale width.
     */
    fun resize(cols: Int, rows: Int, widthPx: Int = 0, heightPx: Int = 0) {
        if (cols <= 0 || rows <= 0) return
        lastWidthPx = widthPx
        lastHeightPx = heightPx
        val gridChanged = synchronized(emulator) {
            if (cols == emulator.cols && rows == emulator.rows) {
                false
            } else {
                emulator.resize(cols, rows)
                true
            }
        }
        if (!gridChanged) return
        pty?.setWindowSize(rows, cols, widthPx, heightPx)
        publish()
    }

    @Volatile private var lastWidthPx = 0
    @Volatile private var lastHeightPx = 0

    fun stop() {
        synchronized(this) { stopLocked() }
    }

    private fun stopLocked() {
        running.set(false)
        readerJob?.cancel()
        readerJob = null
        renderJob?.cancel()
        renderJob = null
        try {
            pty?.close()
        } catch (_: Exception) {
        }
        pty = null
        _alive.value = false
        _shellReady.value = false
        if (_lifecycle.value != TerminalLifecycle.STARTING) {
            _lifecycle.value = TerminalLifecycle.EXITED
        }
    }

    private suspend fun readLoop(session: PtySession) {
        val buf = ByteArray(4096)
        try {
            while (running.get() && scope.isActive && !session.closed) {
                val n = withContext(Dispatchers.IO) { session.read(buf) }
                if (n < 0) break
                if (n == 0) {
                    val exit = session.pollExit()
                    if (exit >= 0) {
                        _exitCode.value = exit
                        break
                    }
                    continue
                }
                synchronized(emulator) { emulator.feed(buf, 0, n) }
                // Phase 19.3: mark dirty; the frame-paced RenderPump publishes
                // at ~60 fps so streaming output animates instead of appearing
                // only when the program finishes.
                renderPump.markDirty()
            }
        } catch (e: Exception) {
            if (running.get()) {
                AppLogger.e("TerminalSession", "reader stopped", e)
            }
        } finally {
            val exit = try {
                session.pollExit()
            } catch (_: Exception) {
                -1
            }
            if (exit >= 0) _exitCode.value = exit
            // A newer start() already replaced [pty]. Do not paint
            // "[process exited with 137]" (SIGKILL from the restart) onto
            // the live shell, and do not flip alive=false under it.
            val superseded = synchronized(this) { pty !== session }
            if (!superseded) {
                // Phase 104.3: the spec notice; Enter restarts the session.
                val notice = "\r\n" + SessionFacts.exitNotice(_exitCode.value) + "\r\n"
                synchronized(emulator) { emulator.feed(notice) }
                publish()
                _alive.value = false
                _shellReady.value = false
                _lifecycle.value = TerminalLifecycle.EXITED
                running.set(false)
            }
        }
    }

    /**
     * Immediate, out-of-band publish. Used for user-visible low-frequency
     * events (resize, notice, reset, start failure) and the reader's exit
     * path — the final state must always land even mid-frame.
     */
    private fun publish() {
        _snapshot.value = synchronized(emulator) { emulator.snapshot() }
    }

    fun resetEmulator() {
        synchronized(emulator) { emulator.reset() }
        publish()
    }

    fun transcriptText(): String = synchronized(emulator) { emulator.transcriptText() }

    /** Mark bootstrap failure without pretending a shell is running. */
    fun startupFailed(message: String) {
        _alive.value = false
        _shellReady.value = false
        _lifecycle.value = TerminalLifecycle.FAILED
        notice("[terminal] $message")
    }

    /** Paint a status line on the grid without going through the PTY. */
    fun notice(text: String) {
        synchronized(emulator) { emulator.feed("\r\n$text\r\n") }
        publish()
    }
}
