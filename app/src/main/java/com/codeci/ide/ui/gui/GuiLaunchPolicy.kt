package com.codeci.ide.ui.gui

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Phase 107.2 — how CodeC starts a display for a script, decided as data.
 *
 * Route A (research §5): a real Xvnc listens on loopback, the script runs
 * with `DISPLAY=:n` against it, the in-app viewer (107.1) shows its screen.
 * This object writes the **arguments** of that server and the environment the
 * script gets; [com.codeci.ide.ui.viewmodels.GuiRunViewModel] only launches
 * them. Three rules are pinned by `GuiLifecycleTest`:
 *
 * - **Loopback only.** `-localhost`, `-nolisten tcp`, and an RFB port tied
 *   to the display number — never an interface, never a password prompt
 *   (`-securitytypes None`: the server is unreachable from off the phone).
 * - **Touch-sized pixels.** The framebuffer is the phone's screen divided by
 *   [FRAMEBUFFER_SCALE] (clamped), so a Tk widget drawn for a 96-dpi desktop
 *   lands about 1.5× larger under a finger; `-dpi` is kept at
 *   [DEFAULT_DPI] so Tk's point-based text follows the same idea. K13 tunes
 *   these two numbers on a real device.
 * - **A free display.** The first unused `/tmp/.X11-unix/X<n>` (or
 *   `.X<n>-lock`) from 1 upward; two GUI runs never share a socket.
 */
data class GuiLaunchPlan(
    val displayNumber: Int,
    val rfbPort: Int,
    val width: Int,
    val height: Int,
    val serverArgs: List<String>,
    /** The script's environment: the prepared shell env plus `DISPLAY`. */
    val clientEnv: Map<String, String>,
)

object GuiLaunchPolicy {

    const val XVNC_BINARY = "Xvnc"

    /** Tk points per inch the server reports. 120 = 1.25 × the desktop's 96. */
    const val DEFAULT_DPI = 120

    /** Screen pixels per framebuffer pixel the first move aims for. */
    const val FRAMEBUFFER_SCALE = 1.5f

    const val MIN_EDGE = 320
    const val MAX_WIDTH = 1024
    const val MAX_HEIGHT = 1600

    /** The framebuffer size for a view: the view divided by the scale, clamped, aspect kept. */
    fun geometryFor(viewWidthPx: Int, viewHeightPx: Int): Pair<Int, Int> {
        if (viewWidthPx <= 0 || viewHeightPx <= 0) return 720 to 1280
        val w = (viewWidthPx / FRAMEBUFFER_SCALE).roundToInt()
        val h = (viewHeightPx / FRAMEBUFFER_SCALE).roundToInt()
        // Grow to the floor if the screen is tiny, otherwise shrink to the ceiling;
        // never both — a view that needs both has an aspect no phone has.
        val shrink = min(MAX_WIDTH.toFloat() / w, MAX_HEIGHT.toFloat() / h).coerceAtMost(1f)
        val grow = max(MIN_EDGE.toFloat() / w, MIN_EDGE.toFloat() / h).coerceAtLeast(1f)
        val factor = if (grow > 1f) grow else shrink
        return (w * factor).roundToInt() to (h * factor).roundToInt()
    }

    fun displayArgs(displayNumber: Int): List<String> = listOf(":$displayNumber")

    /**
     * Xvnc's command line after the binary. Public TigerVNC options; the
     * package itself is K13's to publish, and these are the flags every
     * TigerVNC release accepts.
     */
    fun serverArgs(displayNumber: Int, width: Int, height: Int, dpi: Int = DEFAULT_DPI): List<String> =
        listOf(
            ":$displayNumber",
            "-localhost",
            "-nolisten", "tcp",
            "-securitytypes", "None",
            "-ac",
            "-depth", "24",
            "-dpi", dpi.toString(),
            "-geometry", "${width}x$height",
            "-rfbport", RfbBindPolicy.rfbPortForDisplay(displayNumber).toString(),
        )

    /** The script's environment: [baseEnv] plus `DISPLAY=:n`. */
    fun clientEnv(baseEnv: Map<String, String>, displayNumber: Int): Map<String, String> =
        baseEnv + ("DISPLAY" to ":$displayNumber")

