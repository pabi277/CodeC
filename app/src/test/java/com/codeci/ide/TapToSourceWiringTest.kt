package com.codeci.ide

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 105.1 — source pins: both surfaces really use the pure finder, and there is one way to open a file. */
class TapToSourceWiringTest {

    private fun code(path: String): String =
        RepoFiles.mainSource("app/src/main/java/com/codeci/ide/$path").readText()

    private val panel = code("ui/components/OutputPanelView.kt")
    private val emulator = code("ui/components/TerminalEmulatorView.kt")
    private val terminal = code("ui/screens/TerminalScreen.kt")
    private val editor = code("ui/screens/EditorScreen.kt")
    private val editorVm = code("ui/viewmodels/EditorViewModel.kt")
    private val main = code("MainActivity.kt")

    @Test
    fun `the output panel finds locations with the shared finder`() {
        assertTrue(panel.contains("DiagnosticSpan.find("))
        assertTrue(panel.contains("DiagnosticSpan.candidates("))
        assertTrue(editor.contains("onSourceTap = { viewModel.openSource(context, it) }"))
        assertTrue(editor.contains("sourceTargetFor = { viewModel.sourceTargetFor(context, it) }"))
    }

    @Test
    fun `a terminal tap tries a link then a location then the keyboard`() {
        val tap = emulator.substringAfter("onTap = { pos ->").substringBefore("onLongPress = { pos ->")
        val link = tap.indexOf("onUrlClick(url)")
        val source = tap.indexOf("openSourceAt(")
        val keyboard = tap.indexOf("showIme()")
        assertTrue(link in 0 until source && source < keyboard)
        // A program that owns the mouse gets the tap before any of this.
        assertTrue(tap.indexOf("MouseEncoding.press(") in 0 until link)
        assertTrue(emulator.contains("DiagnosticSpan.candidates("))
        assertTrue(terminal.contains("viewModel.sourceTargetFor(spans)"))
    }

    @Test
    fun `the terminal hands the location to the editor that is already open`() {
        assertTrue(main.contains("EditorJump.request(target)"))
        assertTrue(main.contains("navController.showEditor()"))
        assertTrue(editor.contains("EditorJump.consume(target)"))
        // Effects run in declaration order: the tapped file must open last.
        assertTrue(editor.indexOf("EditorRouteOpen.") in 0 until editor.indexOf("EditorJump.pending"))
    }

    @Test
    fun `a tapped location opens through the one file-open path`() {
        val open = editorVm.substringAfter("fun openSource(").substringBefore("\n    /**")
        assertTrue(open.contains("openFile(appContext, target.project, target.path)"))
        assertTrue(open.contains("DiagnosticSpan.caretOffset("))
        assertFalse("no second reader", open.contains("readText("))
    }

    @Test
    fun `a diagnostic whose file is missing leaves everything alone`() {
        assertTrue(editorVm.contains("if (!OutputDiagnosticTarget.opensSomething(root, diagnostic.file)) return false"))
        assertTrue(editor.contains("if (viewModel.jumpToOutputDiagnostic(context, it)) {"))
    }
}
