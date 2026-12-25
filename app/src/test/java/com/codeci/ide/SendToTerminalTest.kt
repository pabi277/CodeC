package com.codeci.ide

import com.codeci.ide.ui.terminal.NextSessionDirectory
import com.codeci.ide.ui.terminal.SendToTerminal
import com.codeci.ide.ui.terminal.TerminalInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Phase 105.2 — what the editor's send actions put in the terminal, and where new tabs start. */
class SendToTerminalTest {

    @Test
    fun `a path is quoted and waits at the prompt`() {
        assertEquals(
            TerminalInput("'/data/projects/My App/main.py' ", run = false),
            SendToTerminal.path("/data/projects/My App/main.py")
        )
        val tricky = SendToTerminal.path("/p/it's \$(rm -rf x).py")!!.text
        assertEquals("'/p/it'\\''s \$(rm -rf x).py' ", tricky)
    }

    @Test
    fun `without a real path nothing is sent`() {
        assertNull(SendToTerminal.path(null))
        assertNull(SendToTerminal.path(""))
        assertNull(SendToTerminal.path("main.py"))
    }

    @Test
    fun `the selection runs as it stands`() {
        val text = "# build\ngcc main.c -o \"my app\" && ./app\nrest"
        val start = text.indexOf("gcc")
        val end = text.indexOf("\nrest")
        assertEquals(
            TerminalInput("gcc main.c -o \"my app\" && ./app", run = true),
            SendToTerminal.selection(text, start, end)
        )
        // Dragged from right to left, the selection is the same text.
        assertEquals(SendToTerminal.selection(text, start, end), SendToTerminal.selection(text, end, start))
    }

    @Test
    fun `several lines stay several lines`() {
        assertEquals("for i in 1 2; do\n\techo \$i\ndone", SendToTerminal.selection("for i in 1 2; do\r\n\techo \$i\r\ndone\r\n", 0, 36)?.text)
    }

    @Test
    fun `an empty or blank selection does nothing and is not the whole file`() {
        assertNull(SendToTerminal.selection("rm -rf /", 3, 3))
        assertNull(SendToTerminal.selection("a \n\t b", 1, 5))
        assertNull(SendToTerminal.selection("abc", 90, 99))
    }

    @Test
    fun `control keys hidden in a file are not pressed`() {
        assertEquals("echo [201~hi", SendToTerminal.selection("echo \u001b[201~hi\u0003", 0, 14)?.text)
    }

    @Test
    fun `the first tab after a project was opened starts there and later ones follow the last tab`() {
        val next = NextSessionDirectory()
        assertNull("no project yet", next.take(inherited = null))
        next.projectOpened("/p/app")
        assertEquals("/p/app", next.take(inherited = "/tmp"))
        assertEquals("/p/app/src", next.take(inherited = "/p/app/src"))
        assertEquals("nothing to follow: still the open project", "/p/app", next.take(inherited = null))
    }

    @Test
    fun `reopening the same project asks for nothing new but another project does`() {
        val next = NextSessionDirectory()
        next.projectOpened("/p/app")
        next.take(inherited = null)
        next.projectOpened("/p/app")
        assertEquals("/tmp", next.take(inherited = "/tmp"))
        next.projectOpened("/p/other")
        assertEquals("/p/other", next.take(inherited = "/tmp"))
    }
}
