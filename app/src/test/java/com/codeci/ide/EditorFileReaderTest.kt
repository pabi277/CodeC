package com.codeci.ide

import com.codeci.ide.ui.editor.EditorFileLimits
import com.codeci.ide.ui.editor.EditorFileRead
import com.codeci.ide.ui.editor.EditorFileReader
import com.codeci.ide.ui.editor.NoticeKind
import com.codeci.ide.ui.editor.NoticePolicy
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Crash #123: a file the editor cannot hold is refused or shown plain, never loaded blindly. */
class EditorFileReaderTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("reader").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun file(name: String, text: String) = File(dir, name).apply { writeText(text) }

    @Test
    fun `ordinary, empty and non-English files open unchanged`() {
        for (text in listOf("int main() {}\r\n", "", "বাংলা 😀\n")) {
            assertEquals(EditorFileRead.Text(text), EditorFileReader.read(file("a.c", text)))
        }
    }

    @Test
    fun `a file over the size limit is refused`() {
        val big = File(dir, "big.txt")
        RandomAccessFile(big, "rw").use { f ->
            f.write(ByteArray(EditorFileLimits.BINARY_SAMPLE_BYTES) { 'a'.code.toByte() })
            f.setLength(EditorFileLimits.MAX_FILE_BYTES + 1)
        }
        assertEquals(EditorFileRead.TooLarge, EditorFileReader.read(big))
    }

    @Test
    fun `a line too long to draw is refused even in a file of allowed size`() {
        val limit = EditorFileLimits.MAX_LINE_CHARS
        assertEquals(EditorFileRead.TooLarge, EditorFileReader.read(file("a.html", "x\n" + "A".repeat(limit + 1))))
        assertTrue(EditorFileReader.read(file("b.html", "A".repeat(limit) + "\nx")) is EditorFileRead.Text)
    }

    @Test
    fun `an image or a program is not text, whatever its size`() {
        val png = File(dir, "w360.png").apply {
            writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D))
        }
        assertEquals(EditorFileRead.NotText, EditorFileReader.read(png))
        val program = File(dir, "main")
        RandomAccessFile(program, "rw").use { it.setLength(EditorFileLimits.MAX_FILE_BYTES + 1) }
        assertEquals(EditorFileRead.NotText, EditorFileReader.read(program))
    }

    @Test
    fun `a missing file and a folder are unreadable`() {
        assertEquals(EditorFileRead.Unreadable, EditorFileReader.read(File(dir, "gone")))
        assertEquals(EditorFileRead.Unreadable, EditorFileReader.read(dir))
        assertNull(EditorFileReader.readTextOrNull(dir))
    }

    @Test
    fun `colours are dropped only for heavy text`() {
        val line = EditorFileLimits.MAX_HIGHLIGHT_LINE_CHARS
        assertFalse(EditorFileLimits.tooHeavyToHighlight(""))
        assertFalse(EditorFileLimits.tooHeavyToHighlight("int a;\n".repeat(40_000)))
        assertFalse(EditorFileLimits.tooHeavyToHighlight("A".repeat(line) + "\n" + "B".repeat(line)))
        assertTrue(EditorFileLimits.tooHeavyToHighlight("x\n" + "A".repeat(line + 1) + "\ny"))
        assertTrue(EditorFileLimits.tooHeavyToHighlight("x\n" + "A".repeat(line + 1)))
        assertTrue(EditorFileLimits.tooHeavyToHighlight("ab\n".repeat(EditorFileLimits.MAX_HIGHLIGHT_CHARS / 3 + 1)))
    }

    @Test
    fun `each refusal has its own message`() {
        assertEquals(NoticeKind.FILE_TOO_LARGE, NoticePolicy.refusedOpenNotice(EditorFileRead.TooLarge))
        assertEquals(NoticeKind.FILE_NOT_TEXT, NoticePolicy.refusedOpenNotice(EditorFileRead.NotText))
        assertEquals(NoticeKind.FILE_OPEN_FAILED, NoticePolicy.refusedOpenNotice(EditorFileRead.Unreadable))
        assertNull(NoticePolicy.refusedOpenNotice(EditorFileRead.Text("")))
    }

    // ---- wiring: the pieces above only help if every route uses them ----

    private val viewModel = RepoFiles.codeOnly(
        RepoFiles.mainSource("app/src/main/java/com/codeci/ide/ui/viewmodels/EditorViewModel.kt").readText()
    )
    private val host = RepoFiles.codeOnly(
        RepoFiles.mainSource("app/src/main/java/com/codeci/ide/ui/editor/sora/SoraEditorHost.kt").readText()
    )

    @Test
    fun `project, peek and scratch opens all read through the guard`() {
        assertEquals(3, Regex("""= readForEditor\(|^\s+readForEditor\(""", RegexOption.MULTILINE).findAll(viewModel).count())
        assertFalse("no unguarded load", viewModel.contains("leaf.file.readText()"))
    }

    @Test
    fun `a refused project file is found out before the open session is cleared`() {
        val open = viewModel.substringAfter("private fun openProjectFile(")
        assertTrue(open.indexOf("readForEditor(") in 0 until open.indexOf("_openTabs.value = emptyList()"))
    }

    @Test
    fun `the analyser is off before heavy text reaches the editor`() {
        val off = host.indexOf("ed.setEditorLanguage(CodeCLanguage.createPlain(")
        assertTrue(off > 0)
        assertTrue(off < host.indexOf("ed.text.replace(plan.start"))
        assertTrue(off < host.indexOf("ed.setText(target.text)"))
        assertTrue(host.contains("LaunchedEffect(language, fileName, tooHeavyToHighlight)"))
    }
}