    fun plan(
        displayNumber: Int,
        viewWidthPx: Int,
        viewHeightPx: Int,
        baseEnv: Map<String, String>,
        dpi: Int = DEFAULT_DPI,
    ): GuiLaunchPlan {
        val (w, h) = geometryFor(viewWidthPx, viewHeightPx)
        return GuiLaunchPlan(
            displayNumber = displayNumber,
            rfbPort = RfbBindPolicy.rfbPortForDisplay(displayNumber),
            width = w,
            height = h,
            serverArgs = serverArgs(displayNumber, w, h, dpi),
            clientEnv = clientEnv(baseEnv, displayNumber),
        )
    }
}

/** Picks the first display number with no socket and no lock file in the userland's /tmp. */
object GuiDisplayNumber {
    const val FIRST = 1
    const val LAST = 99

    /**
     * @param existingNames entries of the tmp dir, any of `.X11-unix/X<n>` or
     *   `.X<n>-lock` form (either basename works).
     */
    fun firstFree(existingNames: Collection<String>): Int {
        val used = existingNames.mapNotNull(::number).toSet()
        for (n in FIRST..LAST) if (n !in used) return n
        return FIRST
    }

    private val xSocket = Regex("""^X(\d+)$""")
    private val xLock = Regex("""^\.X(\d+)-lock$""")

    fun number(name: String): Int? {
        xSocket.matchEntire(name)?.let { return it.groupValues[1].toInt() }
        xLock.matchEntire(name)?.let { return it.groupValues[1].toInt() }
        return null
    }
}

/**
 * Phase 107.2 — "is the display server up yet?" as a pure loop: the probe and
 * the sleeper are injected, so the host test waits on a fake clock.
 */
object GuiServerWait {
    const val DEFAULT_TIMEOUT_MS = 8_000L
    const val POLL_MS = 100L

    fun awaitPort(
        port: Int,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        isReady: (Int) -> Boolean,
        sleep: (Long) -> Unit,
        clock: () -> Long = System::nanoTime,
    ): Boolean {
        val deadline = clock() + timeoutMs * 1_000_000L
        while (true) {
            if (runCatching { isReady(port) }.getOrDefault(false)) return true
            if (clock() >= deadline) return false
            sleep(POLL_MS)
        }
    }

    /** The real probe: a loopback TCP connect that is closed at once. */
    fun portIsOpen(port: Int): Boolean {
        runCatching { RfbSocketTransport.connect(RfbEndpoint(RfbBindPolicy.LOOPBACK_HOST, port), 500) }
            .getOrNull()?.let { it.close(); return true }
        return false
    }
}

/** What RUN ▶ needs before it can offer GUI mode — decided from two file facts. */
enum class GuiReadiness { READY, NEEDS_XVNC, NEEDS_TKINTER }

object GuiAvailability {
    fun check(xvncInstalled: Boolean, tkInstalled: Boolean): GuiReadiness = when {
        !xvncInstalled -> GuiReadiness.NEEDS_XVNC
        !tkInstalled -> GuiReadiness.NEEDS_TKINTER
        else -> GuiReadiness.READY
    }
}

/**
 * Phase 107.2 — ask once per file, then remember (the no-nag law).
 *
 * The GUI offer is a prompt, never a silent switch (PART_107_2); a user who
 * answered for a file is not asked again for it in this editor session.
 */
object GuiOfferPolicy {
    fun shouldAsk(remembered: Map<String, Boolean>, path: String): Boolean = !remembered.containsKey(path)

    fun remember(remembered: Map<String, Boolean>, path: String, useGui: Boolean): Map<String, Boolean> =
        remembered + (path to useGui)
}

/** Phase 107.3 — the soft keyboard's state on the display. Manual wins; remote focus is unknown. */
data class GuiKeyboardState(
    val shown: Boolean = false,
    /** The user toggled the keyboard: their choice outranks any hint until the run ends. */
    val manualOverride: Boolean = false,
)

object GuiKeyboardPolicy {

    /**
     * RFB carries no focus notification, so "an Entry has focus" is a hint
     * the protocol cannot give today (`textFocused == null`). When a K13
     * hook can supply it, the hint applies only while the user has not
     * overridden the keyboard by hand.
     */
    fun onRemoteHint(state: GuiKeyboardState, textFocused: Boolean?): GuiKeyboardState = when {
        textFocused == null || state.manualOverride -> state
        else -> state.copy(shown = textFocused)
    }

    fun onToggle(state: GuiKeyboardState): GuiKeyboardState =
        state.copy(shown = !state.shown, manualOverride = true)

    /** The run ended: the keyboard goes away and the override is forgotten. */
    fun onRunEnded(state: GuiKeyboardState): GuiKeyboardState = GuiKeyboardState()
}
