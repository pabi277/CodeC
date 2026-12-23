package com.codeci.ide

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.codeci.ide.ui.projects.EditorLaunchState
import com.codeci.ide.ui.projects.IncomingImportBridge
import com.codeci.ide.ui.projects.ProjectManager
import com.codeci.ide.ui.settings.SettingsManager
import com.codeci.ide.ui.theme.MyApplicationTheme
import com.codeci.ide.ui.utils.AppLogger
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Owner, 2026-12-23: a ZIP opened with CodeC must land in its own project, not
 * in the one that was open before. Drives the real [MainApp] - its NavHost, the
 * editor screen and its view model - in each state the app can be in when the
 * ZIP arrives.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenWithZipTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        IncomingImportBridge.clear()
        AppLogger.clear()
        runBlocking {
            SettingsManager(context).setFirstLaunchComplete(true)
            SettingsManager(context).setSetupFlowComplete(true)
        }
        val before = ProjectManager(context).createProject("before", includeStarter = false).getOrThrow()
        File(before.root, "old.c").writeText("int main(void) { return 0; }\n")
        compose.mainClock.autoAdvance = false
    }

    /** What MainActivity does with the shared ZIP before MainApp sees it. */
    private fun shareZip(name: String, vararg entries: Pair<String, String>) {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((entry, text) in entries) {
                zip.putNextEntry(ZipEntry(entry))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        val import = IncomingImportBridge.importZipFrom(ProjectManager(context).projectsRoot(), "$name.zip") {
            ByteArrayInputStream(bytes.toByteArray())
        }
        IncomingImportBridge.offer(import!!)
    }

    private fun shareReport(name: String) =
        shareZip(name, "findings.json" to "{}", "report.html" to "<h1>hi</h1>\n")

    private fun startApp() = compose.setContent { MyApplicationTheme { MainApp() } }

    private fun opened() = EditorLaunchState.load(context)?.let { "${it.projectName}/${it.fileName}" }

    private fun frames(count: Int) = repeat(count) {
        try {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        } catch (e: IllegalThreadStateException) {
            // sora's known analyser race; see EditorLaunchMeasureReproTest.
            if (e.stackTrace.none { it.methodName == "rerun" }) throw e
        }
        Thread.sleep(10)
    }

    private fun assertLandsIn(expected: String) {
        val end = System.currentTimeMillis() + 20_000
        while (opened() != expected && System.currentTimeMillis() < end) frames(5)
        frames(60) // Nothing may take the user somewhere else afterwards.
        val log = AppLogger.logs.value.filter { "Navigat" in it || "mport" in it }.takeLast(8)
        assertEquals("error: landed in the wrong place, log=$log", expected, opened())
        assertEquals(null, IncomingImportBridge.state.value)
        assertShown(expected.substringAfter('/'))
        assertEquals("error: the old project is still shown", 0, nodes("old.c"))
    }

    private fun nodes(text: String) =
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes(atLeastOneRootRequired = false).size

    private fun assertShown(text: String) = assertTrue("error: '$text' is not on screen", nodes(text) > 0)

    @Test
    fun `app closed, nothing opened before`() {
        shareReport("one")
        startApp()
        assertLandsIn("one/report.html")
    }

    @Test
    fun `app closed, another project was open a moment ago`() {
        EditorLaunchState.save(context, "before", "old.c")
        shareReport("two")
        startApp()
        assertLandsIn("two/report.html")
    }

    @Test
    fun `app already open on another project, then a second zip`() {
        EditorLaunchState.save(context, "before", "old.c")
        startApp()
        frames(100)
        shareReport("three")
        assertLandsIn("three/report.html")
        shareReport("four")
        assertLandsIn("four/report.html")
    }

    @Test
    fun `a report of several megabytes on one line`() {
        EditorLaunchState.save(context, "before", "old.c")
        shareZip("heavy", "report.html" to "<img src=\"data:image/png;base64," + "aB3+/9".repeat(1_000_000) + "\">\n")
        startApp()
        assertLandsIn("heavy/report.html")
    }

    @Test
    fun `a main file that is not text still opens its project`() {
        EditorLaunchState.save(context, "before", "old.c")
        startApp()
        frames(100)
        shareZip("mixed", "main.c" to "\u0000\u0001", "notes.txt" to "hello\n")
        assertLandsIn("mixed/notes.txt")
    }

    @Test
    fun `a zip of pictures still opens its project`() {
        EditorLaunchState.save(context, "before", "old.c")
        startApp()
        frames(100)
        shareZip("holiday-pictures", "beach.png" to "\u0000")
        frames(200)
        assertShown("holiday-pictures")
        assertEquals("error: the old project is still shown", 0, nodes("old.c"))
    }
}
