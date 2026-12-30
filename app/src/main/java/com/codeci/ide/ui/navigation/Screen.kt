package com.codeci.ide.ui.navigation

import android.net.Uri
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesomeMosaic
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Chat
import androidx.compose.ui.graphics.vector.ImageVector
import com.codeci.ide.ui.support.ExitSurvey

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    // Phase 46.2 — one destination, three modes: the nullable `single=1` flag
    // turns an editor route into a SINGLE_FILE peek (one file, real path in
    // the status bar, no project chrome). Absent → PROJECT, exactly as every
    // pre-46 route built.
    // Phase 73.7 — `panel=repository` selects the side panel's Repository
    // slot on entry (the hub ⋮'s "Source Control" lands there). Absent →
    // the default slot, exactly as every pre-73.7 route built.
    object Editor : Screen(
        "editor?projectName={projectName}&fileName={fileName}&single={single}&panel={panel}",
        "Editor",
        Icons.Default.Create
    ) {
        fun createRoute(
            fileName: String? = null,
            projectName: String? = null,
            single: Boolean = false,
            panel: String? = null
        ): String {
            val args = buildList {
                projectName?.takeIf { it.isNotBlank() }?.let { add("projectName=${Uri.encode(it)}") }
                fileName?.takeIf { it.isNotBlank() }?.let { add("fileName=${Uri.encode(it)}") }
                if (single) add("single=1")
                panel?.takeIf { it.isNotBlank() }?.let { add("panel=${Uri.encode(it)}") }
            }
            return if (args.isEmpty()) "editor" else "editor?${args.joinToString("&")}"
        }
    }
    object Preview : Screen(
        "preview?projectName={projectName}&fileName={fileName}&url={url}",
        "Preview",
        Icons.Default.Visibility
    ) {
        /**
         * Phase 14 — [url] loads a live server URL directly (server projects);
         * otherwise [fileName] resolves a project file for the static preview.
         */
        fun createRoute(fileName: String? = null, projectName: String? = null, url: String? = null): String {
            val args = buildList {
                projectName?.takeIf { it.isNotBlank() }?.let { add("projectName=${Uri.encode(it)}") }
                fileName?.takeIf { it.isNotBlank() }?.let { add("fileName=${Uri.encode(it)}") }
                url?.takeIf { it.isNotBlank() }?.let { add("url=${Uri.encode(it)}") }
            }
            return if (args.isEmpty()) "preview" else "preview?${args.joinToString("&")}"
        }
    }
    // Phase 107.1 — the Python GUI display: the RFB port comes from the
    // activity-scoped run, never from the route (a route argument is replayed
    // on rebuild; the run is not). The name is the title only.
    object Gui : Screen("gui?name={name}", "GUI", Icons.Default.Visibility) {
        fun createRoute(name: String? = null): String =
            if (name.isNullOrBlank()) "gui" else "gui?name=${Uri.encode(name)}"
    }
    // Mockup-exact label: the bar shows "Terminal" (not the old "Term").
    object Terminal : Screen("terminal?cmd={cmd}&nonce={nonce}", "Terminal", Icons.Default.Terminal) {
        fun createRoute(cmd: String? = null): String {
            val nonce = System.currentTimeMillis().toString()
            return if (cmd.isNullOrEmpty()) {
                "terminal?nonce=$nonce"
            } else {
                "terminal?cmd=${Uri.encode(cmd)}&nonce=$nonce"
            }
        }
    }
    // Phase 15 — the Files screen became the Projects Hub (Spck-style); the
    // route keeps its historical name so deep links and saved state survive.
    // Phase 47.1 — `openSheet=1` is the editor drawer's `+ New project…`
    // hand-off: the hub opens with its `+` sheet already up. Absent on the
    // plain tab route, so a normal tab tap opens nothing.
    object FileManager : Screen(
        "file_manager?openSheet={openSheet}",
        "Projects",
        Icons.Default.Folder
    ) {
        fun createRoute(openAddSheet: Boolean = false): String =
            if (openAddSheet) "file_manager?openSheet=1" else "file_manager"
    }
    object Templates : Screen("templates", "Templates", Icons.Default.AutoAwesomeMosaic)
    object Modules : Screen("modules", "Packages", Icons.Default.Download)
    object Settings : Screen("settings", "Settings", Icons.Default.Settings)
    object Logs : Screen("logs", "Logs", Icons.Default.Settings)

    /**
     * Phase 41 follow-up — feedback got its own screen (owner request after
     * device round 1). [rating] is the exit survey's star count (0 = opened
     * from Settings); it rides the report's info line, never a server.
     * Phase 42.3 — `crash=1` is the crash overlay's [Send a report]
     * hand-off: the screen pre-ticks both attachments (PART_42_3 §2).
     */
    object Feedback : Screen(
        "feedback?rating={rating}&crash={crash}",
        "Feedback",
        Icons.Default.Chat
    ) {
        fun createRoute(rating: Int = 0, reportCrash: Boolean = false): String {
            val base =
                if (rating in 1..ExitSurvey.MAX_STARS) "feedback?rating=$rating" else "feedback"
            return if (reportCrash) base + (if (base.contains('?')) "&" else "?") + "crash=1" else base
        }
    }
}
