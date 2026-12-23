package com.codeci.ide.ui.terminal

/**
 * Phase 105.2 — text the editor hands to the terminal. [run] presses Enter
 * after it; without it the text waits at the prompt for the user.
 */
data class TerminalInput(val text: String, val run: Boolean)

/**
 * Phase 105.2 — the editor's two send actions, as one policy so their quoting
 * cannot drift apart. Pure: the ViewModel only delivers the answer.
 */
object SendToTerminal {

    /**
     * The open file's path, quoted for the shell and left at the prompt. Enter
     * is the user's: a bare path is not a command, and running one is either
     * "Permission denied" or a script nobody asked to start. The space after it
     * is ready for the next word, so `ls ` + path + Enter lists the file.
     */
    fun path(absolutePath: String?): TerminalInput? =
        absolutePath?.takeIf { it.startsWith('/') }
            ?.let { TerminalInput(TerminalHandoff.shellEscape(it) + " ", run = false) }

    /**
     * The selected text as a command, run as it stands: it is the user's own
     * command line, so nothing in it is quoted. Null when nothing is selected —
     * there is no "whole file" fallback. Control characters are dropped, because
     * an escape sequence inside a file must not reach the terminal as a key.
     */
    fun selection(text: String, start: Int, end: Int): TerminalInput? {
        val from = minOf(start, end).coerceIn(0, text.length)
        val to = maxOf(start, end).coerceIn(0, text.length)
        val command = text.substring(from, to)
            .replace("\r\n", "\n")
            .filter { it == '\n' || it == '\t' || !it.isISOControl() }
            .trim()
        return if (command.isEmpty()) null else TerminalInput(command, run = true)
    }
}

/**
 * Phase 105.2 — which folder the next session starts in.
 *
 * Opening a project never types into a running tab: a `cd` there would land in
 * whatever the user has running. Instead the first tab opened after it starts in
 * the project; the tabs after that follow the previous tab (Phase 104.3). A tab
 * with no previous one to follow starts in the open project too.
 */
class NextSessionDirectory {

    private var project: String? = null
    private var fresh = false

    @Synchronized
    fun projectOpened(directory: String) {
        // Opening the same project again (every return to the editor's route)
        // is not a new wish.
        if (directory == project) return
        project = directory
        fresh = true
    }

    /** The folder for a new session; [inherited] is the previous tab's, if any. */
    @Synchronized
    fun take(inherited: String?): String? {
        val next = if (fresh) project else inherited ?: project
        fresh = false
        return next
    }
}
