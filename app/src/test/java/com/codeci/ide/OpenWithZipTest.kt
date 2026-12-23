package com.codeci.ide

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.codeci.ide.ui.projects.EditorLaunchState
import com.codeci.ide.ui.projects.IncomingImportBridge
import com.codeci.ide.ui.projects.ProjectManager
import com.codeci.ide.ui.settings.SettingsManager
import com.codeci.ide.ui.utils.AppLogger
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * Owner, 2026-12-23: a ZIP opened with CodeC must land in its own project, not
 * in the one that was open before. Drives the real [MainActivity] in each state
 * the app can be in when the ZIP arrives.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenWithZipTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var running: ActivityController<MainActivity>? = null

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
    }

    @After
    fun tearDown() {
        runCatching { running?.pause()?.stop()?.destroy() }
    }

    private fun zipIntent(name: String): Intent {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((entry, text) in listOf("findings.json" to "{}", "report.html" to "<h1>hi</h1>\n")) {
                zip.putNextEntry(ZipEntry(entry))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        val uri = Uri.parse("content://files/$name.zip")
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes.toByteArray()))
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/zip")
            .setClass(context, MainActivity::class.java)
    }

    private fun launcher() = Intent(Intent.ACTION_MAIN).setClass(context, MainActivity::class.java)

    private fun opened() = EditorLaunchState.load(context)?.let { "${it.projectName}/${it.fileName}" }

    private fun idle(millis: Long) {
        val end = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < end) {
            try {
                shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
            } catch (e: IllegalThreadStateException) {
                // sora's known analyser race; see EditorLaunchMeasureReproTest.
                if (e.stackTrace.none { it.methodName == "rerun" }) throw e
            }
            Thread.sleep(10)
        }
    }

    private fun assertLandsIn(expected: String) {
        val end = System.currentTimeMillis() + 30_000
        while (opened() != expected && System.currentTimeMillis() < end) idle(100)
        idle(1_500) // Nothing may take the user somewhere else afterwards.
        val log = AppLogger.logs.value.filter { "Navigat" in it || "mport" in it }.takeLast(12)
        assertEquals("log: $log", expected, opened())
        assertEquals("log: $log", null, IncomingImportBridge.state.value)
    }

    @Test
    fun `app closed, nothing opened before`() {
        running = Robolectric.buildActivity(MainActivity::class.java, zipIntent("one")).setup()
        assertLandsIn("one/report.html")
    }

    @Test
    fun `app closed, another project was open a moment ago`() {
        EditorLaunchState.save(context, "before", "old.c")
        running = Robolectric.buildActivity(MainActivity::class.java, zipIntent("two")).setup()
        assertLandsIn("two/report.html")
    }

    @Test
    fun `app already open on another project`() {
        EditorLaunchState.save(context, "before", "old.c")
        val controller = Robolectric.buildActivity(MainActivity::class.java, launcher()).setup()
        running = controller
        idle(3_000)
        controller.pause().stop()
        controller.newIntent(zipIntent("three")).restart().start().resume()
        assertLandsIn("three/report.html")
        controller.pause()
        controller.newIntent(zipIntent("four")).resume()
        assertLandsIn("four/report.html")
    }

    @Test
    fun `app killed by Android in the background`() {
        EditorLaunchState.save(context, "before", "old.c")
        val state = Bundle()
        val first = Robolectric.buildActivity(MainActivity::class.java, launcher()).setup()
        idle(3_000)
        first.pause().stop().saveInstanceState(state).destroy()
        val second = Robolectric.buildActivity(MainActivity::class.java, launcher())
        running = second
        second.create(state).start().restoreInstanceState(state).newIntent(zipIntent("five")).resume().visible()
        assertLandsIn("five/report.html")
    }
}
