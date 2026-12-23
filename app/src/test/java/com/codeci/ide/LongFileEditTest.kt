package com.codeci.ide

import android.content.Context
import androidx.compose.ui.text.input.TextFieldValue
import androidx.test.core.app.ApplicationProvider
import com.codeci.ide.ui.projects.GitDiscardEditors
import com.codeci.ide.ui.projects.ProjectManager
import com.codeci.ide.ui.viewmodels.EditorViewModel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #123 with the real view model: a 6 MB report.html opens, is edited, and is saved complete. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LongFileEditTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val image = "iVBORw0KGgo" + "aB3+/9".repeat(1_000_000)
    private val page = "<html>\r\n<h1>Report</h1>\r\n<img src=\"data:image/png;base64,$image\">\r\n</html>\r\n"

    private fun withReport(name: String, body: (EditorViewModel, File) -> Unit) {
        val project = ProjectManager(context).createProject(name, includeStarter = false).getOrThrow()
        val file = File(project.root, "report.html").apply { writeText(page) }
        File(project.root, "notes.txt").writeText("notes\n")
        val vm = EditorViewModel()
        try {
            vm.openFile(context, project.name, "report.html")
            body(vm, file)
        } finally {
            GitDiscardEditors.unregister(vm)
        }
    }

    @Test
    fun `it opens small and saving without an edit changes nothing on disk`() = withReport("long_open") { vm, file ->
        assertEquals("report.html", vm.activeTabPath.value)
        assertTrue(vm.codeText.value.text.length < 1_000)
        assertFalse(vm.isDirty.value)
        assertNull(vm.notice.value)
        assertTrue(vm.saveFile(context))
        assertEquals(page, file.readText())
    }

    @Test
    fun `an edit is saved with the whole image, also after a tab switch`() = withReport("long_edit") { vm, file ->
        val edited = vm.codeText.value.text.replace("Report", "My report")
        vm.updateCode(TextFieldValue(edited))
        assertEquals(
            "the AI reads the file, not the marker",
            page.replace("Report", "My report").replace("\r\n", "\n"),
            vm.dirtyProjectBuffers()["report.html"],
        )
        vm.selectTab("notes.txt")
        vm.saveAllTabs(context)
        assertEquals(page.replace("Report", "My report"), file.readText())
        assertFalse(vm.isDirty.value)
    }

    @Test
    fun `a changed marker is never written over the file`() = withReport("long_damaged") { vm, file ->
        vm.updateCode(TextFieldValue(vm.codeText.value.text.replace("_characters", "_chars")))
        assertFalse(vm.saveFile(context))
        assertEquals(page, file.readText())
        assertTrue(vm.isDirty.value)
        assertEquals(context.getString(R.string.hidden_text_damaged), vm.userMessage.value)
    }
}
