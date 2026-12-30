package com.codeci.ide.ui.gui

import java.io.File

/**
 * Phase 107.2 — the GUI offer the editor shows for one script.
 *
 * Built where RUN ▶ had already decided how to run the file (the registry's
 * plan), so confirming the offer starts exactly the run that was about to
 * happen — only with a display behind it.
 */
data class GuiOffer(
    /** The source path as the run knows it (project-relative or absolute). */
    val path: String,
    val displayName: String,
    /** The module names that triggered the offer ("tkinter", "turtle"). */
    val names: List<String>,
    val workDir: String,
    val runCommand: String,
    /** The Phase 33 run target, replayed when the user declines GUI mode. */
    val target: String?,
)

/**
 * The two facts behind the offer, read from the userland prefix: the display
 * server's binary, and `_tkinter` under the Python lib's `lib-dynload` (the
 * subpackage that carries tkinter, turtle and IDLE). Two directory listings,
 * never a walk — this runs on the RUN ▶ tap.
 */
object GuiReadinessProbe {
    fun check(prefix: File): GuiReadiness {
        val xvnc = File(File(prefix, "bin"), GuiLaunchPolicy.XVNC_BINARY).exists()
        val pythonLib = File(prefix, "lib").listFiles { f -> f.name.startsWith("python3.") }?.firstOrNull()
        val tk = pythonLib?.let { lib ->
            File(lib, "lib-dynload").listFiles { f -> f.name.startsWith("_tkinter") }?.isNotEmpty() == true
        } ?: false
        return GuiAvailability.check(xvncInstalled = xvnc, tkInstalled = tk)
    }
}
