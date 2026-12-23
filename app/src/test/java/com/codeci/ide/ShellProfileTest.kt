package com.codeci.ide

import com.codeci.ide.ui.terminal.ShellEnvironment
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The login profile, run for real in the host's bash: which folder a tab opens
 * in, and which prompt each shell is given.
 */
class ShellProfileTest {

    private val dir: File = File.createTempFile("profile", "").let {
        it.delete()
        File(it.path).canonicalFile
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    /** Sources the profile from `/` and returns what [then] prints ([dir] as `@`). */
    private fun sourced(then: String, vararg env: Pair<String, String>): String {
        val projects = File(dir, "projects").apply { mkdirs() }
        File(dir, "start").mkdirs()
        val profile = File(dir, "profile").apply {
            writeText(ShellEnvironment.profileScript(File(dir, "usr"), File(dir, "home"), projects))
        }
        val process = ProcessBuilder(
            "bash", "--noprofile", "--norc", "-c",
            "cd /; . '${profile.path}' >/dev/null 2>&1; $then",
        )
        val environment = process.environment()
        environment.keys.removeAll { it.startsWith("CODEC_") || it == "KSH_VERSION" }
        environment["CODEC_MOTD_SHOWN"] = "1"
        for ((k, v) in env) environment[k] = v.replace("@", dir.path)
        return process.start().inputStream.bufferedReader().readText().replace(dir.path, "@").trim('\n')
    }

    @Test
    fun `a tab opens in the projects folder`() {
        assertEquals("@/projects", sourced("pwd"))
    }

    @Test
    fun `a new tab opens in the folder the app asked for`() {
        assertEquals("@/start", sourced("pwd", "CODEC_START_DIR" to "@/start"))
    }

    @Test
    fun `a folder that is gone falls back to the projects folder`() {
        assertEquals("@/projects", sourced("pwd", "CODEC_START_DIR" to "@/gone"))
    }

    @Test
    fun `reading the profile again does not move the shell`() {
        // Android's sh reads it twice for one tab: the launcher, then ENV.
        assertEquals("@/start", sourced("cd '@/start'; . '@/profile' >/dev/null; pwd".replace("@", dir.path)))
    }

    @Test
    fun `bash is told that the ready marker takes no columns`() {
        val prompt = sourced("printf %s \"\$PS1\"")
        assertEquals("\\[\$(printf \"\\033]1337;CodeCShellReady\\007\")\\]codec \$ ", prompt)
    }

    @Test
    fun `no other shell is given bash's brackets, which it would print`() {
        val profile = ShellEnvironment.profileScript(File("/p"), File("/h"), File("/j"))
        assertTrue(profile.contains("if [ -n \"\$BASH_VERSION\" ]; then\n  export PS1='\\["))
        val others = profile.substringAfter("elif [ -n \"\$KSH_VERSION\" ]").substringBefore("mkdir -p")
        assertTrue(others.contains("CodeCShellReady"))
        assertFalse(others.contains("\\["))
    }
}
