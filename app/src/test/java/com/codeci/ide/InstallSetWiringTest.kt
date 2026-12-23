package com.codeci.ide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 106.2: the UI sends what the policy wrote, and only two things start a probe. */
class InstallSetWiringTest {
    private val base = "app/src/main/java/com/codeci/ide/ui"
    private fun raw(path: String) = RepoFiles.mainSource("$base/$path").readText()
    private fun code(path: String) = RepoFiles.codeOnly(raw(path))

    private val screen get() = code("screens/ModulesScreen.kt")
    private val vm get() = code("viewmodels/PackagesViewModel.kt")

    @Test
    fun `the screen writes no package command of its own`() {
        val text = raw("screens/ModulesScreen.kt")
        // The one mention is the hint inside the custom command field.
        assertEquals(1, Regex("\"[^\"\\n]*pkg (install|uninstall)").findAll(text).count())
        assertTrue(text.contains("placeholder = { Text(\"e.g. pkg install -y git, cc main.c\") }"))
        assertTrue(screen.contains("val command = packagesViewModel.startInstall(item, installStartedAtSec)"))
        assertTrue(screen.contains("InstallSets.removeCommand(item.roots)"))
    }

    @Test
    fun `the tick is drawn for a verified card and for nothing else`() {
        val s = screen
        assertEquals(1, Regex("Icons\\.Default\\.CheckCircle").findAll(s).count())
        val badge = s.substringBefore("Icons.Default.CheckCircle")
        assertTrue(badge.substringAfterLast("Crossfade(").contains("if (shown == CardFace.VERIFIED) {"))
        assertFalse("the old one-file guess is gone", s.contains("checkIsInstalled"))
    }

    @Test
    fun `probes run after an install and on refresh, never when the screen opens`() {
        val v = vm
        assertEquals("the function, the refresh and the finished install", 3, Regex("\\bprobe\\(").findAll(v).count())
        val open = v.substringAfter("fun open()").substringBefore("fun refresh()")
        assertFalse(open.contains("probe("))
        assertTrue(v.substringAfter("fun refresh()").substringBefore("fun startInstall(").contains("probe("))
        assertTrue(v.substringAfter("fun observe(").substringBefore("suspend fun readFacts(").contains("probe("))
    }

    @Test
    fun `a probe runs in the prefix shell and not in the user's session`() {
        val v = vm
        assertTrue(v.contains("ShellBootstrap(app).prepare()"))
        assertTrue(v.contains("ExecutionRunner(shell.shell, shell.env)"))
        assertFalse(v.contains("sendCommand"))
        assertTrue(raw("viewmodels/PackagesViewModel.kt").contains("</dev/null"))
    }

    @Test
    fun `an install outlives the screen that started it`() {
        assertTrue(screen.contains("viewModel(viewModelStoreOwner = activity)"))
    }

    @Test
    fun `preparing a shell does not rewrite a script that is running`() {
        assertTrue(code("terminal/ShellEnvironment.kt").contains("if (!unchanged) file.writeText(body)"))
    }
}
