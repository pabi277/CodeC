package com.codeci.ide

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 105.3 — source pins: one link rule, a list of whole links, and a share that never grows. */
class SelectUrlWiringTest {

    private fun code(path: String): String =
        RepoFiles.mainSource("app/src/main/java/com/codeci/ide/$path").readText()

    private val emulator = code("ui/components/TerminalEmulatorView.kt")
    private val terminal = code("ui/screens/TerminalScreen.kt")
    private val panel = code("ui/components/OutputPanelView.kt")

    @Test
    fun `the tap the panel and the list share one link rule`() {
        assertTrue(emulator.contains("UrlScan.at("))
        assertTrue(panel.contains("UrlScan.inText("))
        assertTrue(terminal.contains("UrlScan.unique(LogicalLines.all(viewModel.snapshot.value))"))
        listOf(emulator, terminal, panel).forEach { assertFalse(it.contains("Regex(\"https?")) }
    }

    @Test
    fun `the list opens from both terminal menus`() {
        assertTrue(emulator.contains("onSelectUrl()"))
        assertTrue(terminal.contains("onSelectUrl = openUrlChoices"))
        assertTrue(terminal.substringAfter("expanded = terminalMenuOpen").contains("openUrlChoices()"))
    }

    @Test
    fun `copy and open use the whole link`() {
        val dialog = terminal.substringAfter("private fun SelectUrlDialog(").substringBefore("private fun copyText(")
        assertTrue(dialog.contains("onCopy(url)"))
        assertTrue(dialog.contains("onOpen(url)"))
        assertTrue(dialog.contains("CodecTokens.MIN_TOUCH"))
        assertTrue(dialog.contains("R.string.terminal_select_url_empty"))
    }

    @Test
    fun `share selected text sends the selection or nothing`() {
        val share = emulator.substringAfter("stringResource(R.string.terminal_share)").substringBefore("DropdownMenuItem(")
        assertTrue(share.contains("enabled = selectedText != null"))
        assertTrue(share.contains("selectedText?.let { shareTerminalText(context, it) }"))
        assertFalse("no whole-transcript fallback", share.contains("transcriptText()"))
        // The whole transcript has its own entry, under its own name.
        val transcript = terminal.substringAfter("R.string.terminal_share_transcript").substringBefore("DropdownMenuItem(")
        assertTrue(transcript.contains("shareTerminalText(context, viewModel.transcriptText())"))
    }
}
