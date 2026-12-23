package com.codeci.ide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 105.2 — source pins: the actions go through the terminal's ViewModel, and opening a project types nothing. */
class SendToTerminalWiringTest {

    private fun code(path: String): String =
        RepoFiles.mainSource("app/src/main/java/com/codeci/ide/$path").readText()

    private val editor = code("ui/screens/EditorScreen.kt")
    private val vm = code("ui/viewmodels/TerminalViewModel.kt")
    private val session = code("ui/terminal/TerminalSession.kt")
    private val main = code("MainActivity.kt")

    @Test
    fun `both actions sit in the editor menu and use the policy`() {
        val menu = editor.substringAfter("R.string.send_path_to_terminal").substringBefore("46.2 device round")
        assertTrue(menu.contains("SendToTerminal.path(viewModel.saveAndAbsolutePath(context))"))
        assertTrue(menu.contains("SendToTerminal.selection("))
        assertTrue(menu.contains("enabled = !codeText.selection.collapsed"))
        assertFalse("the editor must not reach the PTY", editor.contains("PtySession"))
    }

    @Test
    fun `the text travels through the terminal ViewModel and not the route`() {
        val send = main.substringAfter("onSendToTerminal = { input ->").substringBefore("onOpenPreview")
        assertTrue(send.contains("terminalViewModel.sendFromEditor(input)"))
        assertTrue(send.contains("Screen.Terminal.createRoute(null)"))
    }

    @Test
    fun `a path is inserted without Enter and waits for the prompt`() {
        val insert = vm.substringAfter("private fun insertAtPrompt(").substringBefore("\n    /**")
        assertTrue(insert.contains("item.session.shellReady.value"))
        assertTrue(insert.contains("pendingInsert += text"))
        assertFalse(insert.contains("sendCommand("))
        assertTrue(vm.contains("pendingInsert.also { pendingInsert = \"\" }"))
    }

    @Test
    fun `opening a project never types into a running tab`() {
        val body = vm.substringAfter("fun setProjectCwd(").substringBefore("\n    /**")
        assertTrue(body.contains("nextDirectory.projectOpened(project.path)"))
        assertTrue("the first shell still starts in the background", body.contains("ensureStarted()"))
        assertFalse(body.contains("sendCommand("))
        assertFalse(body.contains(".send("))
    }

    @Test
    fun `every way a session is created asks for the folder once`() {
        // The "+" button, the very first shell, the replacement of a closed last
        // tab, and the shell after the tools were installed.
        assertEquals(4, Regex("""nextDirectory\.take\(""").findAll(vm).count())
    }

    @Test
    fun `several lines go in as one paste`() {
        assertTrue(session.contains("if ('\\n' in clean) wrapPaste(clean) + \"\\r\" else \"\$clean\\r\""))
    }
}
